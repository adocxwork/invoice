package com.invoicecheck.extraction;

import com.invoicecheck.invoice.DocumentType;
import com.invoicecheck.invoice.InvoiceData;
import com.invoicecheck.invoice.LineItem;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** The AI's answer, exactly as it sent it. Nothing here is trusted: the to...() methods clean it first. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ExtractedInvoice(
        String documentType,
        Integer invoiceCount,
        String vendorName,
        String invoiceNumber,
        String invoiceDate,
        String invoiceDateText,
        String dueDate,
        String dueDateText,
        String currency,
        List<Line> lineItems,
        BigDecimal subtotal,
        BigDecimal discount,
        BigDecimal shipping,
        BigDecimal tax,
        BigDecimal total,
        List<String> unclearFields) {

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Line(String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount) {
    }

    /** Names the AI may use in unclear_fields, which are also our own field names. */
    static final List<String> FIELDS = List.of("vendorName", "invoiceNumber", "invoiceDate", "dueDate", "currency",
            "lines", "subtotal", "discount", "shipping", "tax", "total");

    public InvoiceData toData() {
        return new InvoiceData(type(), text(vendorName, 200), text(invoiceNumber, 100),
                date(invoiceDate), text(invoiceDateText, 60), date(dueDate), text(dueDateText, 60), currencyCode(),
                money(subtotal), money(discount == null ? null : discount.abs()), money(shipping), money(tax), money(total));
    }

    public List<LineItem> toLines() {
        if (lineItems == null) {
            return List.of();
        }
        return lineItems.stream()
                .map(l -> new LineItem(l.description() == null || l.description().isBlank()
                        ? "(no description)" : text(l.description(), 500),
                        scaled(l.quantity(), 4), scaled(l.unitPrice(), 4), money(l.amount())))
                .toList();
    }

    public int toInvoiceCount() {
        return invoiceCount == null ? 1 : Math.max(1, invoiceCount);
    }

    public Set<String> toUnclearFields() {
        return unclearFields == null ? Set.of()
                : unclearFields.stream().filter(FIELDS::contains).collect(Collectors.toSet());
    }

    private DocumentType type() {
        try {
            return documentType == null ? null : DocumentType.valueOf(documentType.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknownType) {
            return null;
        }
    }

    private String currencyCode() {
        var code = text(currency, 3);
        return code != null && code.matches("[A-Za-z]{3}") ? code.toUpperCase(Locale.ROOT) : null;
    }

    private static LocalDate date(String iso) {
        try {
            return iso == null ? null : LocalDate.parse(iso.strip());
        } catch (DateTimeParseException notADate) {
            return null;
        }
    }

    private static String text(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        // Postgres rejects the NUL character, and other control characters have no place in a name.
        var clean = value.replaceAll("\\p{Cntrl}+", " ").strip();
        return clean.isEmpty() ? null : clean.substring(0, Math.min(max, clean.length()));
    }

    private static BigDecimal money(BigDecimal value) {
        return scaled(value, 2);
    }

    /** Values too big for the column are dropped, which the "missing" checks then report. */
    private static BigDecimal scaled(BigDecimal value, int scale) {
        if (value == null || value.abs().compareTo(new BigDecimal("9999999999")) > 0) {
            return null;
        }
        return value.setScale(scale, RoundingMode.HALF_UP);
    }
}
