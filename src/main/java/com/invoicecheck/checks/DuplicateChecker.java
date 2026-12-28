package com.invoicecheck.checks;

import com.invoicecheck.invoice.Invoice;
import com.invoicecheck.invoice.InvoiceStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** Looks for an invoice we have already seen. This is the check that answers the council's double payment. */
@Component
public class DuplicateChecker {

    /** Same supplier and same total this close together is suspicious. Monthly charges fall outside it. */
    static final int CLOSE_DAYS = 14;

    public List<Finding> check(Invoice invoice, List<Invoice> possibleOriginals) {
        var findings = new ArrayList<Finding>();
        for (var other : possibleOriginals) {
            var finding = compare(invoice, other);
            if (finding != null) {
                findings.add(finding.relatedTo(other.getId()));
            }
        }
        if (findings.isEmpty()) {
            findings.add(Finding.pass("invoiceNumber", "No earlier invoice looks like this one"));
        }
        return findings;
    }

    private Finding compare(Invoice invoice, Invoice other) {
        boolean sameVendor = invoice.getVendorKey() != null && invoice.getVendorKey().equals(other.getVendorKey());
        boolean sameNumber = invoice.getInvoiceKey() != null && invoice.getInvoiceKey().equals(other.getInvoiceKey());
        boolean sameTotal = sameAmount(invoice.getData().total(), other.getData().total());
        var description = "invoice %s from %s, %s".formatted(other.getData().invoiceNumber(),
                other.getData().vendorName(),
                other.getStatus() == InvoiceStatus.APPROVED ? "already approved for payment" : "already waiting for review");

        if (sameVendor && sameNumber) {
            return Finding.block("invoiceNumber", "Duplicate of " + description);
        }
        if (sameNumber && sameTotal) {
            return Finding.warn("vendorName",
                    "Same number and total as " + description + ". Check whether the supplier is the same");
        }
        if (sameVendor && sameTotal && close(invoice.getData().invoiceDate(), other.getData().invoiceDate())) {
            return Finding.warn("invoiceNumber",
                    "Same supplier, same total and a similar date as " + description + ". Check it is not a repeat");
        }
        return null;
    }

    private static boolean sameAmount(BigDecimal a, BigDecimal b) {
        return a != null && b != null && a.compareTo(b) == 0;
    }

    private static boolean close(LocalDate a, LocalDate b) {
        // With a date missing we cannot rule a repeat out, so treat it as close.
        return Objects.isNull(a) || Objects.isNull(b) || Math.abs(ChronoUnit.DAYS.between(a, b)) <= CLOSE_DAYS;
    }
}
