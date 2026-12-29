package com.invoicecheck.checks;

import com.invoicecheck.config.AppProperties;
import com.invoicecheck.invoice.DocumentType;
import com.invoicecheck.invoice.Invoice;
import com.invoicecheck.invoice.InvoiceData;
import com.invoicecheck.invoice.LineItem;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Plain, repeatable rules that decide whether the AI's reading can be trusted. No AI is involved here. */
@Component
public class InvoiceChecker {

    /** Suppliers round each line, so allow two pence. */
    private static final BigDecimal TOLERANCE = new BigDecimal("0.02");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK);
    private static final Map<String, String> FIELD_NAMES = Map.ofEntries(
            Map.entry("vendorName", "Supplier"), Map.entry("invoiceNumber", "Invoice number"),
            Map.entry("invoiceDate", "Invoice date"), Map.entry("dueDate", "Due date"),
            Map.entry("currency", "Currency"), Map.entry("lines", "Line items"),
            Map.entry("subtotal", "Subtotal"), Map.entry("discount", "Discount"),
            Map.entry("shipping", "Delivery"), Map.entry("tax", "Tax"), Map.entry("total", "Total"));

    private final AppProperties properties;
    private final Clock clock;

    public InvoiceChecker(AppProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public static String fieldName(String field) {
        return FIELD_NAMES.getOrDefault(field, field);
    }

    public List<Finding> check(Invoice invoice) {
        var findings = new ArrayList<Finding>();
        var data = invoice.getData();
        checkDocument(invoice, findings);
        if (data.documentType() != null && data.documentType() != DocumentType.INVOICE) {
            // A statement has no invoice number or line items, so listing them as missing would only distract.
            return findings;
        }
        checkRequiredFields(data, findings);
        checkLines(data, invoice.getLines(), findings);
        checkTotals(data, findings);
        checkDates(data, findings);
        checkAgainstText(invoice, findings);
        for (var field : invoice.getUnclearFieldSet()) {
            findings.add(Finding.warn(field, fieldName(field) + " was hard to read. Compare it with the document"));
        }
        return findings;
    }

    private void checkDocument(Invoice invoice, List<Finding> findings) {
        var type = invoice.getData().documentType();
        if (type == null) {
            findings.add(Finding.warn("documentType", "We could not tell what kind of document this is"));
        } else if (type != DocumentType.INVOICE) {
            findings.add(Finding.block("documentType",
                    "This looks like: " + type.getLabel().toLowerCase(Locale.ROOT) + ". Only invoices can be approved"));
        } else {
            findings.add(Finding.pass("documentType", "The document is an invoice"));
        }
        // A statement lists several invoices, but there is nothing to split.
        if ((type == null || type == DocumentType.INVOICE) && invoice.getInvoiceCount() > 1) {
            findings.add(Finding.warn(null, "The file seems to hold " + invoice.getInvoiceCount()
                    + " invoices and only the first was read. Split it and upload each one"));
        }
    }

    private void checkRequiredFields(InvoiceData data, List<Finding> findings) {
        requirePresent("vendorName", Keys.vendor(data.vendorName()), findings);
        requirePresent("invoiceNumber", Keys.invoiceNumber(data.invoiceNumber()), findings);
        requirePresent("invoiceDate", data.invoiceDate(), findings);
        requirePresent("total", data.total(), findings);

        if (data.total() != null && data.total().signum() <= 0) {
            findings.add(Finding.block("total", "The total is not above zero, so there is nothing to pay"));
        }
        if (data.total() != null && data.total().compareTo(properties.reviewAbove()) > 0) {
            findings.add(Finding.warn("total", "Above the " + properties.reviewAbove().toPlainString()
                    + " limit, so a person must always check it"));
        }
        if (data.currency() == null) {
            findings.add(Finding.warn("currency", "No currency was found"));
        } else if (!data.currency().equals(properties.homeCurrency())) {
            findings.add(Finding.warn("currency", "In " + data.currency() + ", not " + properties.homeCurrency()
                    + ". Check the amount and that the date is not month first"));
        }
    }

    /** These four identify the payment, so without any one of them the invoice cannot be approved. */
    private static void requirePresent(String field, Object value, List<Finding> findings) {
        if (value == null) {
            findings.add(Finding.block(field, fieldName(field) + " is missing. Type it in if you can see it, or reject the invoice"));
        }
    }

    private void checkLines(InvoiceData data, List<LineItem> lines, List<Finding> findings) {
        if (lines.isEmpty()) {
            findings.add(Finding.warn("lines", "No line items were found"));
            return;
        }
        var sum = BigDecimal.ZERO;
        boolean allMultiply = true;
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            if (line.amount() == null) {
                findings.add(Finding.warn("lines", "Line " + (i + 1) + " has no amount, so the lines cannot be added up"));
                return;
            }
            sum = sum.add(line.amount());
            if (line.quantity() != null && line.unitPrice() != null
                    && !close(line.quantity().multiply(line.unitPrice()), line.amount())) {
                allMultiply = false;
                findings.add(Finding.warn("lines", "Line %d: %s × %s is %s, but the line says %s".formatted(i + 1,
                        plain(line.quantity()), plain(line.unitPrice()),
                        money(line.quantity().multiply(line.unitPrice())), money(line.amount()))));
            }
        }
        if (allMultiply) {
            findings.add(Finding.pass("lines", "Quantity × price matches on every line"));
        }

        // Lines may add up to the subtotal (before or after discount), or to the total when prices include tax.
        var beforeDiscount = data.subtotal() == null ? null : data.subtotal().add(orZero(data.discount()));
        if (close(sum, data.subtotal()) || close(sum, beforeDiscount)) {
            findings.add(Finding.pass("lines", "Line items add up to the subtotal"));
        } else if (close(sum, data.total())) {
            findings.add(Finding.pass("lines", "Line items add up to the total"));
        } else {
            var expected = data.subtotal() != null ? data.subtotal() : data.total();
            findings.add(Finding.warn("lines", "Line items add up to " + money(sum) + ", but the invoice says "
                    + (expected == null ? "nothing" : money(expected))));
        }
    }

    private void checkTotals(InvoiceData data, List<Finding> findings) {
        if (data.total() == null) {
            return;
        }
        if (data.subtotal() == null) {
            findings.add(Finding.info("subtotal", "No subtotal is shown, so tax could not be checked"));
            return;
        }
        var full = data.subtotal().add(orZero(data.tax())).add(orZero(data.shipping()));
        var lessDiscount = full.subtract(orZero(data.discount()));
        // Some suppliers print the subtotal with the discount already taken off.
        if (close(lessDiscount, data.total()) || close(full, data.total())) {
            findings.add(Finding.pass("total", "Subtotal, tax, delivery and discount add up to the total"));
        } else {
            findings.add(Finding.warn("total", "The parts add up to %s, but the total says %s"
                    .formatted(money(lessDiscount), money(data.total()))));
        }
    }

    private void checkDates(InvoiceData data, List<Finding> findings) {
        var today = LocalDate.now(clock);
        var date = data.invoiceDate();
        if (date != null) {
            if (date.isAfter(today)) {
                findings.add(Finding.warn("invoiceDate", "The invoice date is in the future"));
            } else if (date.isBefore(today.minusDays(properties.maxInvoiceAgeDays()))) {
                findings.add(Finding.warn("invoiceDate", "The invoice is more than "
                        + properties.maxInvoiceAgeDays() + " days old. It may already have been paid"));
            } else {
                findings.add(Finding.pass("invoiceDate", "The invoice date is recent and not in the future"));
            }
            if (data.dueDate() != null && data.dueDate().isBefore(date)) {
                findings.add(Finding.warn("dueDate", "The due date is before the invoice date"));
            }
        }
        checkPrintedDate("invoiceDate", date, data.invoiceDateText(), findings);
        checkPrintedDate("dueDate", data.dueDate(), data.dueDateText(), findings);
    }

    private void checkPrintedDate(String field, LocalDate value, String printed, List<Finding> findings) {
        if (value == null || printed == null) {
            return;
        }
        PrintedDate.parse(printed).ifPresent(ours -> {
            if (!ours.date().equals(value)) {
                findings.add(Finding.warn(field, "Printed as \"%s\", which we read as %s, but the AI returned %s"
                        .formatted(printed, DAY.format(ours.date()), DAY.format(value))));
            } else if (ours.ambiguous()) {
                findings.add(Finding.info(field, "Printed as \"" + printed + "\" and read day first, as "
                        + DAY.format(value)));
            }
        });
    }

    private void checkAgainstText(Invoice invoice, List<Finding> findings) {
        if (invoice.getTextLayer() == null) {
            findings.add(Finding.warn(null, "This is a scan or photo, so the AI's reading could not be "
                    + "double-checked. Compare the supplier, number, date and total with the document"));
            return;
        }
        var evidence = new TextEvidence(invoice.getTextLayer());
        var data = invoice.getData();
        compare("vendorName", data.vendorName() == null ? null : evidence.hasWords(data.vendorName()), findings);
        compare("invoiceNumber", data.invoiceNumber() == null ? null : evidence.hasWords(data.invoiceNumber()), findings);
        compare("invoiceDate", data.invoiceDateText() == null ? null : evidence.hasWords(data.invoiceDateText()), findings);
        compare("total", data.total() == null ? null : evidence.hasAmount(data.total()), findings);
    }

    private static void compare(String field, Boolean found, List<Finding> findings) {
        if (found == null) {
            return;
        }
        findings.add(found
                ? Finding.pass(field, fieldName(field) + " matches the text inside the PDF")
                : Finding.warn(field, fieldName(field) + " does not appear in the PDF's own text. Compare it with the document"));
    }

    private static boolean close(BigDecimal a, BigDecimal b) {
        return a != null && b != null && a.subtract(b).abs().compareTo(TOLERANCE) <= 0;
    }

    private static BigDecimal orZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String money(BigDecimal value) {
        return "%,.2f".formatted(value);
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
