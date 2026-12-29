package com.invoicecheck.config;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.List;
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

    /** The models are tried in order: the second takes over when the first is busy. */
    public record Gemini(String apiKey, List<String> models, String baseUrl) {
    }
}
