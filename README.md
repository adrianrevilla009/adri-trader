# etf-trading-bot

> English summary: [README.en.md](README.en.md).

Bot de trading de ETFs UCITS de acumulación en EUR (Xetra) para eToro. Java 21, Spring Boot 3.5, PostgreSQL 16. Decisión diaria, solo largos, 100 € de capital inicial.

**Estado honesto:** el código de las fases 0 a 5 está casi todo escrito y probado con simulaciones, pero **ningún criterio de salida de fase está cumplido**. Con la clave demo de eToro ya se han verificado la compra, el cierre, la consulta de estado, la cancelación y la cartera; falta verificar la API real y meses de funcionamiento. **Nada está en marcha**: el ciclo diario y la ingesta están apagados hasta terminar la implementación y las pruebas ([pendiente](#pendiente-en-el-código)). Primer backtest con datos reales: ninguna de las 4 estrategias bate al benchmark ([resultado preliminar](docs/resultados-fase2-preliminar.md)). Nada de esto es asesoramiento financiero ni fiscal.

## Documentación

| Documento | Para qué |
| --- | --- |
| [docs/brief.md](docs/brief.md) | Origen: el encargo |
| [docs/PRD.md](docs/PRD.md) | Qué y por qué, fases y criterios de salida |
| [docs/TRD.md](docs/TRD.md) | Cómo: arquitectura técnica |
| [docs/adr/](docs/adr/README.md) | 34 decisiones de arquitectura |
| [docs/observability.md](docs/observability.md) | Despliegue con Compose, métricas, dashboard, alertas y trazas |
| [docs/runbook.md](docs/runbook.md) | Operación: kill switch, incidencias, copias de seguridad, ciclo demo, agentes y escalado |
| [docs/testing.md](docs/testing.md) | Estrategia de pruebas y lo que no está cubierto |
| [docs/ci-cd.md](docs/ci-cd.md) | Pipeline de CI/CD y seguridad |
| [docs/moneda-y-conversion.md](docs/moneda-y-conversion.md) | Cómo afecta el cambio USD/EUR de eToro |
| [docs/fase0-verificacion-etoro.md](docs/fase0-verificacion-etoro.md) | Los 13 puntos de la API de eToro: qué está verificado en demo y qué no |
| [docs/resultados-fase2-preliminar.md](docs/resultados-fase2-preliminar.md) | Primer backtest con datos reales |

## Arranque

```bash
make init                 # crea .env con contraseñas aleatorias (una vez; nunca lo sobrescribe)
make up                   # todo: PostgreSQL, bot, copias nocturnas, Prometheus, Alertmanager, Grafana, Tempo, OpenTelemetry
make up-core              # solo base de datos, bot y copias
make down                 # para todo; los datos se conservan en los volúmenes
make reset                # BORRA los datos
make smoke                # levanta una copia desechable y comprueba que todo funciona junto (~3 min)
make test                 # mvn verify (los tests de integración usan Docker/Testcontainers)
make e2e                  # bot real + PostgreSQL real + pantalla en Chromium, con MFA y reinicio (Docker)
make mutation             # tests de mutación (PIT) con puntuación mínima por módulo
make ui-install && make ui  # pantalla de agentes (necesita TRADING_API_TOKEN en el bot)
```

Grafana en http://127.0.0.1:3000 (usuario `admin`, contraseña `GRAFANA_PASSWORD` de `.env`). Es lo único publicado en el equipo. Detalle, métricas, alertas y qué no está verificado: [docs/observability.md](docs/observability.md).

Los datos de mercado **no se guardan en git**: viven en PostgreSQL. El universo es un **catálogo de instrumentos en la base de datos** ([ADR-0034](docs/adr/0034-universo-multiactivo-configurable.md)): acciones y ETFs de cualquier mercado, que se gestiona por la API (`/api/catalog`). Al arrancar se siembra con el universo recomendado (`trading-app/src/main/resources/catalog/recommended.csv`) y con las variables antiguas `TRADING_INGESTION_*` y `TRADING_ETORO_INSTRUMENTS` (`config/dev-universe.env`); solo añade lo que falta y no pisa lo que se haya cambiado. Los ISIN y tickers son **sin verificar** contra eToro: un instrumento sin id de eToro sirve para datos y backtests, pero ningún agente puede operarlo hasta que se le ponga ese id.

Perfiles: `dev` (por defecto), `paper`, `live` (`SPRING_PROFILES_ACTIVE`). Secretos solo por variables de entorno.

## Módulos

Maven multimódulo con arquitectura **hexagonal** ([ADR-0025](docs/adr/0025-arquitectura-hexagonal.md)): cada contexto tiene `domain`, `application` y `adapter`, y las dependencias apuntan siempre hacia el dominio (`adapter → application → domain`). Lo hacen cumplir pruebas ArchUnit que fallan `mvn verify`.

```
 adapters de entrada        application (casos de uso)        adapters de salida
 scheduler · HTTP · CLI ──► puertos de entrada ──► servicios ──► puertos de salida ──► JDBC · Yahoo · eToro · Telegram · Micrometer
 Telegram                                  │
                                           ▼
                                        domain  (Strategy, RiskManager, Agent, TaxLedger, órdenes...)
```

| Módulo | Qué contiene | Estado |
| --- | --- | --- |
| `trading-core` | Núcleo compartido. `domain`: `Isin`, `Bar`, `Strategy`, `TargetPortfolio`, `Broker` y sus excepciones, `KillSwitch`, `OrderPlanner`, `RiskRule`. `application`: `RateLimiter` y los puertos `Alerter` e `InstrumentCatalog` | Hecho |
| `trading-data` | Calendario Xetra, validación de calidad, limpieza, hash del dataset (`domain`); `IngestionService` y los puertos `BarRepository` y `BarSource` (`application`) | Hecho. Calendario Xetra **sin verificar** contra el calendario oficial |
| `trading-strategies` | Buy and hold, tendencia, momentum con rotación, volatilidad objetivo, swing RSI, agente aleatorio de control | Hecho |
| `trading-backtest` | Motor (decide al cierre t, ejecuta en la apertura t+1), costes, métricas netas, walk-forward, holdout, sensibilidad ±20 %; informes por un puerto | Hecho |
| `trading-risk` | `RiskManager` con la última palabra: lista blanca, peso máximo, exposición, pérdida diaria, drawdown por agente, liquidez, precio absurdo, duplicados, horario | Hecho |
| `trading-execution` | Máquina de estados de órdenes, persistencia antes de enviar, reconciliación que detiene el trading, `RealTradingGate` (dinero real por agente, cerrado por defecto); puertos `OrderRepository` y `BrokerRefStore`; `DryRunBroker` | Hecho. Sin conectar a un broker real |
| `trading-arena` | Agentes con capital virtual (`Agent` es la raíz de su agregado), controles, vivo-vs-backtest, criterios de finalista; informe HTML por un puerto | Hecho. Sin meses de datos reales |
| `trading-tax` | Libro fiscal FIFO, regla de los dos meses, CSV anual, alerta del modelo 720 | Hecho. **No es asesoramiento**; sin compensación de pérdidas entre años; requiere revisión de un experto |
| `trading-broker-sim` | `SimulatedBroker` (modelo del mercado, es dominio) e inyector de fallos para tests | Hecho |
| `trading-application` | Casos de uso (`RunTradingDay`, `RunArenaDay`, `IngestMarketData`, `CheckSystemHealth`, `RunBacktest`), sus servicios, el watchdog y los puertos de salida de escritura y de lectura (CQRS de nivel 1) | Hecho |
| `trading-adapter-persistence` | PostgreSQL por JDBC (todas las implementaciones de puertos de persistencia y lectura) y las migraciones Flyway | Hecho |
| `trading-adapter-marketdata` | Fuentes de datos: Yahoo (solo GET) y CSV | Hecho |
| `trading-adapter-notification` | Alertas y comandos de Telegram, alertador de log | Hecho |
| `trading-adapter-web` | Página de estado `/status` y `/metrics`, endpoint del kill switch | Hecho |
| `trading-adapter-metrics` | Métricas de negocio con Micrometer | Hecho |
| `trading-broker-etoro` | Adaptador de la API de eToro con límite de ritmo | Compra, cierre por posición, estado, cancelación y cartera **verificados en la demo**; tope por orden. Sin verificar: API real, estado de las órdenes de cierre, órdenes límite |
| `frontend/` | Pantalla React para crear, cambiar, parar, reanudar y escalar agentes, y el cambio a PROD con MFA (ADR-0030, ADR-0031, ADR-0033) | Hecho. Probada en Chromium contra el bot real |
| `trading-app` | Módulo de arranque: configuración Spring, disparadores `@Scheduled` y CLI de backtest. Sin lógica de negocio | Hecho |

## Qué corre dentro de la aplicación

| Pieza | Activación | Descripción |
| --- | --- | --- |
| Ingesta diaria | `trading.ingestion.enabled=true` | Tras el cierre de Wall Street (22:15 Berlín) descarga y valida; alerta de incidencias críticas de los últimos 30 días |
| Job del arena | `trading.arena.enabled=true` | 22:45: repite el histórico, guarda el último día, envía resumen y escribe `reports/arena/arena-AAAA-MM-DD.html`. Usa `trading.arena.start-date` |
| Kill switch | siempre (en BD) | Frena todo el trading; endpoint en 127.0.0.1 con token (`KILL_SWITCH_TOKEN`, 16+ caracteres) |
| Telegram | `TELEGRAM_BOT_TOKEN` y `TELEGRAM_CHAT_ID` | Alertas, y comandos `/kill` y `/status` solo desde el chat configurado. Sin token, las alertas van al log |
| Ciclo diario en la demo de eToro (`AgentsDayService`, caso de uso `RunAgentsDay`, ADR-0028) | `trading.live.enabled=true` (apagado por defecto); 22:30 Berlín, lunes a viernes | Ejecuta todos los agentes activos de la base de datos en la misma cuenta demo; si uno falla, los demás siguen. Por agente y día: sincroniza y reconcilia, lee datos, decide, el `RiskManager` juzga, envía, registra. El día se reclama de forma atómica (`trading_day`): repetirlo o lanzarlo en paralelo no duplica órdenes, y un día que quedó a medias no se reintenta solo. Solo modo DEMO y con tope por orden. Probado de extremo a extremo con la demo para un agente; varios a la vez, solo con simuladores |
| API de agentes | `TRADING_API_TOKEN` (16+ caracteres); puerto 8100 en 127.0.0.1 | Crear, cambiar, parar, reanudar y escalar agentes, catálogo de estrategias, límites y modo. PROD responde 409 salvo con la función activada y MFA |
| Tipos de cambio | `trading.ingestion.enabled=true` con fuente `yahoo` | Antes de los precios, descarga un par `<moneda>/<base>` por cada moneda del catálogo distinta de `trading.currency.base` (`EURUSD=X`...). Sin tipos, un instrumento en otra moneda no tiene precios (se avisa) |
| Catálogo de instrumentos | Siempre (`trading.catalog.seed-recommended`, por defecto `true`) | Acciones y ETFs de cualquier mercado en la base de datos, con auditoría. Alimenta la ingesta (todo lo activo con ticker de Yahoo), la arena, el id de eToro del bróker y el universo permitido de los agentes. Rutas `GET/POST /api/catalog`, `GET/PUT /api/catalog/{isin}` y `/audit` |
| Watchdog | siempre (cada 30 min) | Vigila lo que no genera eventos: datos obsoletos (más de 5 días), día de trading atascado o fallido, órdenes de resultado desconocido más de un día, kill switch activo más de un día, incidencias de datos. Avisa una vez al aparecer y otra al resolverse (sin spam) |
| Página de estado | `trading.monitoring.port` (8098; negativo la desactiva) | Solo lectura. Fuera de Docker, solo en 127.0.0.1; en Compose escucha en la red privada (puerto no publicado). `/status` (JSON, sin importes) y `/metrics` (Prometheus: estado operativo y flujo de dinero por agente) |
| Backtest por consola | `BacktestMain` | Con CSV por ISIN aplica los criterios de la fase 2 y escribe `summary.md` |

Copias de seguridad: las hace solas el servicio `backup` de Compose cada noche y su antigüedad es una métrica con alerta; `scripts/backup.sh` y `scripts/restore-check.sh` sirven para hacerlas y probarlas a mano (ver [runbook](docs/runbook.md)).

## Estado por fase

| Fase | Criterio de salida (resumen) | Estado |
| --- | --- | --- |
| 0 Fundamentos | Demo: orden, catálogo y cartera guardados en BD | Parcial: orden, cierre, cancelación y cartera verificados en la demo; falta la API real y fijar el universo (eToro no devuelve ISIN) |
| 1 Datos | 10+ años limpios, 2 semanas de ingesta automática | Parcial: 4 ETF cargados; faltan las 2 semanas, 2ª fuente y calendario oficial |
| 2 Backtest | 1+ estrategia bate al benchmark en 70 % de ventanas | Resultado negativo preliminar |
| 3 Riesgo y ejecución | 4 semanas en demo sin intervención | Código y ciclo diario listos y probados con la demo; apagado hasta terminar lo pendiente |
| 4 Arena | 1+ finalista con los 5 criterios | Sin arrancar; necesita meses |
| 5 Dinero real | 3 meses sin incidentes | No procede aún |
| 6 Capas avanzadas | Mejora neta demostrada | Abierta |

## Pendiente en el código

Lo que falta implementar o probar antes de encender nada. Las verificaciones contra eToro real, Telegram y la VM se hacen al final, cuando esto esté cerrado. Las fases se cumplen con el tiempo, una vez en marcha.

**Configuración por defecto: lo mínimo**

- [x] Valores por defecto mínimos: sin configurar, el capital de un agente (API, agente sembrado y arena) es el mínimo que aceptan las reglas (`minOrderAmount / maxWeightPerAsset`, hoy 40) y no tiene pasos de escalado. `TRADING_LIVE_CAPITAL` y `TRADING_ARENA_CAPITAL` lo cambian.
- [x] El mínimo por orden de eToro es 10 **USD** y `min-order-amount` se compara en la moneda base: con una base distinta de USD el bot avisa al arrancar (no convierte, no tiene tipo en ese momento). En EUR, 10 cubre los 10 USD mientras el euro valga más que el dólar; con divisas más débiles hay que subirlo a mano.

**Universo y estrategias**

- [x] Decidido: universo multiactivo y configurable, acciones y ETFs de cualquier mercado ([ADR-0034](docs/adr/0034-universo-multiactivo-configurable.md)).
- [x] Catálogo de instrumentos en la base de datos, gestionado por la API, con el universo recomendado como semilla (ADR-0034).
- [x] Pantalla del catálogo (alta, edición, id de eToro, activar y desactivar, historial) y nombres del catálogo en el selector de universo del formulario de agentes. La prueba e2e contra el bot real corre solo en CI.
- [x] Calendario por bolsa en la validación de datos (Xetra, EE. UU. y Euronext; el resto, solo días laborables) y fecha de sesión de Yahoo en la hora de la bolsa. **Sin verificar** contra los calendarios oficiales.
- [x] Un agente con instrumentos de varias bolsas solo opera los días en que todas tienen barra: decidido y documentado en [ADR-0036](docs/adr/0036-dias-con-varias-bolsas.md) (no se arrastran precios).
- [x] El aviso de «sin datos» del ciclo en vivo distingue un día cerrado de la bolsa según su calendario (aviso INFO) de un dato que falta de verdad (WARNING). Solo es tan fiable como el calendario, que no está contrastado con el oficial.
- [x] Ciclo diario después del cierre de EE. UU.: ingesta 22:15, ciclo 22:30 y arena 22:45 (Berlín), configurables con `TRADING_INGESTION_CRON`, `TRADING_LIVE_CRON` y `TRADING_ARENA_CRON`. Sin verificar que Yahoo ya publique la barra del día a esa hora.
- [x] Dividendos: se identifican con Yahoo y se devengan por agente como **estimación** bruta ([ADR-0037](docs/adr/0037-dividendos.md)). Pendiente: confirmar con lo que abona eToro (retención, fecha), moverlos al efectivo/libro fiscal y que el backtest los incluya (hoy usa cierres sin ajustar).
- [x] Moneda base configurable (`trading.currency.base`, por defecto USD, la de la cuenta demo) con precios convertidos al leer con tipos diarios de Yahoo ([ADR-0035](docs/adr/0035-moneda-base-configurable.md)).
- [x] Tipos oficiales del BCE para el libro fiscal: descarga diaria, serie aparte y conversión por operación ([ADR-0039](docs/adr/0039-tipos-oficiales-bce-libro-fiscal.md)). **No comprobado:** la primera descarga real del BCE y el criterio de fecha (lo revisa un asesor). La comisión de conversión está en el modelo de costes (ADR-0038).
- [x] Informe fiscal por agente y año: `GET /api/agents/{id}/tax/{año}` (ventas en euros, FIFO y regla de los dos meses, con el tipo del BCE de cada día). Responde 409 si falta un tipo, no estima. Es una ayuda para contrastar con el extracto, no una declaración: lo revisa un asesor. Sin dividendos, retenciones ni compensación de pérdidas entre años. **No comprobado** con operaciones reales.
- [x] Estrategia `breakout` (canal de Donchian: compra al romper el máximo de `entryDays` días, vende al romper por debajo del mínimo de `exitDays`, hasta `maxPositions` posiciones), pensada para activos volátiles, configurable por agente y incluida en el backtest. **Sin probar con datos reales**: no hay prueba de que bata al benchmark.
- [x] Backtest de la fase 2 con el universo volátil (7 acciones de EE. UU. y QDVE, desde 2015-12, benchmark EUNL) y `breakout`, sin abrir el holdout (2026-12-03): **ninguna de las cinco estrategias cumple el 70 % de ventanas** (trend 50 %, momentum 33 %, vol-target 50 %, swing 33 %, breakout 50 %, con 6 ventanas cada una). **No fiable todavía:** el informe señala 727 incidencias críticas en los datos (548 «huecos» que son festivos de EE. UU. frente al calendario de Xetra, y 179 saltos de precio), y el CLI mezcla USD y EUR sin convertir. Encontró y corrigió un fallo real: `SwingRsi` podía devolver más del 100 % si el bróker aún tenía más posiciones que huecos.
- [x] Modelo de costes único y configurable para arena y backtest (`trading.costs.*`, [ADR-0038](docs/adr/0038-costes-de-ejecucion.md)), con la comisión de conversión para instrumentos en otra moneda. **No comprobado:** el *spread* por defecto (10 pb) sale de una sola consulta de un ETF, y la comisión de conversión real de tu cuenta (por defecto 0).
- [ ] Medir costes con el mercado abierto en Xetra, en la cuenta real (solo lectura) y con conversión de moneda. **Medido en la demo el 2026-12-03:** SXR8.DE y las acciones cobran **1 USD fijo por operación**, EUNL.DE no, y el *spread* es de 0,9–2 pb ([ADR-0040](docs/adr/0040-comision-fija-por-operacion.md)). Falta modelar la comisión fija en `CostModel`.
- [x] Comisión fija por operación en el modelo de costes (`trading.costs.fixed-fee`, por defecto 1, y `fixed-fee-by-isin`; [ADR-0041](docs/adr/0041-comision-fija-en-el-modelo-de-costes.md)): se paga encima de la compra y sale del producto de la venta. **No comprobado** con el mercado abierto ni en la cuenta real; la cifra está en USD.
- [x] Un id de eToro que ya tiene otro instrumento responde 409 (antes 500) y la semilla no lo duplica.
- [x] El backtest por consola valida cada instrumento con el calendario de su bolsa (`ISIN,BOLSA` en el fichero de ISIN; antes todo con Xetra, de ahí los 548 «huecos» falsos). **Sigue sin convertir monedas**: mezclar USD y EUR en el mismo backtest da resultados poco fiables hasta que el CLI lea tipos de cambio.
- [x] Ids de eToro de los instrumentos recomendados comprobados en la demo el 2026-12-03 por símbolo y nombre: 21 de 25 tienen id. EUNK, SXRV, QDVG y QDVF **no existen en eToro**. SAP.DE y SIE.DE cotizan en FRA, no en Xetra. Los ISIN siguen sin verificar. La semilla solo añade lo que falta: en una base ya creada hay que rellenarlos con `PUT /api/catalog/{isin}`.

**Ejecución en eToro**

- [x] Estado de las órdenes de cierre: `GET /api/v1/trading/info/demo/close-orders/{id}` (ya en el código; verificado el 2026-12-03 con una acción de EE. UU.). Falta repetirlo con un ETF de Xetra con el mercado abierto.
- [x] `referenceId` es el `x-request-id` que ya enviamos (el id interno), así que no hay nada que guardar. Pero `orders:lookup?referenceId=` da 404 incluso con órdenes ejecutadas: no sirve para enlazar respuestas perdidas. Para eso, cruzar con la cartera y las órdenes pendientes.
- [x] Órdenes límite: el cuerpo es `orderType` `LimitIOC` + `limitRate`, pero **la demo no respeta el límite** (compra de AAPL con límite 100 a precio 346 se ejecutó a 346,06) y con el mercado cerrado las rechaza (2039). **No activarlas**; el código sigue rechazándolas.
- [ ] `ordersForOpen` mantiene órdenes rechazadas (`statusID` 1) tras el rechazo: cruzar con `orders:lookup` antes de contar órdenes abiertas.
- [x] Asignar a un instrumento un id de eToro que ya usa otro devuelve **500** en vez de 409 (la restricción única de la base de datos salta sin traducirse). Lo destapó la semilla nueva en `make e2e`; el test usa ahora un id libre. **Resuelto en #115:** ahora responde 409 y la semilla no lo duplica.
- [ ] **Pruebas que solo puedes hacer tú** (no comprobadas): (a) Telegram: pon `TRADING_API_TOKEN` en `.env`, reinicia el bot y haz `PUT /api/system/mode` con `{"mode":"PROD"}` (se rechaza con la función apagada y debe llegar la alerta a tu chat); luego manda `/status` desde tu chat y desde otro (solo el tuyo debe contestar) y `/kill` solo desde el tuyo. (b) Que Yahoo ya publique la barra del día a las 22:15 (Berlín): mirar `bar_daily` después de esa hora. (c) Dividendos de Yahoo frente a lo que abona eToro, cuando una posición cobre uno. (d) `EToroDemoLiveTest` con Xetra abierta (09:00–17:30 Berlín).
- [x] Preflight de elegibilidad también en demo (`/trading/info/demo/eligibility`, `trading.etoro.demo-preflight`, activo por defecto): rechaza antes de enviar lo que no sea un activo real en largo, sin permiso de abrir o cerrar, o por debajo del mínimo. La ruta demo está verificada solo para los 3 ETFs; con acciones **no comprobado** (se apaga con `false`). El coste estimado sigue siendo solo de real.
- [ ] Prueba automatizada de varios agentes en la misma cuenta contra el servidor simulado de eToro.
- [ ] Idea futura, sin escribir todavía: servidor eToro falso reutilizable, con los mismos endpoints que usa `trading-broker-etoro` (precios, búsqueda, compra, cierre, estado y cancelación, posiciones), con URL base configurable y estado en memoria. Serviría para probar el bot sin la cuenta demo (varios agentes, 404 de `orders:lookup`, rechazos, rellenos parciales, caídas y límites de tasa), en CI y en `make e2e`. Solo reproduce lo ya conocido de la API: no sustituye la verificación real. Necesitaría su ADR.

**Datos**

- [ ] Calendario de Xetra (y de las bolsas nuevas) contrastado con el oficial.
- [ ] Segunda fuente de datos para cruzar con Yahoo, o dejar documentado que no la habrá (ADR-0005).

**Documentación y nombre**

- [x] README en inglés: [README.en.md](README.en.md), un resumen; este README en español es la fuente de verdad. El resto de `docs/` se queda en español (decidido: traducir se desfasa antes de lo que sirve).
- [x] Repositorio renombrado a `trading-friend`: URLs, ruta `/opt/trading-friend`, repositorio por defecto de `deploy.sh` y de Terraform actualizados. Se mantienen a propósito `etf-trading-bot` (nombre interno del proyecto Maven, de la imagen y de Docker) y la clave de proyecto de Sonar `adrianrevilla009_adri-trader`, que vive en SonarCloud y hay que renombrar allí a la vez. El título del README sigue siendo `etf-trading-bot`.

**Verificación final (al terminar lo anterior, con las claves en `.env`)**

- [ ] Prueba repetible en demo (`EToroDemoLiveTest`) y un ciclo completo de varios agentes.
- [ ] Alertas reales por Telegram.
- [ ] Orden real mínima y su precio y moneda (fila 12).

## CI/CD y seguridad

Cada PR pasa por tests, escaneo de secretos y vulnerabilidades, CodeQL, comprobaciones de Terraform y construcción de la imagen con prueba de arranque; los releases se publican en ghcr.io firmados (cosign), con procedencia y SBOM, y se promueven a `dev`, `paper` o `live` verificando la firma. Detalle, herramientas y lo que aún no se ha ejecutado en [docs/ci-cd.md](docs/ci-cd.md). Hooks locales: `make hooks`. Política de seguridad: [SECURITY.md](SECURITY.md).

## Infraestructura (opcional)

`infra/terraform/` es un esqueleto para practicar Azure (PostgreSQL gestionado, Key Vault, Log Analytics). Pasa `terraform validate` pero **nunca se ha aplicado**. El bot no lo necesita: corre en local con `make up`. Ver [infra/terraform/README.md](infra/terraform/README.md).

## Convención de trabajo

Ramas cortas, PR con CI en verde y squash. **Cada PR que cambie el comportamiento actualiza este README** (módulos, estado, configuración).

## Pruebas

`make test` ejecuta todo (JaCoCo genera `target/site/jacoco` por módulo). Además de los tests unitarios hay: concurrencia e integridad sobre PostgreSQL real (`PersistenceIntegrityTest`), bucle diario de extremo a extremo (`TradingDayServiceTest`), robustez de estrategias con datos raros y servidores falsos para eToro, Yahoo y Telegram, y **pruebas de arquitectura** (ArchUnit: dominio sin frameworks, capas hacia dentro, adaptadores independientes, sin ciclos), cada una con una prueba negativa que demuestra que falla si se viola. Estos tests encontraron y corrigieron errores reales (fills duplicados bajo concurrencia, estados de orden contradictorios, ingesta paralela).
