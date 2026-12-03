package com.adrianrevilla.trading.adapter.out.marketdata;

import com.adrianrevilla.trading.core.domain.Bar;
import com.adrianrevilla.trading.core.domain.Isin;
import com.adrianrevilla.trading.data.application.port.out.BarSource;
import com.adrianrevilla.trading.data.domain.Dividend;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Daily bars from Yahoo Finance (unofficial endpoint, free, ADR-0005). {@code range=max} degrades to monthly data,
 * so history is requested in 4-year chunks. Read-only: only GET requests. Rows with a missing close are dropped.
 * An ISIN needs a ticker mapping because Yahoo does not search by ISIN here.
 */
public class YahooBarSource implements BarSource {
    private static final int CHUNK_YEARS = 4;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final String baseUrl;
    private final java.util.function.Function<Isin, java.util.Optional<String>> tickers;
    private final int fromYear;
    private final LocalDate today;

    public YahooBarSource(String baseUrl, Map<Isin, String> tickers, int fromYear, LocalDate today) {
        this(baseUrl, fixed(tickers), fromYear, today);
    }

    /** @param tickers read on every fetch: the Yahoo symbol of an ISIN (the catalogue can change, ADR-0034) */
    public YahooBarSource(String baseUrl, java.util.function.Function<Isin, java.util.Optional<String>> tickers,
            int fromYear, LocalDate today) {
        this.baseUrl = baseUrl;
        this.tickers = java.util.Objects.requireNonNull(tickers, "tickers");
        this.fromYear = fromYear;
        this.today = today;
    }

    private static java.util.function.Function<Isin, java.util.Optional<String>> fixed(Map<Isin, String> tickers) {
        Map<Isin, String> copy = Map.copyOf(tickers);
        return isin -> java.util.Optional.ofNullable(copy.get(isin));
    }

    @Override
    public String name() {
        return "yahoo";
    }

    @Override
    public List<Bar> fetch(Isin isin) throws IOException {
        String ticker = tickers.apply(isin).filter(t -> !t.isBlank()).orElse(null);
        if (ticker == null) {
            throw new IOException("No Yahoo ticker configured for " + isin.value());
        }
        return fetchTicker(ticker);
    }

    /** The daily bars of a Yahoo symbol, in four-year chunks, GET only. Also used for currency pairs (EURUSD=X). */
    public List<Bar> fetchTicker(String ticker) throws IOException {
        TreeMap<LocalDate, Bar> byDate = new TreeMap<>();
        for (int year = fromYear; year <= today.getYear(); year += CHUNK_YEARS) {
            long p1 = LocalDate.of(year, 1, 1).atStartOfDay().toEpochSecond(ZoneOffset.UTC);
            long p2 = LocalDate.of(year + CHUNK_YEARS, 1, 1).atStartOfDay().toEpochSecond(ZoneOffset.UTC);
            parse(get(baseUrl + "/v8/finance/chart/" + ticker + "?period1=" + p1 + "&period2=" + p2
                    + "&interval=1d&events=div,split"), byDate);
        }
        if (byDate.isEmpty()) {
            throw new IOException("Yahoo returned no data for " + ticker);
        }
        return List.copyOf(byDate.values());
    }

    /**
     * The cash dividends Yahoo lists for the ISIN (the {@code events.dividends} of the same chart answer), in date order. A
     * share that pays none gives an empty list. The ex-dividend day is the date at the exchange, like the session date of
     * the bars. Yahoo states the amount in the currency it quotes the share in.
     */
    public List<Dividend> fetchDividends(Isin isin) throws IOException {
        String ticker = tickers.apply(isin).filter(t -> !t.isBlank()).orElse(null);
        if (ticker == null) {
            throw new IOException("No Yahoo ticker configured for " + isin.value());
        }
        TreeMap<LocalDate, Dividend> byDate = new TreeMap<>();
        for (int year = fromYear; year <= today.getYear(); year += CHUNK_YEARS) {
            long p1 = LocalDate.of(year, 1, 1).atStartOfDay().toEpochSecond(ZoneOffset.UTC);
            long p2 = LocalDate.of(year + CHUNK_YEARS, 1, 1).atStartOfDay().toEpochSecond(ZoneOffset.UTC);
            String body = get(baseUrl + "/v8/finance/chart/" + ticker + "?period1=" + p1 + "&period2=" + p2
                    + "&interval=1d&events=div");
            if (body.isBlank()) {
                continue;
            }
            JsonNode result = json.readTree(body).path("chart").path("result");
            if (!result.isArray() || result.isEmpty()) {
                continue;
            }
            JsonNode r = result.get(0);
            long gmtOffset = r.path("meta").path("gmtoffset").asLong(0);
            for (JsonNode d : r.path("events").path("dividends")) {
                BigDecimal amount = d.path("amount").isNumber() ? d.path("amount").decimalValue() : BigDecimal.ZERO;
                if (amount.signum() <= 0 || !d.path("date").canConvertToLong()) {
                    continue;
                }
                LocalDate day = Instant.ofEpochSecond(d.path("date").asLong() + gmtOffset).atZone(ZoneOffset.UTC)
                        .toLocalDate();
                byDate.put(day, new Dividend(day, amount.setScale(6, java.math.RoundingMode.HALF_UP)));
            }
        }
        return List.copyOf(byDate.values());
    }

    private String get(String url) throws IOException {
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("User-Agent", "Mozilla/5.0").GET().build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 400 || response.statusCode() == 404) {
                return ""; // a chunk that starts before the listing existed; the final empty check catches real failures
            }
            if (response.statusCode() / 100 != 2) {
                throw new IOException("Yahoo answered " + response.statusCode());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }

    private void parse(String body, TreeMap<LocalDate, Bar> out) throws IOException {
        if (body.isBlank()) {
            return;
        }
        JsonNode result = json.readTree(body).path("chart").path("result");
        if (!result.isArray() || result.isEmpty()) {
            return; // a chunk before the listing exists comes back empty
        }
        JsonNode r = result.get(0);
        JsonNode quote = r.path("indicators").path("quote").path(0);
        JsonNode ts = r.path("timestamp");
        long gmtOffset = r.path("meta").path("gmtoffset").asLong(0);
        for (int i = 0; i < ts.size(); i++) {
            if (quote.path("close").path(i).isNull() || quote.path("open").path(i).isNull()
                    || quote.path("high").path(i).isNull() || quote.path("low").path(i).isNull()) {
                continue;
            }
            // the session date is the date at the exchange: shift the UTC timestamp by the exchange offset Yahoo reports
            LocalDate date = Instant.ofEpochSecond(ts.get(i).asLong() + gmtOffset).atZone(ZoneOffset.UTC).toLocalDate();
            out.put(date, new Bar(date, dec(quote, "open", i), dec(quote, "high", i), dec(quote, "low", i),
                    dec(quote, "close", i), quote.path("volume").path(i).asLong(0)));
        }
    }

    private static BigDecimal dec(JsonNode quote, String field, int i) {
        return BigDecimal.valueOf(quote.path(field).path(i).asDouble()).setScale(4, java.math.RoundingMode.HALF_UP);
    }
}
