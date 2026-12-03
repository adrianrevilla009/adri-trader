# etf-trading-bot (trading-friend)

> English summary of the [Spanish README](README.md), which is the **source of truth** and holds the detailed list of
> pending work ("Pendiente en el código") and the verification status of every point. The documents under `docs/` (ADRs,
> runbook, PRD/TRD) are in Spanish; the code and identifiers are in English.

A trading bot for long-only stocks and UCITS ETFs on eToro. Java 21, Spring Boot 3.5, PostgreSQL 16. One decision per day,
long positions only. Starting capital is the smallest the rules accept (100 in the demo account). The base currency is
configurable (`trading.currency.base`, USD by default because the eToro demo account is in USD).

**Honest status:** most of the code for phases 0 to 5 is written and tested with simulations, but **no phase exit criterion is
met**. With the eToro demo key, buying, closing, order status, cancelling and the portfolio have been verified; the real eToro
API and months of running are not. **Nothing is running**: the daily cycle and the ingestion are off until implementation and
testing are finished. First backtest with real data: none of the 4 strategies beat the benchmark
([preliminary result](docs/resultados-fase2-preliminar.md)). Nothing here is financial or tax advice.

Anything not verified is declared "not verified" (*no comprobado*): money is involved.

## Documentation

| Document | Purpose |
| --- | --- |
| [docs/brief.md](docs/brief.md) | Origin: the brief |
| [docs/PRD.md](docs/PRD.md) | What and why, phases and exit criteria |
| [docs/TRD.md](docs/TRD.md) | How: technical architecture |
| [docs/adr/](docs/adr/README.md) | Architecture decision records (one per decision; accepted ones are superseded, never rewritten) |
| [docs/observability.md](docs/observability.md) | Compose deployment, metrics, dashboard, alerts, traces |
| [docs/runbook.md](docs/runbook.md) | Operation: kill switch, incidents, backups, demo cycle, agents and scaling |
| [docs/testing.md](docs/testing.md) | Test strategy and what is not covered |
| [docs/ci-cd.md](docs/ci-cd.md) | CI/CD pipeline and security |
| [docs/moneda-y-conversion.md](docs/moneda-y-conversion.md) | How currency conversion affects eToro accounts |
| [docs/fase0-verificacion-etoro.md](docs/fase0-verificacion-etoro.md) | The 13 eToro API points: verified in demo or not |

## Getting started

```bash
make init                 # creates .env with random passwords (once; never overwrites)
make up                   # everything: PostgreSQL, bot, nightly backups, Prometheus, Alertmanager, Grafana, Tempo, OpenTelemetry
make up-core              # database, bot and backups only
make down                 # stop; data stays in the volumes
make reset                # DELETES the data
make smoke                # throwaway full stack check (~3 min)
make test                 # mvn verify (integration tests need Docker/Testcontainers)
make e2e                  # real bot + real PostgreSQL + Chromium UI, with MFA and restart (Docker)
make mutation             # PIT mutation tests with a minimum score
make ui-install && make ui  # agents screen (needs TRADING_API_TOKEN in the bot)
```

Secrets only through environment variables / `.env` (git-ignored). Profiles: `dev` (default), `paper`, `live`
(`SPRING_PROFILES_ACTIVE`). See `.env.example` for the variables (eToro keys, Telegram, API token, currency, capital...).

Market data is **not stored in git**: it lives in PostgreSQL. The universe is an **instrument catalogue in the database**
([ADR-0034](docs/adr/0034-universo-multiactivo-configurable.md)): stocks and ETFs of any market, managed through the API
(`/api/catalog`) and the screen. ISINs and tickers of the seed are **not verified** against eToro.

## Architecture

Maven multi-module with a **hexagonal** layout ([ADR-0025](docs/adr/0025-arquitectura-hexagonal.md)): `adapter → application →
domain`, never the other way round, enforced by ArchUnit tests that fail `mvn verify`.

