package com.invoicecheck.checks;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The text stored inside a digital PDF. It does not come from the AI, so finding a value here is
 * independent proof that the AI did not invent or misread it.
 */
final class TextEvidence {

    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,'’]\\d+)*");

    private final String text;
    private final String squashed;
    private final Set<BigDecimal> amounts = new HashSet<>();

    TextEvidence(String text) {
        this.text = text;
        this.squashed = Keys.squash(text);
        var m = NUMBER.matcher(text);
        while (m.find()) {
            addReadings(m.group());
        }
    }

    boolean hasAmount(BigDecimal amount) {
        return amounts.contains(amount.abs().stripTrailingZeros());
    }

    boolean hasWords(String words) {
        var wanted = Keys.squash(words);
        // Short values such as "7" appear inside other words by chance, so they must stand alone.
        if (wanted.length() < 4) {
            return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(words.strip()) + "(?![\\p{L}\\p{N}])",
                    Pattern.CASE_INSENSITIVE).matcher(text).find();
        }
        return squashed.contains(wanted);
    }

    /** "1.234" is 1234 in some countries and 1.234 in others, so both readings count as present. */
    private void addReadings(String token) {
        var plain = token.replaceAll("['’]", "");
        add(plain.replaceAll("[.,]", ""), plain.matches("\\d{1,3}([.,]\\d{3})*|\\d+"));
        int last = Math.max(plain.lastIndexOf('.'), plain.lastIndexOf(','));
        if (last > 0) {
            add(plain.substring(0, last).replaceAll("[.,]", "") + "." + plain.substring(last + 1), true);
        }
    }

    private void add(String number, boolean valid) {
        if (valid) {
            amounts.add(new BigDecimal(number).stripTrailingZeros());
        }
    }
}
