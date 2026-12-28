package com.invoicecheck.checks;

/**
 * The result of one check.
 *
 * @param field     the InvoiceData field it concerns, or null if it is about the whole document
 * @param relatedId another invoice worth opening, such as the original of a duplicate, or null
 */
public record Finding(Severity severity, String field, String message, Long relatedId) {

    static Finding pass(String field, String message) {
        return new Finding(Severity.PASS, field, message, null);
    }

    static Finding info(String field, String message) {
        return new Finding(Severity.INFO, field, message, null);
    }

    static Finding warn(String field, String message) {
        return new Finding(Severity.WARN, field, message, null);
    }

    static Finding block(String field, String message) {
        return new Finding(Severity.BLOCK, field, message, null);
    }

    Finding relatedTo(Long id) {
        return new Finding(severity, field, message, id);
    }
}
