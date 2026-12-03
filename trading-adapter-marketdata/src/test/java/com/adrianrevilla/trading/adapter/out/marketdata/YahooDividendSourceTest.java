package com.adrianrevilla.trading.adapter.out.marketdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.Isin;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class YahooDividendSourceTest {
    private static final Isin MSFT = new Isin("US5949181045");
    private static final Isin NVDA = new Isin("US67066G1040");

    private final List<String> requests = new ArrayList<>();
    private HttpServer server;
    private YahooDividendSource source;

    // two dividends: 2020-02-19 at 14:30 UTC (New York is 5 hours behind, gmtoffset -18000) and one with no amount
    private static final String WITH_DIVIDENDS = "{\"chart\":{\"result\":[{\"meta\":{\"gmtoffset\":-18000},"
            + "\"events\":{\"dividends\":{\"1582122600\":{\"amount\":0.51,\"date\":1582122600},"
            + "\"1590067800\":{\"amount\":0.0,\"date\":1590067800},"
            + "\"1597152600\":{\"amount\":0.51,\"date\":1597152600}}}}],\"error\":null}}";
    private static final String NONE = "{\"chart\":{\"result\":[{\"meta\":{\"gmtoffset\":-18000},"
            + "\"timestamp\":[1577952000],\"indicators\":{\"quote\":[{}]}}],\"error\":null}}";

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            requests.add(ex.getRequestMethod() + " " + ex.getRequestURI());
            boolean msft = ex.getRequestURI().getPath().endsWith("/MSFT");
            boolean first = ex.getRequestURI().getRawQuery().contains("period1=1577836800");
            if (!first) {
                ex.sendResponseHeaders(400, -1);
            } else {
                byte[] body = (msft ? WITH_DIVIDENDS : NONE).getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        server.start();
        var yahoo = new YahooBarSource("http://127.0.0.1:" + server.getAddress().getPort(),
                Map.of(MSFT, "MSFT", NVDA, "NVDA"), 2020, LocalDate.parse("2026-11-20"));
        source = new YahooDividendSource(yahoo);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void readsTheExDividendDaysAndAmountsWithGetOnlyAndSkipsZeroAmounts() throws Exception {
        var dividends = source.fetch(MSFT);

        assertThat(requests).isNotEmpty().allSatisfy(r -> assertThat(r).startsWith("GET /v8/finance/chart/MSFT?"));
        assertThat(requests).allSatisfy(r -> assertThat(r).contains("events=div"));
        assertThat(dividends).hasSize(2);
        // 1582122600 = 2020-02-19T14:30:00Z; at New York (-5 h) it is still 2020-02-19
        assertThat(dividends.get(0).exDate()).isEqualTo(LocalDate.parse("2020-02-19"));
        assertThat(dividends.get(0).amountPerShare()).isEqualByComparingTo("0.51");
        assertThat(dividends.get(1).exDate()).isEqualTo(LocalDate.parse("2020-08-11"));
        assertThat(source.name()).isEqualTo("yahoo-dividends");
    }

    @Test
    void aShareThatPaysNothingGivesAnEmptyList() throws Exception {
        assertThat(source.fetch(NVDA)).isEmpty();
    }

    @Test
    void anIsinWithoutATickerIsAnError() {
        assertThatThrownBy(() -> source.fetch(new Isin("DE0007164600"))).hasMessageContaining("No Yahoo ticker");
    }
}
