# REPORT

1.
- Cambio: `EToroConfig.java` (ruta de cartera) y `EToroBroker.java` (`cash()` y `portfolio()`).
- Por qué: la ruta antigua no existía (404). La ruta real es `/api/v1/trading/info/{env}/pnl` y el saldo está en `clientPortfolio.credit`.
- Cómo comprobarlo: `mvn -pl trading-broker-etoro -am test -Dtest=EToroBrokerTest` → 16 tests, 0 fallos.

2.
- Cambio: `docs/fase0-verificacion-etoro.md`, fila 5.
- Por qué: la ruta de cartera ya está comprobada; faltaba dejarlo escrito, y también lo que sigue sin comprobar (posiciones y moneda USD).
- Cómo comprobarlo: abrir el archivo y leer la fila 5. Los tests del módulo eToro pasan (`mvn -pl trading-broker-etoro -am test`).

3.
- Cambio: `Dockerfile`, se añade `apk upgrade` a la imagen final.
- Por qué: apareció una vulnerabilidad nueva (libfontenc, HIGH) en la imagen base y el CI se ponía en rojo.
- Cómo comprobarlo: en el PR 51 el trabajo "Image" y el "CI gate" salen en verde.

4.
- Cambio: `.github/dependabot.yml`, Dependabot ignora las subidas de versión mayor de `grafana/tempo`.
- Por qué: Tempo 3 necesita migrar su configuración y la pila completa falla con él (PR 45), así que no debe volver a proponerse hasta migrarlo.
- Cómo comprobarlo: el PR pasa el "CI gate"; Dependabot deja de abrir PR de Tempo 3.

5.
- Cambio: `scripts/check-ops.sh`, versiones y digests de Prometheus y Alertmanager.
- Por qué: el script validaba las alertas con versiones viejas (v3.5.0 y v0.28.1) mientras el compose ya usa v3.16.0 y v0.35.0.
- Cómo comprobarlo: el trabajo "Operations config" del CI valida las alertas con las versiones nuevas y sale en verde.

6.
- Cambio: `docs/fase0-verificacion-etoro.md`, filas 5, 10 y 13.
- Por qué: se probó la API de eToro solo con lectura. Se encontraron 3 ETF (ids 15348, 3275 y 2914) y las velas diarias solo llegan a 176 días, así que no sirven para el histórico de 10 años.
- Cómo comprobarlo: leer esas filas; el programa de prueba solo hizo peticiones de lectura y no se envió ninguna orden.

7.
- Cambio: `docs/fase0-verificacion-etoro.md`, filas 3, 4, 6, 10 y 11.
- Por qué: se probó con solo consultas (sin órdenes) y se descubrió que los 3 ETF son activos reales (no CFD), que el mínimo es 10 USD y que la ruta del coste estimado del código es incorrecta.
- Cómo comprobarlo: leer esas filas. Ninguna orden se envió; el código del bot todavía no se ha corregido.

8.
- Cambio: `scripts/smoke-stack.sh`, la comprobación de trazas en Tempo ahora pide un rango de tiempo (última hora).
- Por qué: con Tempo 2.10 y 3.1 la búsqueda sin rango no encontraba trazas y el CI fallaba. Es una prueba: la causa no está confirmada.
- Cómo comprobarlo: el PR 58 (Tempo 2.10) con esta corrección debe pasar el trabajo "Whole stack". Con Tempo 2.8 pasa igual.

9.
- Cambio: `EToroBroker.preflight` y `EToroConfig` (rutas nuevas de elegibilidad y coste), y `EToroBrokerTest`.
- Por qué: la comprobación antigua usaba una ruta que no existe y habría rechazado todas las órdenes reales. Ahora se comprueba que el ETF es un activo real, que se puede abrir o cerrar, el mínimo y el coste estimado.
- Cómo comprobarlo: `mvn -pl trading-broker-etoro -am test -Dtest=EToroBrokerTest` → 25 tests, 0 fallos. Solo se probaron consultas contra eToro; no se envió ninguna orden.

10.
- Cambio: `.github/dependabot.yml` (Dependabot ignora todas las versiones nuevas de `grafana/tempo`) y un comentario en `scripts/smoke-stack.sh`.
- Por qué: Tempo 2.10 y 3.1 fallan la comprobación de trazas de la pila. Se probó dar un rango de tiempo a la búsqueda y no lo arregló; la causa no se conoce y hace falta Docker local para depurarla.
- Cómo comprobarlo: el PR pasa el "CI gate"; Dependabot deja de abrir PR de Tempo y se cierra el PR 58.

