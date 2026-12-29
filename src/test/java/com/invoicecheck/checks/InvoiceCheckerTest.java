package com.invoicecheck.checks;

import static org.assertj.core.api.Assertions.assertThat;

import com.invoicecheck.config.AppProperties;
import com.invoicecheck.invoice.DocumentType;
import com.invoicecheck.invoice.Invoice;
import com.invoicecheck.invoice.InvoiceData;
import com.invoicecheck.invoice.LineItem;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class InvoiceCheckerTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/London");
    private static final String PDF_TEXT = """
            Acme Ltd  Invoice A-100  Date 03/12/2026
            Paper 2 50.00 100.00
            Subtotal 100.00 VAT 20.00 Total 120.00""";

    private final InvoiceChecker checker = new InvoiceChecker(
            new AppProperties("Council", "GBP", ZONE, new BigDecimal("5000"), 365, 20, 60, null),
            Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZONE));

    private DocumentType type = DocumentType.INVOICE;
    private String vendor = "Acme Ltd";
    private String number = "A-100";
    private LocalDate date = LocalDate.of(2026, 12, 3);
    private String printedDate = "03/12/2026";
    private String currency = "GBP";
    private String subtotal = "100.00";
    private String discount;
    private String tax = "20.00";
    private String total = "120.00";
    private List<LineItem> lines = List.of(line("2", "50.00", "100.00"));
    private String pdfText = PDF_TEXT;
    private int invoiceCount = 1;
    private Set<String> unclear = Set.of();

    @Test
    void aCorrectDigitalInvoiceIsSafe() {
        assertThat(verdict()).isEqualTo(Verdict.SAFE);
    }

    @Test
    void aWrongTotalNeedsALook() {
        total = "210.00";
        pdfText = PDF_TEXT.replace("120.00", "210.00");
        assertProblem(Verdict.REVIEW, "The parts add up to 120.00, but the total says 210.00");
    }

    @Test
    void linesThatDoNotAddUpNeedALook() {
        lines = List.of(line("2", "50.00", "100.00"), line("1", "5.00", "5.00"));
        assertProblem(Verdict.REVIEW, "Line items add up to 105.00");
    }

    @Test
    void aLineThatDoesNotMultiplyNeedsALook() {
        lines = List.of(line("3", "50.00", "100.00"));
        assertProblem(Verdict.REVIEW, "Line 1: 3 × 50 is 150.00, but the line says 100.00");
    }

    @Test
    void aDiscountIsAcceptedWhetherOrNotTheSubtotalIncludesIt() {
        discount = "10.00";
        total = "110.00";
        pdfText = PDF_TEXT.replace("120.00", "110.00");
        assertThat(verdict()).isEqualTo(Verdict.SAFE);

        subtotal = "90.00";
        assertThat(verdict()).isEqualTo(Verdict.SAFE);
    }

    @Test
    void aValueTheAiInventedIsCaughtByThePdfText() {
        vendor = "Acme Holdings";
        assertProblem(Verdict.REVIEW, "Supplier does not appear in the PDF's own text");
    }

    @Test
    void aScanIsNeverSafe() {
        pdfText = null;
        assertProblem(Verdict.REVIEW, "This is a scan or photo");
    }

    @Test
    void aMissingInvoiceNumberBlocksApproval() {
        number = null;
        assertProblem(Verdict.BLOCKED, "Invoice number is missing");
    }

    @Test
    void aStatementCannotBePaid() {
        type = DocumentType.STATEMENT;
        assertProblem(Verdict.BLOCKED, "statement of account");
    }

    @Test
    void aStatementListingSeveralInvoicesIsNotAskedToBeSplit() {
        type = DocumentType.STATEMENT;
        invoiceCount = 3;
        assertThat(assess().problems()).hasSize(1);
    }

    @Test
    void severalInvoicesInOneFileNeedALook() {
        invoiceCount = 2;
        assertProblem(Verdict.REVIEW, "The file seems to hold 2 invoices");
    }

    @Test
    void aMonthFirstReadingOfADayFirstDateIsCaught() {
        date = LocalDate.of(2026, 3, 12);
        assertProblem(Verdict.REVIEW, "which we read as 3 December 2026, but the AI returned 12 March 2026");
    }

    @Test
    void futureAndVeryOldDatesNeedALook() {
        printedDate = null;
        date = LocalDate.of(2026, 12, 29);
        assertProblem(Verdict.REVIEW, "in the future");
        date = LocalDate.of(2025, 12, 1);
        assertProblem(Verdict.REVIEW, "more than 365 days old");
    }

    @Test
    void foreignCurrencyLargeTotalsAndUnclearFieldsNeedALook() {
        currency = "USD";
        assertProblem(Verdict.REVIEW, "In USD, not GBP");
        currency = "GBP";
        unclear = Set.of("total");
        assertProblem(Verdict.REVIEW, "Total was hard to read");
        total = "5000.01";
        assertProblem(Verdict.REVIEW, "Above the 5000 limit");
    }

    private void assertProblem(Verdict verdict, String message) {
        var assessment = assess();
        assertThat(assessment.verdict()).isEqualTo(verdict);
        assertThat(assessment.problems()).extracting(Finding::message).anySatisfy(m -> assertThat(m).contains(message));
    }

    private Verdict verdict() {
        return assess().verdict();
    }

    private Assessment assess() {
        var invoice = new Invoice("a.pdf", "application/pdf", "hash", pdfText, Instant.EPOCH);
        invoice.recordReading(new InvoiceData(type, vendor, number, date, printedDate, null, null, currency,
                money(subtotal), money(discount), null, money(tax), money(total)), lines, invoiceCount, unclear, "test", "{}");
        return new Assessment(checker.check(invoice));
    }

    private static LineItem line(String quantity, String price, String amount) {
        return new LineItem("Paper", money(quantity), money(price), money(amount));
    }

    private static BigDecimal money(String value) {
        return value == null ? null : new BigDecimal(value);
    }
}
