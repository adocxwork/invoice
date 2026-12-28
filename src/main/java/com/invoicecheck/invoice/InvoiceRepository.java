package com.invoicecheck.invoice;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    List<Invoice> findByStatusInOrderByIdDesc(Collection<InvoiceStatus> statuses);

    long countByStatusIn(Collection<InvoiceStatus> statuses);

    long countByUploadedAtGreaterThanEqual(Instant since);

    Optional<Invoice> findFirstBySha256AndStatusNotOrderById(String sha256, InvoiceStatus status);

    /**
     * Invoices this one could be a repeat of: anything approved, or uploaded earlier and still open.
     * Later uploads are left out so that of two copies, only the second is blocked.
     */
    @Query("""
            select i from Invoice i
            where i.id <> :id
              and (i.status = InvoiceStatus.APPROVED or (i.status = InvoiceStatus.IN_REVIEW and i.id < :id))
              and (i.vendorKey = :vendorKey or i.invoiceKey = :invoiceKey)
            order by i.id""")
    List<Invoice> findPossibleOriginals(Long id, String vendorKey, String invoiceKey);

    /** A single UPDATE, so two people exporting together can never send the same invoice twice. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Invoice i set i.exportBatch = :batch
            where i.status = InvoiceStatus.APPROVED and i.exportBatch is null""")
    int claimForExport(String batch);

    List<Invoice> findByExportBatchOrderById(String batch);

    long countByStatusAndExportBatchIsNull(InvoiceStatus status);

    @Query("select distinct i.exportBatch from Invoice i where i.exportBatch is not null order by i.exportBatch desc")
    List<String> findExportBatches();
}