10.
- Cambio: `docs/fase0-verificacion-etoro.md`, sección nueva «Verificado con la clave demo».
- Por qué: se hizo la primera orden demo (compra de 10 USD de EUNL.DE y cierre) y se vio que el cuerpo de la orden y la ruta de cierre del código no coinciden con eToro.
- Cómo comprobarlo: leer esa sección. La cartera demo quedó vacía y con el saldo original (100000); no se tocó la cuenta real.

11.
- Cambio: `EToroConfig` (campo nuevo `maxOrderAmount`) y `EToroBroker.submit`, más 3 tests.
- Por qué: tope duro por orden; si el importe lo supera, se rechaza antes de enviar nada. Así las pruebas con eToro no pueden gastar de más.
- Cómo comprobarlo: `mvn -pl trading-broker-etoro -am test -Dtest=EToroBrokerTest` → 28 tests, 0 fallos.

12.
- Cambio: `EToroBroker` (compra, venta por cierre de posición, estado, cartera) y `EToroConfig` (rutas nuevas), con tests y una prueba opcional `EToroDemoLiveTest`.
- Por qué: el código antiguo enviaba un cuerpo que eToro rechaza y no sabía vender ni leer la cartera real; ahora usa lo comprobado en demo, con tope de 10 por orden.
- Cómo comprobarlo: `mvn -pl trading-broker-etoro -am test` → 40 tests, 0 fallos; con `ETORO_LIVE_DEMO=1` la prueba real compra 10 USD y los cierra en demo (cuenta demo limpia al final).

13.
- Cambio: `LiveConfig`, `EtoroProperties`, `LiveProperties` (trading-app), `CashCappedBroker` (trading-core), `application.yml`, `docker-compose.yml` y el ADR-0028.
- Por qué: el bot ya puede correr cada día (19:15) contra la cuenta demo de eToro, con tope de 10 por orden, solo modo DEMO y apagado por defecto.
- Cómo comprobarlo: `mvn -pl trading-app -am test -Dtest=LivePropertiesTest,CashCappedBrokerTest` → 11 tests, 0 fallos; el CI arranca la aplicación con el ciclo encendido (`LiveContextTest`).

14.
- Cambio: `docs/fase0-verificacion-etoro.md`, sección «Cancelación e instrumentos».
- Por qué: se probó en demo cancelar una orden pendiente (funciona con la ruta del código) y se comprobó que eToro tiene 3 de los 4 ETF del universo; EUNK.DE no existe allí.
- Cómo comprobarlo: leer la sección. Solo se hizo una orden pendiente de 10 USD en demo y se canceló; la cuenta demo quedó limpia.

15.
- Cambio: `docs/adr/0029-yahoo-fuente-historico.md` y el índice de ADR.
- Por qué: faltaba cerrar la elección de la fuente de datos históricos. Se comparó Yahoo con las velas de eToro del último año: diferencia media entre 0,05 % y 0,14 %.
- Cómo comprobarlo: leer el ADR. Solo se hicieron consultas de lectura; no se envió ninguna orden.

16.
- Cambio: `LiveProperties`, `LiveConfig` y `DataConfig`: opción `trading.live.run-on-startup-day` y orden de arranque (primero la ingesta, luego el día).
- Por qué: poder probar el ciclo completo de un día concreto contra la demo sin esperar a las 19:15.
- Cómo comprobarlo: `mvn -pl trading-app -am test -Dtest=LivePropertiesTest` → 8 tests, 0 fallos; con la opción puesta, el log muestra `Live day ... TRADED`.

17.
- Cambio: `EToroBroker.lookup`: el precio medio de una compra ahora es importe / unidades (en la moneda de la cuenta).
- Por qué: la prueba completa con la demo se paraba en la reconciliación (esperadas 0,07843 unidades, eToro 0,071552) porque el importe estaba en USD y el precio en EUR.
- Cómo comprobarlo: `mvn -pl trading-broker-etoro -am test -Dtest=EToroBrokerTest` → 40 tests, 0 fallos; el ciclo completo en demo reconcilia sin diferencias.

