package com.invoicecheck.checks;

import java.util.List;
import java.util.stream.Stream;

/** Everything the checks found. The verdict comes only from these rules, never from the AI. */
public record Assessment(List<Finding> findings) {

    public Verdict verdict() {
        if (!of(Severity.BLOCK).isEmpty()) {
            return Verdict.BLOCKED;
        }
        return of(Severity.WARN).isEmpty() ? Verdict.SAFE : Verdict.REVIEW;
    }

    public List<Finding> of(Severity severity) {
        return findings.stream().filter(f -> f.severity() == severity).toList();
    }

    /** Problems first: blocks, then warnings. */
    public List<Finding> problems() {
        return Stream.concat(of(Severity.BLOCK).stream(), of(Severity.WARN).stream()).toList();
    }

    public List<Finding> problemsFor(String field) {
        return problems().stream().filter(f -> field.equals(f.field())).toList();
    }
}
