package com.adrianrevilla.trading.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Official ECB reference rates for the tax ledger (prefix {@code trading.ecb}, ADR-0039).
 *
 * @param baseUrl the ECB data API
 */
@ConfigurationProperties("trading.ecb")
public record EcbProperties(@DefaultValue("https://data-api.ecb.europa.eu") String baseUrl) {
    public EcbProperties {
        if (baseUrl == null || !baseUrl.startsWith("http")) {
            throw new IllegalArgumentException("trading.ecb.base-url must be an http(s) URL: " + baseUrl);
        }
    }
}
