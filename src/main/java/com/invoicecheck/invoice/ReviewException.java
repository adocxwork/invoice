package com.invoicecheck.invoice;

/** A clerk's action was refused. The message is shown to them. */
public class ReviewException extends RuntimeException {

    public ReviewException(String message) {
        super(message);
    }
}
