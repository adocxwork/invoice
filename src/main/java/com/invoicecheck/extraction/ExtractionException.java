package com.invoicecheck.extraction;

/** Reading failed. The message is shown to the clerk, so it must be plain and say what to do. */
public class ExtractionException extends RuntimeException {

    public ExtractionException(String message) {
        super(message);
    }

    public ExtractionException(String message, Throwable cause) {
        super(message, cause);
    }
}