| Module | Contents |
| --- | --- |
| `trading-core` | Shared kernel: `Isin`, `Bar`, `Strategy`, `Broker`, `KillSwitch`, order planning |
| `trading-data` | Exchange calendars, data quality, cleaning, dividends, FX rates |
| `trading-strategies` | Buy and hold, trend, momentum rotation, volatility target, swing RSI, breakout, random control |
| `trading-backtest` | Backtest engine (decide at close t, execute at open t+1), costs, walk-forward, holdout, sensitivity |
| `trading-risk` | `RiskManager` with the last word: whitelist, weights, exposure, daily loss, drawdown, liquidity, fat finger |
| `trading-execution` | Order state machine, persistence before sending, reconciliation, real-trading gate |
| `trading-arena` | Virtual-capital agents, controls, finalist criteria |
| `trading-tax` | FIFO tax ledger with the two-month rule, ECB-rate conversion. **Not tax advice** |
| `trading-broker-sim` | Simulated broker (market model, domain) |
| `trading-application` | Use cases and their services (CQRS level 1) |
| `trading-adapter-*` | One technology each: persistence (JDBC, Flyway), market data, notification, web, metrics |
| `trading-broker-etoro` | eToro adapter. Buy, close, status, cancel and portfolio verified **in demo**; real API not verified |
| `frontend/` | React screen to manage agents (create, change, stop, resume, scale, switch to PROD with MFA) |
| `trading-app` | Start-up only: Spring wiring, `@Scheduled` triggers, CLI. No business logic |

## What runs inside the application

Daily schedule (Europe/Berlin, Monday to Friday, all configurable): ingestion 22:15, agents cycle 22:30, arena 22:45.
Whether Yahoo already publishes the day's bar at 22:15 is **not verified**.

- **Ingestion:** exchange rates (Yahoo, valuation) and official ECB rates (tax only), bars, dividends.
- **Agents are data**, created and stopped through the API ([ADR-0030](docs/adr/0030-agentes-dinamicos-api-ui.md)); the mode is DEMO.
  PROD only with the feature on, MFA and several confirmations ([ADR-0031](docs/adr/0031-cambio-a-prod-con-mfa.md)); there is no real broker.
- **Capital scaling** is per agent, within configurable limits and confirmed by a person ([ADR-0033](docs/adr/0033-escalado-configurable.md)).
- **Kill switch**, **watchdog**, Telegram alerts and commands, status page and Prometheus metrics.

## Decisions on money handling (each has its ADR)

| Topic | Decision | Not verified |
| --- | --- | --- |
| Dividends ([ADR-0037](docs/adr/0037-dividendos.md)) | Identified from Yahoo; accrued per agent as a gross **estimate**; the cash ledger is not moved | How eToro credits them, withholding, payment date |
| Execution costs ([ADR-0038](docs/adr/0038-costes-de-ejecucion.md)) | One configurable model (`trading.costs.*`: spread, slippage, conversion fee) for arena and backtest | Default 10 bp spread comes from one observation of one ETF; conversion fee of your account (default 0) |
| Tax rates ([ADR-0039](docs/adr/0039-tipos-oficiales-bce-libro-fiscal.md)) | Official ECB rates in a separate, never-overwritten series; the tax report refuses to estimate a missing rate | The first real download of the ECB API; date criterion (an adviser must review) |
| Several exchanges ([ADR-0036](docs/adr/0036-dias-con-varias-bolsas.md)) | An agent does not trade on a day when any instrument of its universe has no bar | Exchange calendars are not checked against the official ones |

## Phases

| Phase | Exit criterion (summary) | Status |
| --- | --- | --- |
| 0 Foundations | Demo: order, catalogue and portfolio stored | Partial: verified in demo; real API and the final universe missing |
| 1 Data | 10+ clean years, 2 weeks of automatic ingestion | Partial |
| 2 Backtest | 1+ strategy beats the benchmark in 70 % of windows | Preliminary negative result |
| 3 Risk and execution | 4 weeks in demo without intervention | Code ready and tested with the demo; switched off |
| 4 Arena | 1+ finalist meeting the 5 criteria | Not started; needs months |
| 5 Real money | 3 months without incidents | Not applicable yet |
| 6 Advanced layers | Net improvement shown | Open |

## What you must do yourself

Real verifications need your own keys and are done at home with your `.env` (never share keys in chat or commit them): eToro
demo test (closing-order status, `referenceId`, limit orders, eToro ids of the instruments), Telegram alerts, a real minimal
order, the real cost of operations and your account's conversion fee, the first ECB download, and a backtest with real data. A
future idea, not written: a fake eToro server with the same endpoints to test the app independently. See "Pendiente en el
código" in the [Spanish README](README.md#pendiente-en-el-código).
