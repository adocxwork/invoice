package com.invoicecheck.invoice;

import com.invoicecheck.checks.Keys;
import com.invoicecheck.checks.Verdict;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** One uploaded document and where it is in the review process. State changes go through the methods below. */
@Entity
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Stops two clerks overwriting each other's work. */
    @Version
    private long version;
    @Enumerated(EnumType.STRING)
    private InvoiceStatus status = InvoiceStatus.PROCESSING;
    @Enumerated(EnumType.STRING)
    private Verdict verdict;

    private String originalFilename;
    private String contentType;
    private String sha256;
    private Instant uploadedAt;
    /** Text stored inside a digital PDF. Null for scans and photos. */
    private String textLayer;

    @Embedded
    private InvoiceData data;
    @ElementCollection
    @CollectionTable(name = "invoice_line", joinColumns = @JoinColumn(name = "invoice_id"))
    @OrderColumn(name = "line_no")
    private List<LineItem> lines = new ArrayList<>();
    private String vendorKey;
    private String invoiceKey;
    /** How many separate invoices the AI saw in the file. */
    private int invoiceCount = 1;
    private String unclearFields = "";

    private String aiModel;
    private String aiResponse;
    private String failureReason;

    private Instant decidedAt;
    private String decidedBy;
    private String decisionNote;
    private String approvedKey;
    private String exportBatch;

    protected Invoice() {
    }

    public Invoice(String originalFilename, String contentType, String sha256, String textLayer, Instant uploadedAt) {
        this.originalFilename = originalFilename;
        this.contentType = contentType;
        this.sha256 = sha256;
        this.textLayer = textLayer;
        this.uploadedAt = uploadedAt;
    }

    public void recordReading(InvoiceData data, List<LineItem> lines, int invoiceCount, Set<String> unclear,
                              String aiModel, String aiResponse) {
        setFacts(data, lines);
        this.invoiceCount = invoiceCount;
        this.unclearFields = String.join(",", new TreeSet<>(unclear));
        this.aiModel = aiModel;
        this.aiResponse = aiResponse;
        this.failureReason = null;
        this.status = InvoiceStatus.IN_REVIEW;
    }

    public void recordFailure(String reason) {
        this.status = InvoiceStatus.FAILED;
        this.failureReason = reason;
    }

    public void restartReading() {
        this.status = InvoiceStatus.PROCESSING;
        this.failureReason = null;
    }

    /** A field the clerk has changed is no longer "unclear": a person has now looked at it. */
    public void correct(InvoiceData data, List<LineItem> lines, Set<String> changedFields) {
        setFacts(data, lines);
        var stillUnclear = getUnclearFieldSet();
        stillUnclear.removeAll(changedFields);
        this.unclearFields = String.join(",", stillUnclear);
        this.failureReason = null;
        this.status = InvoiceStatus.IN_REVIEW;
    }

    public void approve(String by, String note, Instant at) {
        this.approvedKey = vendorKey + "|" + invoiceKey;
        decide(InvoiceStatus.APPROVED, by, note, at);
    }

    public void reject(String by, String note, Instant at) {
        decide(InvoiceStatus.REJECTED, by, note, at);
    }

    public void setVerdict(Verdict verdict) {
        this.verdict = verdict;
    }

    private void decide(InvoiceStatus status, String by, String note, Instant at) {
        this.status = status;
        this.decidedBy = by;
        this.decisionNote = note;
        this.decidedAt = at;
    }

    private void setFacts(InvoiceData data, List<LineItem> lines) {
        this.data = data;
        this.lines.clear();
        this.lines.addAll(lines);
        this.vendorKey = Keys.vendor(data.vendorName());
        this.invoiceKey = Keys.invoiceNumber(data.invoiceNumber());
    }

    public Long getId() { return id; }
    public long getVersion() { return version; }
    public InvoiceStatus getStatus() { return status; }
    public Verdict getVerdict() { return verdict; }
    public String getOriginalFilename() { return originalFilename; }
    public String getContentType() { return contentType; }
    public Instant getUploadedAt() { return uploadedAt; }
    public String getTextLayer() { return textLayer; }
    public InvoiceData getData() { return data == null ? InvoiceData.EMPTY : data; }
    public List<LineItem> getLines() { return lines; }
    public String getVendorKey() { return vendorKey; }
    public String getInvoiceKey() { return invoiceKey; }
    public int getInvoiceCount() { return invoiceCount; }
    public Set<String> getUnclearFieldSet() {
        return unclearFields.isBlank() ? new TreeSet<>() : new TreeSet<>(List.of(unclearFields.split(",")));
    }
    public String getAiModel() { return aiModel; }
    public String getFailureReason() { return failureReason; }
    public Instant getDecidedAt() { return decidedAt; }
    public String getDecidedBy() { return decidedBy; }
    public String getDecisionNote() { return decisionNote; }
    public String getExportBatch() { return exportBatch; }
}
