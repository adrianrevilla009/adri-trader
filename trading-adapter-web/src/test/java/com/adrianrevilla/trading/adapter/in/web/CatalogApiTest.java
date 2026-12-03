package com.adrianrevilla.trading.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.adrianrevilla.trading.application.port.in.ManageAgents;
import com.adrianrevilla.trading.application.port.in.ManageInstruments;
import com.adrianrevilla.trading.application.port.in.ManageMode;
import com.adrianrevilla.trading.application.port.in.QueryAgents;
import com.adrianrevilla.trading.application.port.in.QueryInstruments;
import com.adrianrevilla.trading.application.read.InstrumentAuditView;
import com.adrianrevilla.trading.application.read.InstrumentView;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The catalogue routes of the API (ADR-0034): how HTTP maps to the use cases and their errors to status codes. */
class CatalogApiTest {
    private static final String TOKEN = "0123456789abcdef-secret";
    private static final String NVDA = "US67066G1040";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Map<String, InstrumentView> catalogue = new TreeMap<>();
    private final List<String> actors = new ArrayList<>();
    private final HttpClient http = HttpClient.newHttpClient();
    private AgentsApiServer server;

    private final class Fake implements ManageInstruments, QueryInstruments {
        @Override
        public InstrumentView add(AddInstrument c, String actor) {
            actors.add(actor);
            if (catalogue.containsKey(c.isin())) {
                throw new InstrumentAlreadyExistsException(c.isin());
            }
            if (c.name() == null) {
                throw new IllegalArgumentException("name is required");
            }
            var v = new InstrumentView(c.isin(), c.exchange(), c.currency(), c.type(), c.name(), c.sector(),
                    c.dataTicker(), c.brokerId(), true, c.brokerId() != null);
            catalogue.put(c.isin(), v);
            return v;
        }

        @Override
        public InstrumentView update(String isin, UpdateInstrument c, String actor) {
            actors.add(actor);
            var o = require(isin);
            if (Boolean.FALSE.equals(c.active()) && isin.equals(NVDA)) {
                throw new InstrumentInUseException("instrument " + isin + " is in the universe of agent(s) t1");
            }
            var v = new InstrumentView(isin, o.exchange(), o.currency(), o.type(), c.name() == null ? o.name()
                    : c.name(), o.sector(), o.dataTicker(), o.brokerId(), o.active(), o.tradable());
            catalogue.put(isin, v);
            return v;
        }

        @Override
        public List<InstrumentView> catalogue() {
            return List.copyOf(catalogue.values());
        }

        @Override
        public Optional<InstrumentView> findInstrument(String isin) {
            return Optional.ofNullable(catalogue.get(isin));
        }

        @Override
        public List<InstrumentAuditView> instrumentAudit(String isin) {
            require(isin);
            return List.of(new InstrumentAuditView(isin, "api", "created", null, "x"));
        }

        private InstrumentView require(String isin) {
            var v = catalogue.get(isin);
            if (v == null) {
                throw new InstrumentNotFoundException(isin);
            }
            return v;
        }
    }

    /** The agent and mode ports are not used by these routes: any call to them fails the test. */
    @SuppressWarnings("unchecked")
    private static <T> T unused(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (p, m, a) -> {
            throw new AssertionError("unexpected call " + m.getName());
        });
    }

    private void start(boolean withCatalogue) throws Exception {
        var fake = new Fake();
        server = new AgentsApiServer(unused(ManageAgents.class), unused(QueryAgents.class), unused(ManageMode.class),
                withCatalogue ? fake : null, withCatalogue ? fake : null, TOKEN, 0, "", "127.0.0.1");
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private record Reply(int status, JsonNode json) {
    }

    private Reply call(String method, String path, String body) throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body))
                .header("Authorization", "Bearer " + TOKEN).header("X-Actor", "alice");
        var r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(r.statusCode(), JSON.readTree(r.body()));
    }

    private static final String NEW = """
            {"isin":"US67066G1040","exchange":"US","currency":"USD","type":"STOCK","name":"NVIDIA",
             "sector":"Semiconductors","dataTicker":"NVDA","brokerId":1137,"active":true}""";

    @Test
    void addsListsReadsChangesAndAuditsAnInstrument() throws Exception {
        start(true);
        var added = call("POST", "/api/catalog", NEW);
        assertThat(added.status()).isEqualTo(201);
        assertThat(added.json().get("tradable").asBoolean()).isTrue();
        assertThat(actors).containsExactly("api:alice");

        assertThat(call("GET", "/api/catalog", null).json()).hasSize(1);
        assertThat(call("GET", "/api/catalog/" + NVDA, null).json().get("name").asText()).isEqualTo("NVIDIA");
        var changed = call("PUT", "/api/catalog/" + NVDA, "{\"name\":\"NVIDIA Corp\"}");
        assertThat(changed.status()).isEqualTo(200);
        assertThat(changed.json().get("name").asText()).isEqualTo("NVIDIA Corp");
        var audit = call("GET", "/api/catalog/" + NVDA + "/audit", null);
        assertThat(audit.json().get(0).get("isin").asText()).isEqualTo(NVDA);
    }

    @Test
    void mapsErrorsToStatusCodes() throws Exception {
        start(true);
        call("POST", "/api/catalog", NEW);
        assertThat(call("POST", "/api/catalog", NEW).status()).isEqualTo(409);
        assertThat(call("PUT", "/api/catalog/" + NVDA, "{\"active\":false}").status()).isEqualTo(409);
        assertThat(call("GET", "/api/catalog/US0378331005", null).status()).isEqualTo(404);
        assertThat(call("PUT", "/api/catalog/US0378331005", "{\"name\":\"x\"}").status()).isEqualTo(404);
        assertThat(call("GET", "/api/catalog/US0378331005/audit", null).status()).isEqualTo(404);
        assertThat(call("POST", "/api/catalog", "{\"isin\":\"US0378331005\"}").status()).isEqualTo(400);
        assertThat(call("POST", "/api/catalog", "{\"unknown\":1}").status()).isEqualTo(400);
        assertThat(call("DELETE", "/api/catalog/" + NVDA, null).status()).isEqualTo(405);
        assertThat(call("DELETE", "/api/catalog", null).status()).isEqualTo(405);
        assertThat(call("POST", "/api/catalog/" + NVDA + "/audit", null).status()).isEqualTo(405);
        assertThat(call("GET", "/api/catalog/" + NVDA + "/other", null).status()).isEqualTo(404);
    }

    @Test
    void withoutACatalogueTheRoutesDoNotExist() throws Exception {
        start(false);
        assertThat(call("GET", "/api/catalog", null).status()).isEqualTo(404);
    }
}
