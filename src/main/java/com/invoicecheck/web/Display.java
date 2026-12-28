package com.invoicecheck.web;

import com.invoicecheck.config.AppProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** Formats values for the pages. Used in templates as @display. */
@Component("display")
public class Display {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK);
    private final DateTimeFormatter moment;

    public Display(AppProperties properties) {
        this.moment = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.UK).withZone(properties.timeZone());
    }

    public String money(BigDecimal value, String currency) {
        return value == null ? "—" : "%,.2f %s".formatted(value, currency == null ? "" : currency).strip();
    }

    public String day(LocalDate date) {
        return date == null ? "—" : DAY.format(date);
    }

    public String moment(Instant instant) {
        return instant == null ? "" : moment.format(instant);
    }

    /** 2.0000 shows as 2, and 6.5000 as 6.5. */
    public String quantity(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    /** At least two decimals, more only when they matter: 18.50, 0.333. */
    public String price(BigDecimal value) {
        if (value == null) {
            return "";
        }
        var plain = value.stripTrailingZeros();
        return (plain.scale() < 2 ? plain.setScale(2) : plain).toPlainString();
    }
}
