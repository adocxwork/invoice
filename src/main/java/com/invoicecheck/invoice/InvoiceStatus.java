package com.invoicecheck.invoice;

public enum InvoiceStatus {
    /** Waiting for, or being read by, the AI. */
    PROCESSING,
    /** The AI could not read it. The clerk can retry or type the fields in. */
    FAILED,
    /** Read and checked, waiting for a clerk. */
    IN_REVIEW,
    APPROVED,
    REJECTED
}
