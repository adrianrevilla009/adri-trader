package com.adrianrevilla.trading.app.config;

import com.adrianrevilla.trading.adapter.in.web.AgentsApiServer;
import com.adrianrevilla.trading.adapter.out.persistence.JdbcModeAuditLog;
import com.adrianrevilla.trading.application.port.in.ManageAgents;
import com.adrianrevilla.trading.application.port.in.ManageInstruments;
import com.adrianrevilla.trading.application.port.in.ManageMode;
import com.adrianrevilla.trading.application.port.in.QueryAgents;
import com.adrianrevilla.trading.application.port.in.QueryInstruments;
import com.adrianrevilla.trading.application.port.out.AgentStore;
import com.adrianrevilla.trading.application.port.out.ModeAuditLog;
import com.adrianrevilla.trading.application.service.AgentService;
import com.adrianrevilla.trading.application.service.InstrumentService;
import com.adrianrevilla.trading.application.service.ModeService;
import com.adrianrevilla.trading.core.application.port.out.Alerter;
import com.adrianrevilla.trading.core.domain.CapitalPolicy;
import com.adrianrevilla.trading.strategies.domain.StrategyCatalog;
import java.io.IOException;
import java.time.Clock;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;

/** Wiring only (ADR-0025, ADR-0030): the use cases that manage agents and the JSON API that exposes them. */
@Configuration
public class ApiConfig {
    /** Only active catalogue instruments with an eToro id can be in an agent universe (ADR-0034), read on every command. */
    @Bean
    AgentService agentService(AgentStore store, StrategyCatalog catalog, CapitalPolicy policy,
                         InstrumentService instruments, java.time.Clock clock) {
        return new AgentService(store, catalog, policy, instruments::tradable, clock);
    }

    @Bean
    ModeAuditLog modeAuditLog(DataSource dataSource) {
        return new JdbcModeAuditLog(dataSource);
    }

    /** The switch to PROD is off unless trading.prod.enabled is on (ADR-0031). */
    @Bean
    ModeService modeService(Alerter alerter, ModeAuditLog audit, ProdProperties prod, Clock clock) {
        return new ModeService(alerter, audit, prod.policy(), clock);
    }

    /** Only created when TRADING_API_TOKEN is set (16+ characters). It starts listening only after the database is migrated:
     * otherwise a request in the first moments reaches tables that do not exist yet (found by the e2e run on a fast machine). */
    @DependsOn("flywayInitializer")
    @Bean(initMethod = "start", destroyMethod = "stop")
    @ConditionalOnExpression("!'${trading.api.token:}'.isEmpty()")
    AgentsApiServer agentsApiServer(AgentService agents, ModeService mode, InstrumentService instruments,
            ApiProperties api, javax.sql.DataSource dataSource, CurrencyProperties currency, Clock clock)
            throws IOException {
        ManageAgents commands = agents;
        QueryAgents queries = agents;
        ManageMode modes = mode;
        ManageInstruments catalogCommands = instruments;
        QueryInstruments catalogQueries = instruments;
        return new AgentsApiServer(commands, queries, modes, catalogCommands, catalogQueries, api.token(), api.port(),
                api.allowedOrigin(), api.bindAddress())
                // the books are in the base currency; the tax report converts them with the official ECB rates (ADR-0039)
                .withTaxReport(new com.adrianrevilla.trading.application.service.TaxReportService(
                        new com.adrianrevilla.trading.adapter.out.persistence.JdbcTaxTradeSource(dataSource,
                                currency.base()), clock));
    }
}
