package com.invoicecheck.checks;

public enum Severity {
    /** A check that ran and was satisfied. */
    PASS,
    /** Worth knowing, does not change the verdict. */
    INFO,
    /** A person must look before approving. */
    WARN,
    /** Cannot be approved as it stands. */
    BLOCK
}
