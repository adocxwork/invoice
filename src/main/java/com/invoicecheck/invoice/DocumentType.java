package com.invoicecheck.invoice;

public enum DocumentType {
    INVOICE("Invoice"),
    CREDIT_NOTE("Credit note"),
    STATEMENT("Statement of account"),
    QUOTE("Quote or pro forma"),
    RECEIPT("Receipt"),
    OTHER("Something else");

    private final String label;

    DocumentType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
