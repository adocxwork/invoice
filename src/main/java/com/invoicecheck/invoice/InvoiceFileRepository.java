package com.invoicecheck.invoice;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceFileRepository extends JpaRepository<InvoiceFile, Long> {
}
