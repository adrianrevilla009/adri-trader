# 0034. Universo multiactivo y configurable: acciones y ETFs de cualquier mercado

- **Estado:** Aceptada. El punto 4 (moneda base EUR) queda precisado por [ADR-0035](0035-moneda-base-configurable.md): la moneda base es configurable y por defecto la de la cuenta del bróker (USD).
- **Fecha:** 2026-12-03
- **Fuente:** decisión del titular («invertir en todos los sectores y mercados, con ETFs y acciones, para tener el máximo éxito
  posible»; «el mercado será el recomendado y configurable»). Sustituye a [ADR-0001](0001-universo-v1.md) y amplía
  [ADR-0030](0030-agentes-dinamicos-api-ui.md).

## Contexto

La ADR-0001 limitaba la v1 a ETFs UCITS de acumulación en euros en Xetra. El motivo era evitar divisas, dividendos y el sesgo de
supervivencia. El resultado fue un universo de índices amplios y de largo plazo, en el que ninguna estrategia activa bate al
benchmark ([resultado preliminar](../resultados-fase2-preliminar.md)). El titular quiere buscar estrategias que funcionen sobre
activos más volátiles (acciones de cualquier sector y ETFs sectoriales o temáticos) y replicarlas después con dinero real.

Hechos que condicionan el diseño:

- La cuenta de eToro opera en **USD** (verificado en demo: `clientPortfolio.credit` en USD; ver
  [moneda-y-conversion.md](../moneda-y-conversion.md)). El mínimo por orden es 10 USD.
- Los ETFs domiciliados en EE. UU. (SPY, QQQ...) siguen bloqueados para minoristas del EEE (PRIIPs). Las **acciones** de EE. UU.
  no tienen esa restricción.
- Yahoo ([ADR-0029](0029-yahoo-fuente-historico.md)) tiene histórico diario de acciones y ETFs de las bolsas principales.
- Los agentes ya guardan su propio universo en la base de datos ([ADR-0030](0030-agentes-dinamicos-api-ui.md)).

## Decisión

1. **El universo es un dato, no configuración.** Un catálogo de instrumentos en la base de datos (tabla `instrument`) que se
   gestiona por la API y la pantalla, como los agentes. Cada instrumento tiene: ISIN, bolsa, divisa de cotización, tipo
   (`ETF` o `STOCK`), sector o tema (texto libre), ticker de Yahoo, id de eToro y si está activo. Las variables
   `TRADING_INGESTION_ISINS`, `TRADING_INGESTION_YAHOO_TICKERS` y `TRADING_ETORO_INSTRUMENTS` quedan solo como semilla inicial.
2. **La identidad sigue siendo ISIN + bolsa.** Las acciones también tienen ISIN; eToro no lo devuelve, así que el enlace con
   eToro es el id de instrumento guardado en el catálogo.
3. **Cada agente elige su universo** dentro del catálogo (cualquier mezcla de mercados, sectores y tipos). El riesgo sigue
   teniendo la última palabra (peso máximo por activo, exposición, pérdida diaria, drawdown).
4. **Moneda base EUR, precios en su moneda.** Las barras se guardan en la divisa de cotización. Las estrategias deciden con
   precios en su moneda (las señales son rendimientos y no dependen de la divisa). El capital, la valoración, el riesgo, las
   métricas y el libro fiscal se expresan en EUR, con el tipo de cambio diario oficial del BCE (tabla `fx_rate`). Las órdenes a
   eToro se envían en la moneda de la cuenta (USD), convirtiendo con ese mismo tipo.
5. **Calendario por bolsa.** Cada bolsa tiene su calendario (`XETRA` ya existe; se añade `US` para NYSE y Nasdaq). La validación
   de datos usa el calendario de la bolsa del instrumento.
6. **Una decisión al día, después del último cierre.** El ciclo diario pasa a ejecutarse tras el cierre de EE. UU. (22:30
   Berlín); cada instrumento usa su última barra cerrada.
7. **Universo recomendado por defecto** (ver «Universo recomendado» abajo): acciones grandes y líquidas de EE. UU. y Europa de
   varios sectores y ETFs UCITS sectoriales, todos marcados como **sin verificar** hasta comprobar su id en eToro.

## Universo recomendado (semilla, sin verificar contra eToro)

Criterios: líquidos, con 10 años o más de histórico en Yahoo, de sectores distintos y negociables en eToro como activo real.
La lista es una propuesta editable desde la pantalla; la decide el titular.

| Tipo | Ejemplos |
| --- | --- |
| Acciones EE. UU. | Tecnología y semiconductores (NVDA, AMD, MSFT, AAPL), consumo (AMZN, TSLA), salud (LLY, UNH), financiero (JPM), energía (XOM) |
| Acciones Europa | ASML, SAP, LVMH, Novo Nordisk, Siemens |
| ETFs UCITS sectoriales/temáticos | Nasdaq-100, semiconductores, salud, energía, emergentes, oro |
| Benchmark | MSCI World (EUNL), como hasta ahora |

## Consecuencias

- **Sesgo de supervivencia:** elegir hoy acciones grandes favorece el pasado. Los resultados del backtest con acciones se marcan
  con ese aviso y el criterio de la fase 2 se aplica igual (70 % de ventanas frente al benchmark, holdout sin abrir).
- **Divisas:** hay riesgo de cambio y coste de conversión en eToro (no comprobado). El modelo de costes lo incluye como parámetro.
- **Dividendos:** las acciones reparten dividendos en efectivo. El backtest usa precios ajustados; el libro registra los
  dividendos que comunique el bróker (pendiente de verificar cómo los informa la API).
- **Fiscalidad:** cada operación se convierte a EUR con el tipo del día de la operación (FIFO en EUR). No es asesoramiento.
- **Más trabajo antes de encender:** catálogo y API, tipos de cambio, calendario de EE. UU., horario del ciclo y estrategias
  para activos volátiles. Se hace en PRs separados; ver la lista «Pendiente en el código» del README.
