package com.invoicecheck.invoice;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** The original upload. Kept apart from Invoice so listing invoices never loads the files. */
@Entity
public class InvoiceFile {

    @Id
    private Long invoiceId;
    private byte[] content;

    protected InvoiceFile() {
    }

    public InvoiceFile(Long invoiceId, byte[] content) {
        this.invoiceId = invoiceId;
        this.content = content;
    }

    public byte[] getContent() { return content; }
}
