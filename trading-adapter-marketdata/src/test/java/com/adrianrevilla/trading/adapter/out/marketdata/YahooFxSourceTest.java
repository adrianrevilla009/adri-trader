package com.adrianrevilla.trading.adapter.out.marketdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class YahooFxSourceTest {
    private final List<String> requests = new ArrayList<>();
    private HttpServer server;
    private YahooFxSource source;

    // 2020-01-02 and 2020-01-03: EURUSD closes 1.1193 and 1.1166
    private static final String CHUNK = "{\"chart\":{\"result\":[{\"timestamp\":[1577952000,1578038400],"
            + "\"indicators\":{\"quote\":[{\"open\":[1.1,1.12],\"high\":[1.12,1.13],\"low\":[1.09,1.11],"
            + "\"close\":[1.1193,1.1166],\"volume\":[0,0]}]}}],\"error\":null}}";

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            requests.add(ex.getRequestMethod() + " " + ex.getRequestURI());
            boolean first = ex.getRequestURI().getRawQuery().contains("period1=1577836800");
            byte[] body = (first ? CHUNK : "").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(first ? 200 : 400, first ? body.length : -1);
            if (first) {
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        server.start();
        source = new YahooFxSource("http://127.0.0.1:" + server.getAddress().getPort(), 2020,
                LocalDate.parse("2026-11-20"));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void asksForTheFromToPairWithGetAndUsesTheCloseAsTheRate() throws Exception {
        var rates = source.fetch("EUR", "USD");

        assertThat(requests).isNotEmpty().allSatisfy(r -> assertThat(r).startsWith("GET /v8/finance/chart/EURUSD=X?"));
        assertThat(rates).hasSize(2);
        assertThat(rates.get(0).date()).isEqualTo(LocalDate.parse("2020-01-02"));
        assertThat(rates.get(0).rate()).isEqualByComparingTo("1.1193");
        assertThat(source.name()).isEqualTo("yahoo-fx");
    }

    @Test
    void rejectsAPairThatIsNotTwoDifferentCodesAndReportsAnEmptyAnswer() {
        assertThatThrownBy(() -> source.fetch("EUR", "EUR")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> source.fetch("eur", "USD")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> source.fetch("EUR", "US")).isInstanceOf(IllegalArgumentException.class);
        var nothing = new YahooFxSource("http://127.0.0.1:" + server.getAddress().getPort(), 2000,
                LocalDate.parse("2005-01-01"));
        assertThatThrownBy(() -> nothing.fetch("EUR", "USD")).isInstanceOf(IOException.class)
                .hasMessageContaining("no data");
    }
}
