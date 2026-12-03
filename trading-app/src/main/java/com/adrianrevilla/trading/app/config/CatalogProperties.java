package com.adrianrevilla.trading.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The instrument catalogue (prefix {@code trading.catalog}, ADR-0034).
 *
 * @param seedRecommended on start, add the recommended universe ({@code catalog/recommended.csv}) to the catalogue:
 *     only the instruments that are missing; nothing set from the screen is overwritten
 */
@ConfigurationProperties("trading.catalog")
public record CatalogProperties(@DefaultValue("true") boolean seedRecommended) {
}
