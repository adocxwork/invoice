package com.invoicecheck.invoice;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The facts read from one invoice. Any of them can be null, meaning "not found on the document".
 * The *Text fields hold the date exactly as printed, so our own code can check the AI's reading of it.
 */
@Embeddable
public record InvoiceData(
        @Enumerated(EnumType.STRING) DocumentType documentType,
        String vendorName,
        String invoiceNumber,
        LocalDate invoiceDate,
        String invoiceDateText,
        LocalDate dueDate,
        String dueDateText,
        String currency,
        BigDecimal subtotal,
        BigDecimal discount,
        BigDecimal shipping,
        BigDecimal tax,
        BigDecimal total) {

    public static final InvoiceData EMPTY =
            new InvoiceData(null, null, null, null, null, null, null, null, null, null, null, null, null);
}
