package com.adrianrevilla.trading.adapter.out.marketdata;

import com.adrianrevilla.trading.data.application.port.out.FxSource;
import com.adrianrevilla.trading.data.domain.FxRate;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The official euro reference rates of the European Central Bank, through its public data API (ADR-0039): one daily
 * series per currency, published around 16:00 Frankfurt on TARGET days, as how many units of the currency one euro buys.
 * Only {@code fetch("EUR", X)} is served (that is the orientation the ECB publishes), and the published number is kept
 * as is. GET only. <b>Not verified against the live API from the development environment</b>: the CSV layout is parsed by
 * column name and covered by a sample.
 */
public class EcbFxSource implements FxSource {
    private static final Pattern CODE = Pattern.compile("[A-Z]{3}");

    private final String baseUrl;
    private final int fromYear;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    public EcbFxSource(String baseUrl, int fromYear) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.fromYear = fromYear;
    }

    @Override
    public String name() {
        return "ecb";
    }

    @Override
    public List<FxRate> fetch(String from, String to) throws IOException {
        if (!from.equals("EUR") || !CODE.matcher(to).matches() || to.equals("EUR")) {
            throw new IllegalArgumentException("the ECB series is EUR to another currency, was " + from + "/" + to);
        }
        var request = HttpRequest.newBuilder(URI.create(baseUrl + "/service/data/EXR/D." + to
                + ".EUR.SP00.A?format=csvdata&startPeriod=" + fromYear + "-01-01")).timeout(Duration.ofSeconds(60))
                .header("Accept", "text/csv").GET().build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IOException("ECB answered " + response.statusCode() + " for " + to);
            }
            return parse(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }

    /** Parses the SDMX CSV by the names of the columns {@code TIME_PERIOD} and {@code OBS_VALUE}. */
    static List<FxRate> parse(String csv) throws IOException {
        String[] lines = csv.split("\\R");
        if (lines.length == 0 || lines[0].isBlank()) {
            return List.of();
        }
        List<String> header = split(lines[0]);
        int date = header.indexOf("TIME_PERIOD");
        int value = header.indexOf("OBS_VALUE");
        if (date < 0 || value < 0) {
            throw new IOException("the ECB answer has no TIME_PERIOD/OBS_VALUE columns");
        }
        List<FxRate> out = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].isBlank()) {
                continue;
            }
            List<String> cells = split(lines[i]);
            if (cells.size() <= Math.max(date, value) || cells.get(value).isBlank()) {
                continue;   // a day without an observation
            }
            out.add(new FxRate(LocalDate.parse(cells.get(date)), new BigDecimal(cells.get(value))));
        }
        return List.copyOf(out);
    }

    private static List<String> split(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (char c : line.toCharArray()) {
            if (c == '"') {
                quoted = !quoted;
            } else if (c == ',' && !quoted) {
                cells.add(cell.toString().trim());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString().trim());
        return cells;
    }
}