18.
- Cambio: `EtoroProperties` (campo `minOrderAmount`), `LiveConfig` (el riesgo usa ese mínimo) y `application.yml`.
- Por qué: en la prueba con la demo el bot envió una compra de 3,31; eToro la aceptó y la rechazó después (mínimo 10 USD). Ahora el riesgo descarta las órdenes menores de 10 antes de enviarlas.
- Cómo comprobarlo: `mvn -pl trading-app -am test -Dtest=LivePropertiesTest` → 9 tests, 0 fallos; en la demo, un día sin orden pequeña: `sent 0` y la orden rechazada anterior queda `REJECTED`.

19.
- Cambio: `docs/runbook.md` (sección nueva del ciclo diario en demo) y `CLAUDE.md` (lo que sigue sin verificar).
- Por qué: explicar cómo encender, probar, vigilar y apagar el ciclo demo, y dejar claro qué está ya comprobado en eToro y qué no.
- Cómo comprobarlo: leer la sección «Ciclo diario en la cuenta demo de eToro» del runbook.

20.
- Cambio: `docs/moneda-y-conversion.md` (documento nuevo).
- Por qué: dejar por escrito cómo afecta el cambio USD/EUR de eToro al dinero real, marcando lo que no está comprobado.
- Cómo comprobarlo: leer el documento; no cambia código, así que no hay tests nuevos.

21.
- Cambio: `docs/adr/0030-agentes-dinamicos-api-ui.md` y su fila en `docs/adr/README.md`.
- Por qué: dejar decidido que los agentes se crean y paran desde una API y una UI, con la configuración en base de datos.
- Cómo comprobarlo: leer la ADR; no cambia código, así que no hay tests nuevos.

22.
- Cambio: `trading-core`, paquete `domain`: `AgentConfig`, `CapitalPolicy`, `EscalationStep`, `TradingMode`, `AgentRunState` (clases nuevas) y sus tests.
- Por qué: es el modelo del agente configurable (estrategia, parámetros, capital, pasos); rechaza capital bajo el mínimo y el modo PROD.
- Cómo comprobarlo: `mvn -pl trading-core test` → 55 tests, 0 fallos.

23.
- Cambio: `V7__agent.sql`, `AgentStore` (puerto) y `JdbcAgentStore` (adaptador), más `AgentConfig` que ignora ceros de más (200 = 200.00).
- Por qué: guardar los agentes y cada cambio de su configuración (quién, cuándo, valor anterior y nuevo) en la base de datos.
- Cómo comprobarlo: `mvn -pl trading-adapter-persistence -am test` → 10 tests nuevos de base de datos y 21 del dominio, 0 fallos.

24.
- Cambio: `JdbcAgentStore` (SQL en bloques de texto y sin `Optional.get`).
- Por qué: la revisión estática (Semgrep) rechazaba esas dos formas de escribir; el comportamiento no cambia.
- Cómo comprobarlo: `bash scripts/semgrep.sh` → sin hallazgos; `JdbcAgentStoreTest` en verde.

25.
- Cambio: `AgentBudgetBroker` (core), `OrderRepository.netUnitsAll/committedAmount` (memoria y JDBC), `ExecutionService.reconcileAll`, y `TradingDayService` ahora reconcilia toda la cuenta.
- Por qué: varios agentes comparten una cuenta de eToro; antes cada uno comparaba la cuenta entera con su libro y se paraban entre sí, y el efectivo no bajaba al gastar.
- Cómo comprobarlo: `mvn -pl trading-app -am test` → test nuevo de dos agentes en la misma cuenta, más 10, 5, 3 y 5 tests nuevos, 0 fallos.

26.
- Cambio: `trading-strategies`: `ParamSpec`, `StrategyDefinition`, `StrategyCatalog` y `BuiltinStrategies` (clases nuevas).
- Por qué: un catálogo abierto de estrategias con sus parámetros y rangos; añadir una estrategia nueva no cambia la API ni la pantalla.
- Cómo comprobarlo: `mvn -pl trading-strategies -am test` → 13 tests de parámetros y 8 del catálogo, 0 fallos.

27.
- Cambio: `AgentConfig` ahora guarda el universo de ETF de cada agente; `V8__agent_universe.sql` y `JdbcAgentStore` lo guardan y auditan.
- Por qué: cada agente debe saber qué ETF puede operar (buy-and-hold usa el primero); sin esto no se puede crear desde la API.
- Cómo comprobarlo: `mvn -pl trading-adapter-persistence -am test` → 23 tests del dominio y 11 de base de datos, 0 fallos.

