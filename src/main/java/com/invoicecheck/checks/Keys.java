package com.invoicecheck.checks;

import java.text.Normalizer;
import java.util.Locale;

/** Reduces names and numbers to a comparable form, so a re-sent invoice still matches when it is typed differently. */
public final class Keys {

    private Keys() {
    }

    /** "The Northgate Stationery Co. Ltd" and "NORTHGATE STATIONERY LIMITED" give the same key. */
    public static String vendor(String name) {
        if (name == null) {
            return null;
        }
        var words = plain(name).toLowerCase(Locale.ROOT)
                .replace("&", " and ")
                .replaceAll("['’.]", "")
                .replaceAll("[^a-z0-9]+", " ").strip()
                .replaceAll("^the ", "")
                .replaceAll("( (ltd|limited|plc|llp|inc|llc|co|company|corp|corporation|gmbh|pty|pvt|private))+$", "");
        var key = words.replace(" ", "");
        return key.isEmpty() ? null : key;
    }

    /**
     * "INV-02041", "Inv 2041" and "INV-2O41" give the same key. Letters that look like digits are
     * folded together because scans often confuse them.
     */
    public static String invoiceNumber(String number) {
        if (number == null) {
            return null;
        }
        var key = plain(number).toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]", "")
                .replaceAll("^(INVOICE|INV)(NO)?(?=.)", "")
                .replace('O', '0').replace('I', '1').replace('L', '1')
                .replaceAll("^0+(?=.)", "");
        return key.isEmpty() ? null : key;
    }

    /** Letters and digits only, lower case. */
    static String squash(String text) {
        return plain(text).toLowerCase(Locale.ROOT).replace("&", "and").replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String plain(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKD).replaceAll("\\p{M}", "");
    }
}
