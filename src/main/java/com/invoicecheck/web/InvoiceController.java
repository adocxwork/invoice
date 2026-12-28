package com.invoicecheck.web;

import com.invoicecheck.config.AppProperties;
import com.invoicecheck.checks.InvoiceChecker;
import com.invoicecheck.invoice.DocumentType;
import com.invoicecheck.invoice.InvoiceIntake;
import com.invoicecheck.invoice.InvoiceRepository;
import com.invoicecheck.invoice.InvoiceService;
import com.invoicecheck.invoice.InvoiceStatus;
import com.invoicecheck.invoice.ReviewException;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.propertyeditors.StringTrimmerEditor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class InvoiceController {

    private static final List<InvoiceStatus> OPEN =
            List.of(InvoiceStatus.PROCESSING, InvoiceStatus.FAILED, InvoiceStatus.IN_REVIEW);

    private final InvoiceService service;
    private final InvoiceIntake intake;
    private final InvoiceRepository invoices;
    private final AppProperties properties;

    public InvoiceController(InvoiceService service, InvoiceIntake intake, InvoiceRepository invoices,
                             AppProperties properties) {
        this.service = service;
        this.intake = intake;
        this.invoices = invoices;
        this.properties = properties;
    }

    /** Blank boxes become null, meaning "not on the invoice". */
    @InitBinder
    void trimText(WebDataBinder binder) {
        binder.registerCustomEditor(String.class, new StringTrimmerEditor(true));
    }

    @ModelAttribute("settings")
    AppProperties settings() {
        return properties;
    }

    @GetMapping("/")
    String queue(@RequestParam(defaultValue = "open") String show, Model model) {
        var statuses = switch (show) {
            case "approved" -> List.of(InvoiceStatus.APPROVED);
            case "rejected" -> List.of(InvoiceStatus.REJECTED);
            default -> OPEN;
        };
        var rows = invoices.findByStatusInOrderByIdDesc(statuses);
        model.addAttribute("show", show);
        model.addAttribute("invoices", rows);
        model.addAttribute("reading", rows.stream().anyMatch(i -> i.getStatus() == InvoiceStatus.PROCESSING));
        model.addAttribute("openCount", invoices.countByStatusIn(OPEN));
        model.addAttribute("approvedCount", invoices.countByStatusIn(List.of(InvoiceStatus.APPROVED)));
        model.addAttribute("rejectedCount", invoices.countByStatusIn(List.of(InvoiceStatus.REJECTED)));
        model.addAttribute("exportable", invoices.countByStatusAndExportBatchIsNull(InvoiceStatus.APPROVED));
        model.addAttribute("batches", invoices.findExportBatches());
        return "queue";
    }

    @PostMapping("/invoices")
    String upload(@RequestParam("files") List<MultipartFile> files, RedirectAttributes flash) throws IOException {
        var problems = new ArrayList<String>();
        var added = new ArrayList<Long>();
        for (var file : files) {
            try {
                added.add(intake.accept(cleanName(file.getOriginalFilename()), file.getBytes()));
            } catch (ReviewException e) {
                problems.add(e.getMessage());
            }
        }
        flash.addFlashAttribute("problems", problems);
        return added.size() == 1 && problems.isEmpty() ? "redirect:/invoices/" + added.getFirst() : "redirect:/";
    }

    @GetMapping("/invoices/{id}")
    String review(@PathVariable Long id, Model model, HttpSession session) {
        var detail = service.detail(id);
        model.addAttribute("detail", detail);
        model.addAttribute("invoice", detail.invoice());
        model.addAttribute("data", detail.invoice().getData());
        model.addAttribute("lines", detail.lines());
        model.addAttribute("assessment", detail.assessment());
        model.addAttribute("documentTypes", DocumentType.values());
        model.addAttribute("clerk", session.getAttribute("clerk"));
        return "review";
    }

    @GetMapping("/invoices/{id}/file")
    ResponseEntity<byte[]> file(@PathVariable Long id) {
        var file = service.file(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(file.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(file.content());
    }

    @PostMapping("/invoices/{id}/correct")
    String correct(@PathVariable Long id, @Valid ReviewForm form, BindingResult errors, RedirectAttributes flash,
                   HttpSession session) {
        if (errors.hasErrors()) {
            var fields = errors.getFieldErrors().stream()
                    .map(e -> InvoiceChecker.fieldName(e.getField())).distinct().collect(Collectors.joining(", "));
            return back(id, flash, "Not saved. Check these fields: " + fields + ".");
        }
        return act(id, form.getClerk(), flash, session, "Saved. All checks have been run again.", () ->
                service.correct(id, form.getVersion(), form.getClerk(),
                        form.toData(service.detail(id).invoice().getData()), form.toLines()));
    }

    @PostMapping("/invoices/{id}/approve")
    String approve(@PathVariable Long id, @RequestParam long version, @RequestParam(required = false) String clerk,
                   @RequestParam(required = false) String note, RedirectAttributes flash, HttpSession session) {
        return act(id, clerk, flash, session, "Approved.", () -> service.approve(id, version, clerk, note));
    }

    @PostMapping("/invoices/{id}/reject")
    String reject(@PathVariable Long id, @RequestParam long version, @RequestParam(required = false) String clerk,
                  @RequestParam(required = false) String note, RedirectAttributes flash, HttpSession session) {
        return act(id, clerk, flash, session, "Rejected.", () -> service.reject(id, version, clerk, note));
    }

    @PostMapping("/invoices/{id}/read-again")
    String readAgain(@PathVariable Long id, RedirectAttributes flash) {
        try {
            intake.readAgain(id);
        } catch (ReviewException e) {
            return back(id, flash, e.getMessage());
        }
        return "redirect:/invoices/" + id;
    }

    private String act(Long id, String clerk, RedirectAttributes flash, HttpSession session, String done, Runnable action) {
        if (clerk == null || clerk.length() > 100) {
            return back(id, flash, "Enter your name first, so the history shows who did this.");
        }
        session.setAttribute("clerk", clerk);
        try {
            action.run();
            flash.addFlashAttribute("done", done);
        } catch (ReviewException e) {
            return back(id, flash, e.getMessage());
        } catch (OptimisticLockingFailureException e) {
            return back(id, flash, "Someone else changed this invoice at the same moment. Check it again below.");
        } catch (DataIntegrityViolationException e) {
            return back(id, flash, "Not saved. This invoice may already have been approved. Check it again below.");
        }
        return "redirect:/invoices/" + id;
    }

    private static String back(Long id, RedirectAttributes flash, String problem) {
        flash.addFlashAttribute("problems", List.of(problem));
        return "redirect:/invoices/" + id;
    }

    private static String cleanName(String name) {
        if (name == null || name.isBlank()) {
            return "Unnamed file";
        }
        var clean = name.replaceAll(".*[/\\\\]", "").replaceAll("\\p{Cntrl}", "");
        return clean.length() > 255 ? clean.substring(clean.length() - 255) : clean;
    }
}