28.
- Cambio: `AgentsDayService`, `LiveAgentDayFactory`, `RunAgentsDay`, `AgentsConfig` y `LiveConfig`: el ciclo diario ahora ejecuta todos los agentes activos de la base de datos.
- Por qué: se pueden tener varios agentes con estrategias distintas en la misma cuenta demo; si uno falla, los demás siguen. El agente de antes (`live-demo`) se crea solo si no hay ninguno.
- Cómo comprobarlo: `mvn verify` → tests nuevos (4 de AgentsDayService, 4 de LiveAgentDayFactory, 1 de contexto), 0 fallos.

29.
- Cambio: `AgentService`, `ModeService`, puertos `ManageAgents`, `QueryAgents`, `ManageMode` y los DTO de lectura (`AgentView`, `StrategyView`, `AuditView`, `ModeView`).
- Por qué: son los casos de uso que usará la API: crear, cambiar, parar y reanudar agentes, ver el catálogo y pedir el modo (PROD se rechaza con un motivo claro).
- Cómo comprobarlo: `mvn -pl trading-app -am test` → 11 tests de agentes y 10 de modo, 0 fallos; ArchUnit sigue en verde.

30.
- Cambio: `AgentsApiServer` (adaptador web), `ApiConfig`, `ApiProperties`, `application.yml`, `docker-compose.yml` y `.env.example` (nueva variable `TRADING_API_TOKEN`).
- Por qué: la API JSON para crear, cambiar, parar y reanudar agentes, ver el catálogo y pedir el modo; solo escucha en local y exige un token; PROD responde 409.
- Cómo comprobarlo: `mvn -pl trading-app -am test -Dtest=ApiContextTest,AgentsApiServerTest` → 12 tests HTTP y 2 de extremo a extremo con base de datos real, 0 fallos; `bash scripts/check-ops.sh` → OK.

31.
- Cambio: `QueryAgents.limits()`, `LimitsView` y la ruta `GET /api/limits`.
- Por qué: la pantalla muestra el capital mínimo (40) y los límites de orden sin adivinarlos; el servidor los sigue aplicando igual.
- Cómo comprobarlo: `mvn -pl trading-app -am test -Dtest=AgentServiceTest,AgentsApiServerTest,ApiContextTest` → 25 tests, 0 fallos.

32.
- Cambio: carpeta `frontend/` (React + TypeScript + Vite), job `frontend` en `ci.yml`, Dependabot para npm, objetivos `make ui`, `make ui-install`, `make ui-test`, y la sección «Agentes desde la pantalla» del runbook.
- Por qué: la pantalla para crear, cambiar, parar y reanudar agentes y ver su historial, con las reglas que aplica el servidor explicadas.
- Cómo comprobarlo: `make ui-test` → 21 tests (api, formulario, pantalla), tipos y build sin errores; `npm audit` sin hallazgos.

33.
- Cambio: `CLAUDE.md`, `docs/PRD.md`, `docs/TRD.md` y `docs/adr/0028` (nota de sustitución parcial por la ADR-0030).
- Por qué: la documentación decía «sin frontend» y un solo agente; ahora hay pantalla y varios agentes, y lo no probado en eToro queda declarado.
- Cómo comprobarlo: leer los cambios; no cambia código.

34.
- Cambio: `Totp` y `Base32` (dominio), `ModeService`, `ProdSwitchPolicy`, `ManageMode`, `ModeAuditLog`, `JdbcModeAuditLog` y la migración `V9__mode_audit.sql`.
- Por qué: el cambio de DEMO a PROD pasa por varios guardas: función apagada por defecto, desafío de un solo uso, frase exacta, código MFA que no se repite, bloqueo tras 3 fallos y registro antes de cambiar.
- Cómo comprobarlo: `mvn -pl trading-app -am test -Dtest=ModeServiceTest,TotpTest,JdbcModeAuditLogTest` → 28 + 22 + 3 tests, 0 fallos (incluye los vectores del RFC 6238).

