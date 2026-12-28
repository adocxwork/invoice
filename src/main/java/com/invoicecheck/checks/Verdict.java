package com.invoicecheck.checks;

public enum Verdict {
    SAFE("Safe to approve"),
    REVIEW("Needs a human look"),
    BLOCKED("Do not pay");

    private final String label;

    Verdict(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
