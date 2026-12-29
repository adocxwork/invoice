package com.invoicecheck.invoice;

import com.invoicecheck.checks.Assessment;
import com.invoicecheck.checks.DuplicateChecker;
import com.invoicecheck.checks.Finding;
import com.invoicecheck.checks.InvoiceChecker;
import com.invoicecheck.checks.Verdict;
import com.invoicecheck.extraction.InvoiceExtractor.Extraction;
import com.invoicecheck.extraction.DocumentReader.Document;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Every change to an invoice goes through here, so each one is checked again and written to the history. */
@Service
@Transactional
public class InvoiceService {

    private static final String SYSTEM = "System";

    private final InvoiceRepository invoices;
    private final InvoiceFileRepository files;
    private final AuditEventRepository history;
    private final InvoiceChecker checker;
    private final DuplicateChecker duplicates;
    private final Clock clock;

    public InvoiceService(InvoiceRepository invoices, InvoiceFileRepository files, AuditEventRepository history,
                          InvoiceChecker checker, DuplicateChecker duplicates, Clock clock) {
        this.invoices = invoices;
        this.files = files;
        this.history = history;
        this.checker = checker;
        this.duplicates = duplicates;
        this.clock = clock;
    }

    /** One invoice with everything the review page needs. */
    public record Detail(Invoice invoice, List<LineItem> lines, Assessment assessment, List<AuditEvent> history) {
    }

    public record StoredFile(String filename, String contentType, byte[] content) {
    }

    public Long create(String filename, Document document, String sha256, byte[] content) {
        var invoice = invoices.save(new Invoice(filename, document.contentType(), sha256, document.textLayer(), clock.instant()));
        files.save(new InvoiceFile(invoice.getId(), content));
        log(invoice, SYSTEM, "Uploaded", filename);
        return invoice.getId();
    }

    public void recordReading(Long id, Extraction extraction) {
        var invoice = find(id);
        var read = extraction.invoice();
        invoice.recordReading(read.toData(), read.toLines(), read.toInvoiceCount(), read.toUnclearFields(),
                extraction.model(), extraction.rawResponse());
        var assessment = recheck(invoice);
        log(invoice, SYSTEM, "Read by AI", extraction.model() + ". Result: " + assessment.verdict().getLabel());
        recheckOthers(id);
    }

    public void recordFailure(Long id, String reason) {
        var invoice = find(id);
        invoice.recordFailure(reason);
        log(invoice, SYSTEM, "Reading failed", reason);
    }

    public void restartReading(Long id) {
        var invoice = find(id);
        if (invoice.getStatus() != InvoiceStatus.FAILED) {
            throw new ReviewException("Only an invoice that could not be read can be read again.");
        }
        invoice.restartReading();
        log(invoice, SYSTEM, "Reading again", "Asked for by a clerk");
    }

    @Transactional(readOnly = true)
    public Detail detail(Long id) {
        var invoice = find(id);
        return new Detail(invoice, List.copyOf(invoice.getLines()), assess(invoice), history.findByInvoiceIdOrderById(id));
    }

    @Transactional(readOnly = true)
    public StoredFile file(Long id) {
        var invoice = find(id);
        var file = files.findById(id).orElseThrow(() -> new InvoiceNotFoundException(id));
        return new StoredFile(invoice.getOriginalFilename(), invoice.getContentType(), file.getContent());
    }

    /** Saves a clerk's corrections and runs every check again on the corrected values. */
    public void correct(Long id, long seenVersion, String clerk, InvoiceData newData, List<LineItem> newLines) {
        var invoice = find(id);
        requireUnchanged(invoice, seenVersion);
        if (invoice.getStatus() != InvoiceStatus.IN_REVIEW && invoice.getStatus() != InvoiceStatus.FAILED) {
            throw new ReviewException("This invoice is " + invoice.getStatus().name().toLowerCase() + " and can no longer be changed.");
        }
        var changes = changes(invoice, newData, newLines);
        invoice.correct(newData, newLines, changes.keySet());
        recheck(invoice);
        if (!changes.isEmpty()) {
            log(invoice, clerk, "Corrected", changes.entrySet().stream()
                    .map(c -> InvoiceChecker.fieldName(c.getKey()) + ": " + c.getValue())
                    .collect(Collectors.joining("; ")));
        }
        recheckOthers(id);
    }

    /**
     * Approval checks again first, because another clerk may have approved the same invoice since this
     * page was opened. If two approvals race, the unique approved_key column lets only one through.
     */
    public void approve(Long id, long seenVersion, String clerk, String note) {
        var invoice = find(id);
        requireUnchanged(invoice, seenVersion);
        requireInReview(invoice);
        var assessment = recheck(invoice);
        if (assessment.verdict() == Verdict.BLOCKED) {
            throw new ReviewException("This invoice cannot be approved: " + assessment.problems().getFirst().message() + ".");
        }
        if (assessment.verdict() == Verdict.REVIEW && (note == null || note.isBlank())) {
            throw new ReviewException("Say what you checked before approving an invoice that needs a human look.");
        }
        invoice.approve(clerk, note, clock.instant());
        invoices.flush();
        var accepted = assessment.problems().stream().map(Finding::message).collect(Collectors.joining("; "));
        log(invoice, clerk, "Approved", (note == null ? "All checks passed" : note)
                + (accepted.isEmpty() ? "" : ". Warnings accepted: " + accepted));
        recheckOthers(id);
    }

