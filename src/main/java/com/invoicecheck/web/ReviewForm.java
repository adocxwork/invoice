package com.invoicecheck.web;

import com.invoicecheck.invoice.DocumentType;
import com.invoicecheck.invoice.InvoiceData;
import com.invoicecheck.invoice.LineItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;

/** The editable fields on the review page. Spring fills it through the setters. */
public class ReviewForm {

    private long version;
    @NotBlank @Size(max = 100)
    private String clerk;
    private DocumentType documentType;
    @Size(max = 200)
    private String vendorName;
    @Size(max = 100)
    private String invoiceNumber;
    @DateTimeFormat(iso = ISO.DATE)
    private LocalDate invoiceDate;
    @DateTimeFormat(iso = ISO.DATE)
    private LocalDate dueDate;
    @Pattern(regexp = "[A-Za-z]{3}")
    private String currency;
    @Digits(integer = 10, fraction = 2)
    private BigDecimal subtotal;
    @Digits(integer = 10, fraction = 2)
    private BigDecimal discount;
    @Digits(integer = 10, fraction = 2)
    private BigDecimal shipping;
    @Digits(integer = 10, fraction = 2)
    private BigDecimal tax;
    @Digits(integer = 10, fraction = 2)
    private BigDecimal total;
    private List<@Valid Line> lines = new ArrayList<>();

    /** Keeps the printed date beside an unchanged date. Once a clerk types a date, theirs is the only reading. */
    InvoiceData toData(InvoiceData before) {
        return new InvoiceData(documentType, vendorName, invoiceNumber,
                invoiceDate, Objects.equals(invoiceDate, before.invoiceDate()) ? before.invoiceDateText() : null,
                dueDate, Objects.equals(dueDate, before.dueDate()) ? before.dueDateText() : null,
                currency == null ? null : currency.toUpperCase(), subtotal, discount, shipping, tax, total);
    }

    List<LineItem> toLines() {
        return lines.stream().filter(line -> !line.isEmpty())
                .map(l -> new LineItem(l.description == null ? "(no description)" : l.description,
                        l.quantity, l.unitPrice, l.amount))
                .toList();
    }

    public static class Line {

        @Size(max = 500)
        private String description;
        @Digits(integer = 10, fraction = 4)
        private BigDecimal quantity;
        @Digits(integer = 10, fraction = 4)
        private BigDecimal unitPrice;
        @Digits(integer = 10, fraction = 2)
        private BigDecimal amount;

        boolean isEmpty() {
            return description == null && quantity == null && unitPrice == null && amount == null;
        }

        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public BigDecimal getQuantity() { return quantity; }
        public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }
        public BigDecimal getUnitPrice() { return unitPrice; }
        public void setUnitPrice(BigDecimal unitPrice) { this.unitPrice = unitPrice; }
        public BigDecimal getAmount() { return amount; }
        public void setAmount(BigDecimal amount) { this.amount = amount; }
    }

    public long getVersion() { return version; }
    public void setVersion(long version) { this.version = version; }
    public String getClerk() { return clerk; }
    public void setClerk(String clerk) { this.clerk = clerk; }
    public DocumentType getDocumentType() { return documentType; }
    public void setDocumentType(DocumentType documentType) { this.documentType = documentType; }
    public String getVendorName() { return vendorName; }
    public void setVendorName(String vendorName) { this.vendorName = vendorName; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(String invoiceNumber) { this.invoiceNumber = invoiceNumber; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public void setInvoiceDate(LocalDate invoiceDate) { this.invoiceDate = invoiceDate; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal subtotal) { this.subtotal = subtotal; }
    public BigDecimal getDiscount() { return discount; }
    public void setDiscount(BigDecimal discount) { this.discount = discount; }
    public BigDecimal getShipping() { return shipping; }
    public void setShipping(BigDecimal shipping) { this.shipping = shipping; }
    public BigDecimal getTax() { return tax; }
    public void setTax(BigDecimal tax) { this.tax = tax; }
    public BigDecimal getTotal() { return total; }
    public void setTotal(BigDecimal total) { this.total = total; }
    public List<Line> getLines() { return lines; }
    public void setLines(List<Line> lines) { this.lines = lines; }
}
