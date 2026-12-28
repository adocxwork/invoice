package com.invoicecheck.extraction;

import com.invoicecheck.invoice.InvoiceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/** Reads invoices in the background, so the clerk can upload many and carry on. */
@Component
public class ExtractionWorker {

    private static final Logger log = LoggerFactory.getLogger(ExtractionWorker.class);

    private final InvoiceService invoices;
    private final InvoiceExtractor extractor;

    public ExtractionWorker(InvoiceService invoices, InvoiceExtractor extractor) {
        this.invoices = invoices;
        this.extractor = extractor;
    }

    /** The slow AI call is made between two short transactions, so no database connection is held meanwhile. */
    @Async("extractionExecutor")
    public void read(Long invoiceId) {
        try {
            var file = invoices.file(invoiceId);
            var extraction = extractor.extract(file.content(), file.contentType());
            save(invoiceId, extraction);
        } catch (ExtractionException e) {
            invoices.recordFailure(invoiceId, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Reading invoice {} failed", invoiceId, e);
            invoices.recordFailure(invoiceId, "Something went wrong while reading this document. Try again.");
        }
    }

    /**
     * One at a time, because two copies of an invoice saved at the same moment would not see each other
     * in the duplicate check. A clerk may be saving too, so a clash is tried again.
     */
    private synchronized void save(Long invoiceId, InvoiceExtractor.Extraction extraction) {
        for (int attempt = 1; ; attempt++) {
            try {
                invoices.recordReading(invoiceId, extraction, extractor.modelName());
                return;
            } catch (OptimisticLockingFailureException e) {
                if (attempt == 3) {
                    throw e;
                }
            }
        }
    }
}
