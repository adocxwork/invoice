package com.invoicecheck.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.invoicecheck.checks.Verdict;
import com.invoicecheck.extraction.ExtractedInvoice;
import com.invoicecheck.extraction.ExtractionException;
import com.invoicecheck.extraction.InvoiceExtractor;
import com.invoicecheck.invoice.Invoice;
import com.invoicecheck.invoice.InvoiceRepository;
import com.invoicecheck.invoice.InvoiceStatus;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;

/** Drives the real pages and database from upload to export. Only the AI is replaced. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReviewFlowTest {

    /** What the pretend AI will answer next. Null makes it fail. */
    private static ExtractedInvoice answer;

    @TestBean(name = "extractionExecutor")
    private Executor extractionExecutor;
    @TestBean
    private Clock clock;

    @Autowired
    private MockMvc web;
    @Autowired
    private InvoiceRepository invoices;
    @Autowired
    private JdbcTemplate database;

    static Executor extractionExecutor() {
        return new SyncTaskExecutor();
    }

    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneId.of("Europe/London"));
    }

    @TestConfiguration
    static class PretendAi {
        @Bean
        @Primary
        InvoiceExtractor pretendExtractor() {
            return new InvoiceExtractor() {
                @Override
                public Extraction extract(byte[] content, String contentType) {
                    if (answer == null) {
                        throw new ExtractionException("The AI service's usage limit is reached.");
                    }
                    return new Extraction(answer, "{}");
                }

                @Override
                public String modelName() {
                    return "pretend";
                }
            };
        }
    }

    @BeforeEach
    void emptyDatabase() {
        for (var table : List.of("audit_event", "invoice_line", "invoice_file", "invoice")) {
            database.update("delete from " + table);
        }
    }

    @Test
    void aSafeInvoiceIsApprovedAndExportedOnce() throws Exception {
        var invoice = upload("01-clean-digital.pdf", northgate("Northgate Stationery Ltd", "INV-2041"));
        assertThat(invoice.getVerdict()).isEqualTo(Verdict.SAFE);
        web.perform(get("/invoices/" + invoice.getId())).andExpect(status().isOk())
                .andExpect(content().string(containsString("Every check passed")));

        approve(invoice, null);
        assertThat(reload(invoice).getStatus()).isEqualTo(InvoiceStatus.APPROVED);
        web.perform(get("/?show=approved")).andExpect(content().string(containsString("Export 1 new invoice")));

        var batch = web.perform(post("/exports")).andReturn().getFlashMap().get("newBatch");
        web.perform(get("/exports/" + batch + ".csv")).andExpect(status().isOk())
                .andExpect(content().string(containsString(",Northgate Stationery Ltd,INV-2041,2026-12-04,2027-01-03,GBP,372.00,,,74.40,446.40,Sam,")));
        web.perform(post("/exports")).andExpect(flash().attributeExists("problems"));
    }

    @Test
    void theSameInvoiceSentAgainAsAScanCannotBeApproved() throws Exception {
        approve(upload("01-clean-digital.pdf", northgate("Northgate Stationery Ltd", "INV-2041")), null);
        var copy = upload("04-resent-copy-of-01.jpg", northgate("Northgate Stationery Limited", "INV 2041"));

        assertThat(copy.getVerdict()).isEqualTo(Verdict.BLOCKED);
        web.perform(get("/invoices/" + copy.getId()))
                .andExpect(content().string(containsString("Duplicate of invoice INV-2041")))
                .andExpect(content().string(not(containsString("Approve for payment"))));
        // Even a hand-made request is refused.
        approve(copy, "please");
        assertThat(reload(copy).getStatus()).isEqualTo(InvoiceStatus.IN_REVIEW);
    }

    @Test
    void ofTwoOpenCopiesOnlyTheSecondIsBlockedAndRejectingTheFirstFreesIt() throws Exception {
        var first = upload("01-clean-digital.pdf", northgate("Northgate Stationery Ltd", "INV-2041"));
        var second = upload("04-resent-copy-of-01.jpg", northgate("Northgate Stationery Ltd", "INV-2041"));
        assertThat(reload(first).getVerdict()).isEqualTo(Verdict.SAFE);
        assertThat(second.getVerdict()).isEqualTo(Verdict.BLOCKED);

        web.perform(post("/invoices/" + first.getId() + "/reject").param("version", version(first))
                .param("clerk", "Sam").param("note", "Wrong department"));
        assertThat(reload(second).getVerdict()).isEqualTo(Verdict.REVIEW);
    }

    @Test
    void theExactSameFileIsNotAddedTwice() throws Exception {
        upload("01-clean-digital.pdf", northgate("Northgate Stationery Ltd", "INV-2041"));
        web.perform(multipart("/invoices").file(file("01-clean-digital.pdf"))).andExpect(flash().attributeExists("problems"));
        assertThat(invoices.count()).isEqualTo(1);
    }

    @Test
    void warningsNeedANoteBeforeApproval() throws Exception {
        var scan = upload("04-resent-copy-of-01.jpg", northgate("Northgate Stationery Ltd", "INV-2041"));
        approve(scan, null);
        assertThat(reload(scan).getStatus()).isEqualTo(InvoiceStatus.IN_REVIEW);
        approve(scan, "Compared all four with the scan");
        assertThat(reload(scan).getStatus()).isEqualTo(InvoiceStatus.APPROVED);
    }

    @Test
    void aCorrectionIsCheckedAgainAndRecorded() throws Exception {
        var misread = upload("01-clean-digital.pdf", northgate("Northgate Stationery Ltd", null));
        assertThat(misread.getVerdict()).isEqualTo(Verdict.BLOCKED);

        web.perform(post("/invoices/" + misread.getId() + "/correct").param("version", version(misread)).param("clerk", "Sam")
                .param("documentType", "INVOICE").param("vendorName", "Northgate Stationery Ltd").param("invoiceNumber", "INV-2041")
                .param("invoiceDate", "2026-12-04").param("dueDate", "2027-01-03").param("currency", "gbp")
                .param("subtotal", "372.00").param("tax", "74.40").param("total", "446.40").param("discount", "")
                .param("lines[0].description", "Paper").param("lines[0].quantity", "12").param("lines[0].unitPrice", "31")
                .param("lines[0].amount", "372.00").param("lines[1].description", ""));

        assertThat(reload(misread).getVerdict()).isEqualTo(Verdict.SAFE);
        web.perform(get("/invoices/" + misread.getId()))
                .andExpect(content().string(containsString("Invoice number: (blank) → INV-2041")));
    }

    @Test
    void anOutOfDatePageCannotApprove() throws Exception {
        var invoice = upload("01-clean-digital.pdf", northgate("Northgate Stationery Ltd", "INV-2041"));
        web.perform(post("/invoices/" + invoice.getId() + "/approve").param("version", "0").param("clerk", "Sam"))
                .andExpect(flash().attributeExists("problems"));
        assertThat(reload(invoice).getStatus()).isEqualTo(InvoiceStatus.IN_REVIEW);
    }

    @Test
    void whenTheAiFailsTheClerkCanTryAgain() throws Exception {
        var invoice = upload("01-clean-digital.pdf", null);
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.FAILED);
        web.perform(get("/invoices/" + invoice.getId())).andExpect(content().string(containsString("usage limit is reached")));

        answer = northgate("Northgate Stationery Ltd", "INV-2041");
        web.perform(post("/invoices/" + invoice.getId() + "/read-again"));
        assertThat(reload(invoice).getVerdict()).isEqualTo(Verdict.SAFE);
    }

    @Test
    void filesWeCannotReadAreRefused() throws Exception {
        web.perform(multipart("/invoices").file(new MockMultipartFile("files", "invoice.pdf", "application/pdf", "hello".getBytes())))
                .andExpect(flash().attribute("problems", List.of("invoice.pdf was not added: it is not a PDF, JPEG or PNG.")));
        web.perform(multipart("/invoices").file(new MockMultipartFile("files", "bad.pdf", "application/pdf", "%PDF-1.7 broken".getBytes())))
                .andExpect(flash().attribute("problems", List.of("bad.pdf was not added: it is damaged and cannot be opened.")));
        web.perform(get("/invoices/999999")).andExpect(status().isNotFound());
    }

    private Invoice upload(String sample, ExtractedInvoice aiAnswer) throws Exception {
        answer = aiAnswer;
        var location = web.perform(multipart("/invoices").file(file(sample))).andReturn().getResponse().getRedirectedUrl();
        return invoices.findById(Long.valueOf(location.replace("/invoices/", ""))).orElseThrow();
    }

    private static MockMultipartFile file(String sample) throws Exception {
        return new MockMultipartFile("files", sample, null, Files.readAllBytes(Path.of("samples", sample)));
    }

    private void approve(Invoice invoice, String note) throws Exception {
        var request = post("/invoices/" + invoice.getId() + "/approve").param("version", version(invoice)).param("clerk", "Sam");
        web.perform(note == null ? request : request.param("note", note)).andExpect(status().is3xxRedirection());
    }

    private Invoice reload(Invoice invoice) {
        return invoices.findById(invoice.getId()).orElseThrow();
    }

    private String version(Invoice invoice) {
        return String.valueOf(reload(invoice).getVersion());
    }

    private static ExtractedInvoice northgate(String vendor, String number) {
        return new ExtractedInvoice("INVOICE", 1, vendor, number, "2026-12-04", "4 December 2026", "2027-01-03",
                "3 January 2027", "GBP", List.of(
                line("A4 copier paper, box of 5 reams", 12, "18.50", "222.00"),
                line("Lever arch files, black", 40, "2.15", "86.00"),
                line("Whiteboard markers, pack of 8", 10, "6.40", "64.00")),
                new BigDecimal("372.00"), null, null, new BigDecimal("74.40"), new BigDecimal("446.40"), List.of());
    }

    private static ExtractedInvoice.Line line(String description, int quantity, String price, String amount) {
        return new ExtractedInvoice.Line(description, new BigDecimal(quantity), new BigDecimal(price), new BigDecimal(amount));
    }
}
