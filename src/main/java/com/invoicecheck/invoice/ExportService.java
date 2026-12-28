package com.invoicecheck.invoice;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Produces the file that replaces retyping. Each approved invoice goes into exactly one batch. */
@Service
@Transactional
public class ExportService {

    private static final DateTimeFormatter BATCH = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    private static final List<String> COLUMNS = List.of("id", "supplier", "invoice_number", "invoice_date", "due_date",
            "currency", "subtotal", "discount", "delivery", "tax", "total", "approved_by", "approved_at", "note");

    private final InvoiceRepository invoices;
    private final Clock clock;

    public ExportService(InvoiceRepository invoices, Clock clock) {
        this.invoices = invoices;
        this.clock = clock;
    }

    /** @return the new batch's name. It can be downloaded again without creating another batch. */
    public String createBatch() {
        var batch = BATCH.format(clock.instant().atZone(clock.getZone()));
        if (invoices.claimForExport(batch) == 0) {
            throw new ReviewException("There are no newly approved invoices to export.");
        }
        return batch;
    }

    @Transactional(readOnly = true)
    public String csv(String batch) {
        var rows = invoices.findByExportBatchOrderById(batch);
        if (rows.isEmpty()) {
            throw new InvoiceNotFoundException("in batch " + batch);
        }
        return Stream.concat(Stream.of(String.join(",", COLUMNS)), rows.stream().map(ExportService::row))
                .collect(Collectors.joining("\r\n", "", "\r\n"));
    }

    private static String row(Invoice i) {
        var d = i.getData();
        return Stream.of(i.getId(), text(d.vendorName()), text(d.invoiceNumber()), d.invoiceDate(), d.dueDate(), d.currency(),
                        money(d.subtotal()), money(d.discount()), money(d.shipping()), money(d.tax()), money(d.total()),
                        text(i.getDecidedBy()), i.getDecidedAt(), text(i.getDecisionNote()))
                .map(ExportService::cell).collect(Collectors.joining(","));
    }

    private static String money(BigDecimal value) {
        return value == null ? "" : value.toPlainString();
    }

    /** Stops a spreadsheet running supplier text such as "=HYPERLINK(...)" as a formula. */
    private static String text(String value) {
        return value != null && value.matches("(?s)[=+\\-@\\t\\r].*") ? "'" + value : value;
    }

    private static String cell(Object value) {
        var text = value == null ? "" : value.toString();
        return text.matches("(?s).*[\",\\r\\n].*") ? "\"" + text.replace("\"", "\"\"") + "\"" : text;
    }
}
