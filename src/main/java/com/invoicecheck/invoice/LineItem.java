package com.invoicecheck.invoice;

import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

@Embeddable
public record LineItem(String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount) {
}