35.
- Cambio: `AgentsDayService` (recibe el modo) y las rutas `POST /api/system/prod/challenge` y `/confirm` de `AgentsApiServer`, con los códigos 403 y 423.
- Por qué: en PROD el ciclo diario no opera (no hay bróker real) y avisa; la API da una respuesta igual para cualquier factor incorrecto.
- Cómo comprobarlo: `mvn -pl trading-app -am test -Dtest=AgentsDayServiceTest,AgentsApiServerTest,ApiProdContextTest` → 0 fallos; el último prueba todo con base de datos real y códigos MFA reales.

36.
- Cambio: `frontend/src/components/ProdSwitchDialog.tsx`, `App.tsx`, `api.ts` y `types.ts`.
- Por qué: tres pantallas de confirmación (avisos con casillas, código y frase, última confirmación) y un banner rojo mientras se está en PROD.
- Cómo comprobarlo: `make ui-test` → 29 tests, tipos y build sin errores.

37.
- Cambio: ADR-0031, `docs/runbook.md`, `CLAUDE.md`, `ProdProperties`, `application.yml`, `docker-compose.yml`, `.env.example` y `scripts/new-mfa-secret.sh`.
- Por qué: dejar por escrito la decisión y cómo encender la función (apagada por defecto) con un secreto MFA propio.
- Cómo comprobarlo: `bash scripts/new-mfa-secret.sh` imprime un secreto nuevo; `bash scripts/check-ops.sh` → OK.

38.
- Cambio: `.gitleaks.toml` (se permite el valor exacto del secreto MFA de prueba).
- Por qué: el escáner de secretos marcaba la clave de prueba de las pruebas; es la clave pública de ejemplo del RFC 6238, no un secreto real.
- Cómo comprobarlo: el job «Secret scan» del PR pasa; un secreto distinto en los mismos ficheros se seguiría detectando.

39.
- Cambio: `ApiLoadTest`, `ApiSecurityTest`, `ApiContractTest`, `DatabaseChaosTest`, `ModeServiceChaosTest`, `PropertyTest`, `MigrationsTest` y `contract/api-contract.json` (más `contract.test.ts` en la pantalla).
- Por qué: pruebas de carga, carreras, seguridad con entradas hostiles, caos (base de datos congelada, alertas y registro caídos) y contrato entre servidor y pantalla.
- Cómo comprobarlo: `mvn verify` → todo verde; estas pruebas encontraron errores reales (500 por `null`, número enorme que agotaba memoria, API bloqueada con la base de datos congelada, `TRUNCATE` que saltaba la inmutabilidad).

40.
- Cambio: `AgentService`, `AgentConfig`, `StrategyCatalog`, `AgentsApiServer`, `ModeService`, `application.yml` y la migración `V10__forbid_truncate.sql`.
- Por qué: arreglar lo que encontraron las pruebas: `null` da 400 y no 500, límite de magnitud en números, 16 hilos y tiempos de espera con la base de datos, `TRUNCATE` prohibido en libro y auditorías, alertas de mejor esfuerzo, comandos sincronizados.
- Cómo comprobarlo: `mvn verify` → los tests nuevos de cada caso pasan; `make e2e` → «E2E OK».

41.
- Cambio: `scripts/e2e.sh`, `frontend/e2e/*`, `frontend/vitest.e2e.config.ts` y el objetivo `make e2e`.
- Por qué: la prueba de punta a punta: el jar real, PostgreSQL real, el cliente real de la pantalla y códigos MFA reales, con un reinicio a mitad y comprobación de la base de datos.
- Cómo comprobarlo: `make e2e` → «E2E OK» (≈ 75 s, necesita Docker).

42.
- Cambio: perfil `mutation` del `pom.xml`, `scripts/mutation.sh`, `make mutation`, tests nuevos (`RulesBoundaryTest`, `ExecutionServiceStatesTest`, `SafetyPartsTest`, `ProdSwitchPolicyTest`…) y tests de aplicación movidos a `trading-application`.
- Por qué: la mutación mide si los tests notarían un cambio; dominio 96 %, aplicación 100 %, riesgo 96 %, ejecución 99 %, con mínimo por módulo.
- Cómo comprobarlo: `make mutation` → «MUTATION OK».

43.
- Cambio: `ci.yml` (jobs `e2e` y `mutation` dentro del `CI gate`), `docs/testing.md`, ADR-0032 y `CLAUDE.md`.
- Por qué: que la puerta de CI exija estas pruebas y que quede escrito qué se prueba, cómo y qué NO está cubierto.
- Cómo comprobarlo: el PR muestra los jobs `End to end` y `Mutation testing` en verde dentro de `CI gate`.

