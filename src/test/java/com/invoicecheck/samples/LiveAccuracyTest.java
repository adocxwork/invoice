package com.invoicecheck.samples;

import static org.assertj.core.api.Assertions.assertThat;

import com.invoicecheck.checks.Finding;
import com.invoicecheck.invoice.InvoiceIntake;
import com.invoicecheck.invoice.InvoiceService;
import com.invoicecheck.invoice.InvoiceService.Detail;
import com.invoicecheck.invoice.InvoiceStatus;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends every sample to the real Gemini API, compares each answer with samples/expected.json and writes
 * target/accuracy.md. Needs GEMINI_API_KEY in .env. Run with: mvn test -Plive
 */
@Tag("live")
@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:live;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "spring.datasource.username=sa", "spring.datasource.password="})
class LiveAccuracyTest {

    /** Four at a time. Uploads are still in order, so invoice 04 is known to be the later copy of 01. */
    @TestBean(name = "extractionExecutor")
    private Executor extractionExecutor;
    /** Fixed so the samples never become "too old". */
    @TestBean
    private Clock clock;

    @Autowired
    private InvoiceIntake intake;
    @Autowired
    private InvoiceService service;
    @Autowired
    private JsonMapper json;

    static Executor extractionExecutor() {
        return Executors.newFixedThreadPool(4);
    }

    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-12-28T12:00:00Z"), ZoneId.of("Europe/London"));
    }

    private int fieldsRight;
    private int fieldsChecked;

    @Test
    void readEverySample() throws Exception {
        var report = new StringBuilder("| File | Model | Fields right | Misread | Verdict | Expected | Reasons given |\n|---|---|---|---|---|---|---|\n");
        var unsafe = new ArrayList<String>();
        var unread = new ArrayList<String>();
        var samples = json.readTree(Files.readString(Path.of("samples/expected.json")));
        var ids = new ArrayList<Long>();
        for (var expected : samples) {
            var file = expected.get("file").asString();
            ids.add(intake.accept(file, Files.readAllBytes(Path.of("samples", file))));
        }
        var reading = (ExecutorService) extractionExecutor;
        reading.shutdown();
        assertThat(reading.awaitTermination(10, TimeUnit.MINUTES)).as("finished in time").isTrue();

        for (int i = 0; i < ids.size(); i++) {
            var expected = samples.get(i);
            var file = expected.get("file").asString();
            var detail = service.detail(ids.get(i));
            if (detail.invoice().getStatus() == InvoiceStatus.FAILED) {
                unread.add(file + ": " + detail.invoice().getFailureReason());
                continue;
            }
            int rightBefore = fieldsRight;
            int checkedBefore = fieldsChecked;
            var mistakes = mistakes(expected, detail);
            var verdict = detail.assessment().verdict().name();
            if (verdict.equals("SAFE") && (!mistakes.isEmpty() || !expected.get("verdict").asString().equals("SAFE"))) {
                unsafe.add(file);
            }
            report.append("| %s | %s | %d of %d | %s | %s | %s | %s |%n".formatted(file,
                    detail.invoice().getAiModel(), fieldsRight - rightBefore,
                    fieldsChecked - checkedBefore, mistakes.isEmpty() ? "none" : String.join("; ", mistakes), verdict,
                    expected.get("verdict").asString(),
                    String.join("; ", detail.assessment().problems().stream().map(Finding::message).toList())));
        }
        report.append("\nFields right: %d of %d%n".formatted(fieldsRight, fieldsChecked));
        Files.writeString(Path.of("target/accuracy.md"), report);
        System.out.println(report);

        assertThat(unread).as("documents the AI service did not read").isEmpty();
        // The one failure that costs the council money: calling a wrong reading safe.
        assertThat(unsafe).as("misread or unpayable invoices marked safe").isEmpty();
    }

    private List<String> mistakes(JsonNode expected, Detail detail) {
        var data = detail.invoice().getData();
        var mistakes = new ArrayList<String>();
        compare("vendor", expected, data.vendorName(), mistakes);
        compare("number", expected, data.invoiceNumber(), mistakes);
        compare("date", expected, data.invoiceDate(), mistakes);
        compare("due", expected, data.dueDate(), mistakes);
        compare("currency", expected, data.currency(), mistakes);
        compare("subtotal", expected, data.subtotal(), mistakes);
        compare("tax", expected, data.tax(), mistakes);
        compare("total", expected, data.total(), mistakes);
        compare("lines", expected, detail.lines().size(), mistakes);
        return mistakes;
    }

    /** A field left out of expected.json is not scored. */
    private void compare(String field, JsonNode expected, Object actual, List<String> mistakes) {
        if (!expected.has(field)) {
            return;
        }
        fieldsChecked++;
        var want = expected.get(field);
        boolean right = want.isNull() ? actual == null : switch (actual) {
            case null -> false;
            case BigDecimal amount -> amount.compareTo(want.decimalValue()) == 0;
            case LocalDate date -> date.toString().equals(want.asString());
            case Integer count -> count == want.asInt();
            default -> actual.toString().equalsIgnoreCase(want.asString());
        };
        if (right) {
            fieldsRight++;
        } else {
            mistakes.add(field + " should be " + (want.isNull() ? "blank" : want.asString()) + ", got " + actual);
        }
    }
}
