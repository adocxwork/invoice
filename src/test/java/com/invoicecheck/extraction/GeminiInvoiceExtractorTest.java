package com.invoicecheck.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.invoicecheck.config.AppProperties;
import com.invoicecheck.invoice.DocumentType;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** Checks how we talk to Gemini, using canned replies. No network is used. */
class GeminiInvoiceExtractorTest {

    private static final String ANSWER = """
            {"document_type":"INVOICE","invoice_count":1,"vendor_name":" Acme Ltd ","invoice_number":"A-1",
             "invoice_date":"2026-12-04","invoice_date_text":"04/12/2026","due_date":"soon","due_date_text":null,
             "currency":"gbp","line_items":[{"description":"","quantity":1,"unit_price":10.5,"amount":10.5}],
             "subtotal":10.5,"discount":-1,"shipping":null,"tax":null,"total":10.10,
             "unclear_fields":["total","made_up_field"]}""";

    private final JsonMapper json = JsonMapper.builder().build();
    private final RestClient.Builder builder = RestClient.builder().baseUrl("https://gemini.test");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    @Test
    void sendsTheDocumentAndCleansTheAnswer() {
        server.expect(requestTo("https://gemini.test/v1beta/interactions"))
                .andExpect(header("x-goog-api-key", "key"))
                .andExpect(jsonPath("$.store").value(false))
                .andExpect(jsonPath("$.input[0].type").value("document"))
                .andExpect(jsonPath("$.input[0].data").value("cGRm"))
                .andExpect(jsonPath("$.response_format.schema.properties.total").exists())
                .andRespond(withSuccess(reply("completed", ANSWER), MediaType.APPLICATION_JSON));

        var read = extractor("key").extract("pdf".getBytes(), "application/pdf").invoice();
        var data = read.toData();
        assertThat(data.documentType()).isEqualTo(DocumentType.INVOICE);
        assertThat(data.vendorName()).isEqualTo("Acme Ltd");
        assertThat(data.invoiceDate()).isEqualTo(LocalDate.of(2026, 12, 4));
        assertThat(data.dueDate()).isNull();
        assertThat(data.currency()).isEqualTo("GBP");
        assertThat(data.discount()).isEqualByComparingTo("1");
        assertThat(data.total()).isEqualTo(new BigDecimal("10.10"));
        assertThat(read.toLines().getFirst().description()).isEqualTo("(no description)");
        assertThat(read.toUnclearFields()).containsExactly("total");
        server.verify();
    }

    @Test
    void movesToTheNextModelWhenTheFirstIsBusy() {
        server.expect(ExpectedCount.once(), requestTo("https://gemini.test/v1beta/interactions"))
                .andExpect(jsonPath("$.model").value("first"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(ExpectedCount.once(), requestTo("https://gemini.test/v1beta/interactions"))
                .andExpect(jsonPath("$.model").value("second"))
                .andRespond(withSuccess(reply("completed", ANSWER), MediaType.APPLICATION_JSON));
        assertThat(extractor("key").extract(new byte[] {1}, "image/png").model()).isEqualTo("second");
        server.verify();
    }

    @Test
    void doesNotRetryARefusedKey() {
        server.expect(ExpectedCount.once(), requestTo("https://gemini.test/v1beta/interactions"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertFails("key", "refused our key");
        server.verify();
    }

    @Test
    void unfinishedOrBrokenAnswersAreFailuresNotData() {
        server.expect(ExpectedCount.once(), requestTo("https://gemini.test/v1beta/interactions"))
                .andRespond(withSuccess(reply("incomplete", ANSWER), MediaType.APPLICATION_JSON));
        assertFails("key", "did not finish");
        server.reset();
        server.expect(ExpectedCount.once(), requestTo("https://gemini.test/v1beta/interactions"))
                .andRespond(withSuccess(reply("completed", "{\"total\": 12"), MediaType.APPLICATION_JSON));
        assertFails("key", "not in the expected form");
    }

    @Test
    void aMissingKeyIsExplained() {
        assertFails("", "GEMINI_API_KEY is missing");
    }

    private void assertFails(String key, String message) {
        assertThatThrownBy(() -> extractor(key).extract(new byte[] {1}, "image/png"))
                .isInstanceOf(ExtractionException.class).hasMessageContaining(message);
    }

    private GeminiInvoiceExtractor extractor(String key) {
        return new GeminiInvoiceExtractor(builder.build(), new AppProperties.Gemini(key, List.of("first", "second"), "unused"), json,
                List.of(Duration.ofMillis(1)));
    }

    private String reply(String status, String text) {
        return json.writeValueAsString(Map.of("status", status, "steps", List.of(
                Map.of("type", "thought", "content", List.of()),
                Map.of("type", "model_output", "content", List.of(Map.of("type", "text", "text", text))))));
    }
}