44.
- Cambio: `StrategyBoundaryTest` (valores exactos y límites de indicadores y estrategias), `Indicators.rsi` simplificado y `trading-strategies` añadido a `scripts/mutation.sh` con mínimo 90 %.
- Por qué: las estrategias estaban fuera de la puerta con un 68 % de mutación; ahora llegan al 96 % y el CI vigila que no bajen.
- Cómo comprobarlo: `make mutation` → «trading-strategies … Killed 197 (96%)» y «MUTATION OK».

45.
- Cambio: `frontend/browser/ui.spec.ts` y `playwright.config.ts` (Playwright, Chromium) y una fase 3 en `scripts/e2e.sh`.
- Por qué: la pantalla solo se probaba con jsdom; ahora un navegador real la recorre contra el bot real (token, crear, parar, MFA mal y bien, volver a DEMO, CORS).
- Cómo comprobarlo: `make e2e` → «1 passed» de Playwright y «E2E OK».

46.
- Cambio: `actionlint` pasado a los workflows (sin avisos), `E2E_PLAYWRIGHT_DEPS` en el job `e2e` del CI y textos de `docs/testing.md` y ADR-0032.
- Por qué: dejar de dar por bueno el CI sin validarlo y quitar de «no cubierto» lo que ya se cubre.
- Cómo comprobarlo: `docker run --rm -v "$PWD:/repo" -w /repo rhysd/actionlint` no imprime nada.

47.
- Cambio: `ApiConfig.agentsApiServer` ahora depende de `flywayInitializer` y `scripts/e2e.sh` espera a `/api/agents` en vez de `/api/system`.
- Por qué: el e2e en CI encontró que la API empezaba a escuchar antes de terminar las migraciones y daba 500 en los primeros instantes.
- Cómo comprobarlo: `make e2e` → «E2E OK»; el job `End to end` del PR en verde.

48.
- Cambio: línea «Lo que no está verificado» de `CLAUDE.md`.
- Por qué: la pantalla contra el bot real ya se prueba en un navegador real y no debe figurar como no verificada.
- Cómo comprobarlo: `grep Chromium CLAUDE.md` y el job `End to end` del CI.

49.
- Cambio: `ScalingPolicy` (dominio), `CapitalPolicy`, `AgentConfig` (tope, salto máximo, días entre pasos, `nextStep` y `escalated`), `AgentService.escalate`, `POST /api/agents/{id}/escalate`, `LimitsView`, `ScalingProperties` y `TRADING_SCALING_*`.
- Por qué: el escalado debe ser configurable (pasos por agente y límites por configuración) y el servidor debe imponerlo; antes los pasos eran solo datos.
- Cómo comprobarlo: `ScalingRulesTest`, `AgentScalingTest`, `JdbcAgentStoreTest`, `ApiContractTest` y `make e2e` en verde.

50.
- Cambio: botón «Subir de paso» con confirmación en la pantalla, los límites en el formulario, el contrato `escalateNotDue` y la ADR-0033 con su runbook.
- Por qué: que la confirmación de una persona (ADR-0008) tenga un sitio donde hacerse y que se vean los límites que impone el servidor.
- Cómo comprobarlo: `npm test` en `frontend/` (62 pruebas) y la sección «Escalado del capital» del runbook.

51.
- Cambio: el tope de capital por agente por defecto baja de 1000 a 100 € (`ScalingProperties`, `application.yml`, `.env.example`, `docker-compose.yml`, ADR-0033, runbook y e2e).
- Por qué: en la fase de demo queremos probar con poco y ser conservadores; el tope real lo fijas tú antes de la fase 5.
- Cómo comprobarlo: `make e2e` y `GET /api/limits` devuelve `maxCapitalPerAgent` 100.

52.
- Cambio: verificación en demo y en casa: ids de eToro en `recommended.csv` (18), `SwingRsi` limita los titulares a `maxPositions`, ADR-0040 (comisión fija), `fase0-verificacion-etoro.md`, README y resultados de fase 2.
- Por qué: cerrar lo «no comprobado» con datos reales de la demo (cierre, límites, costes, BCE, backtest volátil) y anotar lo que sigue pendiente.
- Cómo comprobarlo: `StrategyBoundaryTest` y `Catalog*Test` en verde; leer la sección «Verificación en casa» de `docs/fase0-verificacion-etoro.md`.
