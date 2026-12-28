package com.invoicecheck.web;

import com.invoicecheck.checks.Assessment;
import com.invoicecheck.checks.Finding;
import com.invoicecheck.invoice.ExportService;
import com.invoicecheck.invoice.InvoiceData;
import com.invoicecheck.invoice.InvoiceService;
import com.invoicecheck.invoice.InvoiceStatus;
import com.invoicecheck.invoice.LineItem;
import com.invoicecheck.invoice.ReviewException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Structured data out: one invoice as JSON, or a batch of approved invoices as CSV. */
@Controller
public class ExportController {

    private final ExportService exports;
    private final InvoiceService service;

    public ExportController(ExportService exports, InvoiceService service) {
        this.exports = exports;
        this.service = service;
    }

    record InvoiceJson(Long id, InvoiceStatus status, String verdict, InvoiceData data, List<LineItem> lines,
                       List<Finding> findings) {
    }

    @GetMapping("/invoices/{id}/data.json")
    @ResponseBody
    InvoiceJson json(@PathVariable Long id) {
        var detail = service.detail(id);
        Assessment assessment = detail.assessment();
        return new InvoiceJson(id, detail.invoice().getStatus(),
                assessment.findings().isEmpty() ? null : assessment.verdict().name(),
                detail.invoice().getData(), detail.lines(), assessment.findings());
    }

    @PostMapping("/exports")
    String create(RedirectAttributes flash) {
        try {
            flash.addFlashAttribute("newBatch", exports.createBatch());
        } catch (ReviewException e) {
            flash.addFlashAttribute("problems", List.of(e.getMessage()));
        }
        return "redirect:/?show=approved";
    }

    @GetMapping("/exports/{batch}.csv")
    ResponseEntity<String> download(@PathVariable String batch) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"approved-invoices-" + batch.replaceAll("[^0-9-]", "") + ".csv\"")
                .body(exports.csv(batch));
    }
}
