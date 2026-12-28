package com.invoicecheck.checks;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The small text rules everything else depends on: matching keys, printed dates and amounts in text. */
class ReadingRulesTest {

    @ParameterizedTest
    @ValueSource(strings = {"INV-2041", "inv 2041", "Invoice No. 2041", "INV-02041", "INV-2O4l", "2041"})
    void differentWaysOfWritingAnInvoiceNumberMatch(String number) {
        assertThat(Keys.invoiceNumber(number)).isEqualTo("2041");
    }

    @Test
    void differentInvoiceNumbersDoNotMatch() {
        assertThat(Keys.invoiceNumber("INV-2041")).isNotEqualTo(Keys.invoiceNumber("INV-2042"));
        assertThat(Keys.invoiceNumber("INV")).isEqualTo("1NV");
        assertThat(Keys.invoiceNumber(" - ")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Smith & Sons Ltd", "SMITH AND SONS LIMITED", "The Smith & Sons Co. Ltd.", "Smith & Söns"})
    void differentWaysOfWritingASupplierMatch(String name) {
        assertThat(Keys.vendor(name)).isEqualTo("smithandsons");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            2026-12-04        | 2026-12-04 | false
            04/12/2026        | 2026-12-04 | true
            4.12.26           | 2026-12-04 | true
            12/12/2026        | 2026-12-12 | false
            25/12/2026        | 2026-12-25 | false
            12/25/2026        | 2026-12-25 | false
            4 December 2026   | 2026-12-04 | false
            27th Nov 2026     | 2026-11-27 | false
            04-Dec-26         | 2026-12-04 | false
            December 4, 2026  | 2026-12-04 | false
            """)
    void printedDatesAreReadDayFirst(String printed, LocalDate expected, boolean ambiguous) {
        assertThat(PrintedDate.parse(printed)).contains(new PrintedDate(expected, ambiguous));
    }

    @ParameterizedTest
    @ValueSource(strings = {"31/02/2026", "on receipt", "30 days net", ""})
    void textThatIsNotADateGivesNothing(String printed) {
        assertThat(PrintedDate.parse(printed)).isEmpty();
    }

    @Test
    void amountsAreFoundHoweverTheyAreWritten() {
        var text = new TextEvidence("Total £1,234.50 or 1.234,50 net 2,000 fee 7.5");
        assertThat(text.hasAmount(new BigDecimal("1234.50"))).isTrue();
        assertThat(text.hasAmount(new BigDecimal("2000.00"))).isTrue();
        assertThat(text.hasAmount(new BigDecimal("7.50"))).isTrue();
        assertThat(text.hasAmount(new BigDecimal("234.50"))).isFalse();
        assertThat(text.hasAmount(new BigDecimal("1243.50"))).isFalse();
    }

    @Test
    void shortValuesMustStandAlone() {
        var text = new TextEvidence("Invoice 87 total 1870.00");
        assertThat(text.hasWords("87")).isTrue();
        assertThat(text.hasWords("70")).isFalse();
    }
}
