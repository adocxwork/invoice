package com.invoicecheck.invoice;

import com.invoicecheck.config.AppProperties;
import com.invoicecheck.extraction.DocumentReader;
import com.invoicecheck.extraction.ExtractionWorker;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/** Accepts files and hands them to the background reader. */
@Service
public class InvoiceIntake {

    private final InvoiceService service;
    private final InvoiceRepository invoices;
    private final DocumentReader reader;
    private final ExtractionWorker worker;
    private final AppProperties properties;

    public InvoiceIntake(InvoiceService service, InvoiceRepository invoices, DocumentReader reader,
                         ExtractionWorker worker, AppProperties properties) {
        this.service = service;
        this.invoices = invoices;
        this.reader = reader;
        this.worker = worker;
        this.properties = properties;
    }

    /** @throws ReviewException with a message for the clerk when the file is not accepted */
    public Long accept(String filename, byte[] content) {
        if (content.length == 0) {
            throw new ReviewException(filename + " is empty.");
        }
        var sha256 = sha256(content);
        var original = invoices.findFirstBySha256AndStatusNotOrderById(sha256, InvoiceStatus.REJECTED);
        if (original.isPresent()) {
            throw new ReviewException(filename + " was not added: this exact file is already here as invoice #"
                    + original.get().getId() + ".");
        }
        if (service.uploadedToday() >= properties.maxUploadsPerDay()) {
            throw new ReviewException(filename + " was not added: today's limit of "
                    + properties.maxUploadsPerDay() + " uploads is reached.");
        }
        DocumentReader.Document document;
        try {
            document = reader.read(content);
        } catch (IllegalArgumentException e) {
            throw new ReviewException(filename + " was not added: it " + e.getMessage() + ".");
        }
        var id = service.create(filename, document, sha256, content);
        worker.read(id);
        return id;
    }

    public void readAgain(Long id) {
        service.restartReading(id);
        worker.read(id);
    }

    /** Picks up anything that was still being read when the app last stopped. */
    @EventListener(ApplicationReadyEvent.class)
    void resumeUnfinished() {
        invoices.findByStatusInOrderByIdDesc(List.of(InvoiceStatus.PROCESSING)).reversed()
                .forEach(invoice -> worker.read(invoice.getId()));
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