    public void reject(Long id, long seenVersion, String clerk, String note) {
        var invoice = find(id);
        requireUnchanged(invoice, seenVersion);
        if (invoice.getStatus() != InvoiceStatus.IN_REVIEW && invoice.getStatus() != InvoiceStatus.FAILED) {
            throw new ReviewException("This invoice has already been decided.");
        }
        if (note == null || note.isBlank()) {
            throw new ReviewException("Give a reason for rejecting this invoice.");
        }
        invoice.reject(clerk, note, clock.instant());
        log(invoice, clerk, "Rejected", note);
        recheckOthers(id);
    }

    private Assessment recheck(Invoice invoice) {
        var assessment = assess(invoice);
        invoice.setVerdict(assessment.verdict());
        return assessment;
    }

    private Assessment assess(Invoice invoice) {
        if (invoice.getStatus() == InvoiceStatus.PROCESSING || invoice.getStatus() == InvoiceStatus.FAILED) {
            return new Assessment(List.of());
        }
        var findings = new ArrayList<>(checker.check(invoice));
        findings.addAll(duplicates.check(invoice, invoices.findPossibleOriginals(
                invoice.getId(), invoice.getVendorKey(), invoice.getInvoiceKey())));
        return new Assessment(List.copyOf(findings));
    }

    /** One change can create or clear a duplicate elsewhere, so keep every open invoice's verdict current. */
    private void recheckOthers(Long changedId) {
        invoices.flush();
        for (var other : invoices.findByStatusInOrderByIdDesc(List.of(InvoiceStatus.IN_REVIEW))) {
            if (!other.getId().equals(changedId)) {
                recheck(other);
            }
        }
    }

    private static Map<String, String> changes(Invoice invoice, InvoiceData after, List<LineItem> newLines) {
        var before = invoice.getData();
        var changes = new LinkedHashMap<String, String>();
        note(changes, "documentType", before.documentType(), after.documentType());
        note(changes, "vendorName", before.vendorName(), after.vendorName());
        note(changes, "invoiceNumber", before.invoiceNumber(), after.invoiceNumber());
        note(changes, "invoiceDate", before.invoiceDate(), after.invoiceDate());
        note(changes, "dueDate", before.dueDate(), after.dueDate());
        note(changes, "currency", before.currency(), after.currency());
        note(changes, "subtotal", before.subtotal(), after.subtotal());
        note(changes, "discount", before.discount(), after.discount());
        note(changes, "shipping", before.shipping(), after.shipping());
        note(changes, "tax", before.tax(), after.tax());
        note(changes, "total", before.total(), after.total());
        var oldLines = invoice.getLines().stream().map(InvoiceService::describe).toList();
        var lines = newLines.stream().map(InvoiceService::describe).toList();
        if (!oldLines.equals(lines)) {
            changes.put("lines", oldLines + " → " + lines);
        }
        return changes;
    }

    private static void note(Map<String, String> changes, String field, Object before, Object after) {
        if (!Objects.equals(plain(before), plain(after))) {
            changes.put(field, shown(before) + " → " + shown(after));
        }
    }

    private static String describe(LineItem line) {
        return "%s, %s × %s = %s".formatted(line.description(), shown(line.quantity()), shown(line.unitPrice()), shown(line.amount()));
    }

    private static String shown(Object value) {
        return value == null ? "(blank)" : plain(value).toString();
    }

    /** 10 and 10.00 are the same amount. */
    private static Object plain(Object value) {
        return value instanceof BigDecimal number ? number.stripTrailingZeros().toPlainString() : value;
    }

    private static void requireInReview(Invoice invoice) {
        if (invoice.getStatus() != InvoiceStatus.IN_REVIEW) {
            throw new ReviewException("This invoice is not waiting for a decision.");
        }
    }

    private static void requireUnchanged(Invoice invoice, long seenVersion) {
        if (invoice.getVersion() != seenVersion) {
            throw new ReviewException("This invoice changed after you opened it. Check it again below before deciding.");
        }
    }

    private Invoice find(Long id) {
        return invoices.findById(id).orElseThrow(() -> new InvoiceNotFoundException(id));
    }

    private void log(Invoice invoice, String actor, String action, String detail) {
        history.save(new AuditEvent(invoice.getId(), clock.instant(), actor, action, detail));
    }

    @Transactional(readOnly = true)
    public long uploadedToday() {
        return invoices.countByUploadedAtGreaterThanEqual(LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant());
    }
}
