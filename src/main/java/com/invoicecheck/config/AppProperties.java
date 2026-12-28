package com.invoicecheck.config;

import java.math.BigDecimal;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Council-specific rules. Each value is an assumption the council should confirm. */
@ConfigurationProperties("app")
public record AppProperties(
        String councilName,
        String homeCurrency,
        ZoneId timeZone,
        BigDecimal reviewAbove,
        int maxInvoiceAgeDays,
        int maxPages,
        int maxUploadsPerDay,
        Gemini gemini) {

    public record Gemini(String apiKey, String model, String baseUrl) {
    }
}
