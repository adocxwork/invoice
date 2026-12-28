package com.invoicecheck.extraction;

/** Turns a document into structured data. An interface so the AI service can be swapped or faked in tests. */
public interface InvoiceExtractor {

    Extraction extract(byte[] content, String contentType);

    String modelName();

    record Extraction(ExtractedInvoice invoice, String rawResponse) {
    }
}
