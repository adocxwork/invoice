package com.invoicecheck.checks;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Our own reading of a date as printed, used to check the AI's. All-number dates are read day first.
 *
 * @param ambiguous true when it would also be a valid, different date read month first
 */
record PrintedDate(LocalDate date, boolean ambiguous) {

    private static final Pattern YEAR_FIRST = Pattern.compile("\\b(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\b");
    private static final Pattern NUMBERS = Pattern.compile("\\b(\\d{1,2})\\s*[-/. ]\\s*(\\d{1,2})\\s*[-/. ]\\s*(\\d{4}|\\d{2})\\b");
    private static final Pattern DAY_MONTH = Pattern.compile("\\b(\\d{1,2})(?:ST|ND|RD|TH)?[-\\s.,]*(?:OF\\s+)?([A-Z]{3,9})[-\\s.,]*(\\d{4}|\\d{2})\\b");
    private static final Pattern MONTH_DAY = Pattern.compile("\\b([A-Z]{3,9})[-\\s.]*(\\d{1,2})(?:ST|ND|RD|TH)?[-\\s,]+(\\d{4}|\\d{2})\\b");
    private static final List<String> MONTHS =
            List.of("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC");

    static Optional<PrintedDate> parse(String printed) {
        if (printed == null) {
            return Optional.empty();
        }
        var text = printed.toUpperCase(Locale.ROOT);
        try {
            var m = YEAR_FIRST.matcher(text);
            if (m.find()) {
                return certain(year(m.group(1)), number(m.group(2)), number(m.group(3)));
            }
            m = NUMBERS.matcher(text);
            if (m.find()) {
                int first = number(m.group(1));
                int second = number(m.group(2));
                int year = year(m.group(3));
                if (second > 12) {
                    return certain(year, first, second);
                }
                return Optional.of(new PrintedDate(LocalDate.of(year, second, first), first <= 12 && first != second));
            }
            m = DAY_MONTH.matcher(text);
            if (m.find() && month(m.group(2)) > 0) {
                return certain(year(m.group(3)), month(m.group(2)), number(m.group(1)));
            }
            m = MONTH_DAY.matcher(text);
            if (m.find() && month(m.group(1)) > 0) {
                return certain(year(m.group(3)), month(m.group(1)), number(m.group(2)));
            }
        } catch (DateTimeException impossibleDate) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private static Optional<PrintedDate> certain(int year, int month, int day) {
        return Optional.of(new PrintedDate(LocalDate.of(year, month, day), false));
    }

    private static int month(String word) {
        return MONTHS.indexOf(word.substring(0, 3)) + 1;
    }

    private static int number(String digits) {
        return Integer.parseInt(digits);
    }

    private static int year(String digits) {
        return digits.length() == 2 ? 2000 + number(digits) : number(digits);
    }
}
