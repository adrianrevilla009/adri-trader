package com.adrianrevilla.trading.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.adrianrevilla.trading.adapter.in.web.AgentsApiServer;
import com.adrianrevilla.trading.application.port.out.AgentStore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The catalogue is seeded on start and drives the universe an agent may use (ADR-0034), end to end with a real database. */
@Testcontainers
@SpringBootTest(properties = {
        "trading.api.token=0123456789abcdef-secret", "trading.api.port=0",
        "trading.etoro.instruments=IE00B4L5Y983=15348",
        "trading.killswitch.port=0", "trading.monitoring.port=0"})
class CatalogContextTest {
    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");
    private static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
    }

    @Autowired
    AgentsApiServer server;
    @Autowired
    AgentStore agents;

    private HttpResponse<String> call(String method, String path, String body) throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path))
                .header("Authorization", "Bearer 0123456789abcdef-secret").header("X-Actor", "tester")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void theRecommendedUniverseIsSeededAndOnlyWhatHasAnEtoroIdIsTradable() throws Exception {
        JsonNode all = JSON.readTree(call("GET", "/api/catalog", null).body());
        assertThat(all.size()).isGreaterThan(20);
        // the instruments with an eToro id verified in the demo are tradable; the ones eToro does not list are not
        // (the other tests of this class may add more ids, and the database is shared)
        var tradable = new java.util.ArrayList<String>();
        JSON.readTree(call("GET", "/api/instruments", null).body()).forEach(n -> tradable.add(n.asText()));
        assertThat(tradable).contains("IE00B4L5Y983", "IE00B5BMR087", "IE00BKM4GZ66")
                .contains("US67066G1040", "NL0010273215").doesNotContain("IE00B53SZB19", "IE00B43HR379");
        JsonNode nvda = JSON.readTree(call("GET", "/api/catalog/US67066G1040", null).body());
        assertThat(nvda.get("tradable").asBoolean()).isTrue();
        assertThat(nvda.get("type").asText()).isEqualTo("STOCK");
        assertThat(nvda.get("currency").asText()).isEqualTo("USD");
    }

    @Test
    void anInstrumentBecomesTradableWhenItsEtoroIdIsSetAndAgentsCanUseItThenNotWhileInUse() throws Exception {
        String body = """
                {"id":"nvda-bot","strategyId":"trend","universe":["IE00B4K48X80"],"capital":40}""";
        assertThat(call("POST", "/api/agents", body).statusCode()).isEqualTo(400); // EUNK does not exist on eToro: no id

        assertThat(call("PUT", "/api/catalog/IE00B4K48X80", "{\"brokerId\":4238}").statusCode()).isEqualTo(200);
        assertThat(call("POST", "/api/agents", body).statusCode()).isEqualTo(201);
        assertThat(agents.find("nvda-bot")).isPresent();

        // an agent uses it now: it cannot be deactivated or lose its id
        assertThat(call("PUT", "/api/catalog/IE00B4K48X80", "{\"active\":false}").statusCode()).isEqualTo(409);
        assertThat(call("PUT", "/api/catalog/IE00B4K48X80", "{\"clearBrokerId\":true}").statusCode()).isEqualTo(409);

        var audit = JSON.readTree(call("GET", "/api/catalog/IE00B4K48X80/audit", null).body());
        assertThat(audit.get(audit.size() - 1).get("field").asText()).isEqualTo("brokerId");
        assertThat(audit.get(audit.size() - 1).get("actor").asText()).isEqualTo("api:tester");
    }

    @Test
    void anInstrumentCanBeAddedAndTheSameIsinTwiceIsRefused() throws Exception {
        String add = """
                {"isin":"GB0002634946","exchange":"LSE","currency":"GBP","type":"STOCK","name":"BAE Systems",
                 "sector":"Defence","dataTicker":"BA.L"}""";
        assertThat(call("POST", "/api/catalog", add).statusCode()).isEqualTo(201);
        assertThat(call("POST", "/api/catalog", add).statusCode()).isEqualTo(409);
        JsonNode one = JSON.readTree(call("GET", "/api/catalog/GB0002634946", null).body());
        assertThat(one.get("active").asBoolean()).isTrue();
        assertThat(one.get("tradable").asBoolean()).isFalse();
    }
}
