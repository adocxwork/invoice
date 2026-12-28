package com.invoicecheck.invoice;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;

/** One line of an invoice's history. Rows are only ever added. */
@Entity
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long invoiceId;
    private Instant happenedAt;
    private String actor;
    private String action;
    private String detail;

    protected AuditEvent() {
    }

    public AuditEvent(Long invoiceId, Instant happenedAt, String actor, String action, String detail) {
        this.invoiceId = invoiceId;
        this.happenedAt = happenedAt;
        this.actor = actor;
        this.action = action;
        this.detail = detail.length() > 4000 ? detail.substring(0, 3997) + "..." : detail;
    }

    public Instant getHappenedAt() { return happenedAt; }
    public String getActor() { return actor; }
    public String getAction() { return action; }
    public String getDetail() { return detail; }
}
