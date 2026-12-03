# Fase 0: qué hay que verificar contra la API real de eToro

El cliente `EToroBroker` está construido y probado contra un servidor local, sin clave. Todo lo de esta lista es **no comprobado** y se confirma con la clave demo antes de dar la fase 0 por cerrada. Los puntos están aislados en `EToroConfig.Endpoints` y `EToroBroker`.

## Datos de partida (vienen del brief)

- Cabeceras `x-api-key`, `x-user-key`, `x-request-id` (UUID por petición). Se usa el id interno de la orden como `x-request-id`.
- Órdenes demo: `POST /api/v2/trading/execution/demo/orders`. Órdenes reales: `POST /api/v2/trading/execution/orders`.
- Límites: 60 lecturas y 20 escrituras por minuto y clave; 429 con `Retry-After`.
- Órdenes por importe (`amount`), `leverage` 1, `settlementType` `real`.

## Por verificar

| # | Qué | Dónde está en el código | Si es distinto |
| --- | --- | --- | --- |
| 1 | Forma del cuerpo de la orden (`instrumentId`, `isBuy`, `amount`, `leverage`, `settlementType`, `limitRate`) | `EToroBroker.orderBody` | Cambiar solo ese método |
| 2 | Forma de la respuesta de una orden (`orderId`) | `EToroBroker.submit` | Cambiar el parseo |
| 3 | Ruta y respuesta del coste estimado (what-if) y que informe del tipo de liquidación. **Verificado en parte (2026-11-24, clave real de solo lectura, consulta sin orden):** la ruta real es `POST /api/v2/trading/info/costs` (demo: `/api/v2/trading/info/demo/costs`), cuerpo plano (`action`, `transaction`, `instrumentId`, `settlementType`, `orderType` = `mkt`, `leverage`, `amount`, `orderCurrency` = `usd`) y la respuesta es `costs[]` con `costType`, `value` y `currency`. Para 100 USD de EUNL.DE devolvió `markup` 0, `marketSpread` 0,1 USD y `overnightFee` 0 EUR. **La respuesta NO trae `settlementType`**: el código antiguo (`/api/v2/trading/execution/estimate`, exigía `settlementType` = `real`) habría rechazado todas las órdenes reales. **Corregido en el código** (`EToroBroker.preflight`): primero elegibilidad (`POST /api/v2/trading/info/eligibility`, configuración real en largos, permiso de abrir o cerrar y mínimo) y después, solo en compras, el coste; una venta se salta el coste porque ese endpoint solo admite abrir. Las órdenes de venta con coste estimado y el cuerpo de creación de órdenes siguen sin comprobar | `Endpoints.estimate`, `Endpoints.eligibility`, `EToroBroker.preflight` | Sin esta comprobación no se envían órdenes reales |
| 4 | Ruta y forma de la consulta de una orden y sus estados. **Solo según la documentación, no probado** (no hay órdenes): `GET /api/v2/trading/info/orders:lookup?orderId=` o `?referenceId=` (demo: `/info/demo/orders:lookup`); `status` es un objeto `{id, name, errorCode, errorMessage}` con ids 1 Received, 2 Placed, 3 Filled, 4 Rejected, 5 PartiallyFilled, 6 PendingCancel, 7 Canceled, 8 Expired, 9 CanceledPartiallyFilled, 10 RejectedPartiallyFilled, 11 WaitingForMarket, 12 PendingTriggeredRate. El código usa `/api/v2/trading/execution/orders/{id}` y lee `status` como texto | `Endpoints.orderStatus`, `EToroBroker.state` | Ajustar el mapa de estados |
| 5 | Ruta y forma de cartera y efectivo. **Verificado en parte (2026-11-23, clave real de solo lectura):** ruta `/api/v1/trading/info/{env}/pnl` y saldo en `clientPortfolio.credit`, **en USD**. **No comprobado:** los campos de cada posición (`positions`): el 2026-11-24 la cuenta tenía 0 posiciones y 0 órdenes, así que solo se confirmó `accountCurrencyId` = 1 (USD) y las claves de `clientPortfolio`; y la conversión a EUR | `Endpoints.portfolio`, `EToroBroker.cash`, `EToroBroker.positions` | Ajustar el parseo; decidir la moneda con un ADR |
| 6 | Cancelación de una orden (`DELETE` sobre la ruta de órdenes). **Solo según la documentación, no probado:** `DELETE /api/v2/trading/execution/orders/{orderId}` (demo: `/execution/demo/orders/{orderId}`), `orderId` entero de eToro; un 200 solo confirma que la petición se aceptó, hay que comprobar el estado 7 o 9 con la consulta de la fila 4 | `EToroBroker.cancel` | Ajustar método y ruta |
| 7 | Si la API devuelve un identificador de orden que se pueda enlazar con el id interno cuando se pierde la respuesta | `BrokerRefStore`, `EToroBroker.lookup` | Sin enlace, una respuesta perdida detiene la operativa (comportamiento seguro) |
| 8 | Que verificar la cuenta y generar la clave demo no exijan depósito | cuenta | Si falla, revisar ADR-0006 |
| 9 | Que la API real esté habilitada para minoristas españoles | cuenta | Si falla, revisar ADR-0006 |
| 10 | Qué ETFs del universo salen como instrumentos reales (no CFD) y su id de instrumento. **Verificado en parte (2026-11-24, solo lectura):** búsqueda `GET /api/v2/market-data/instruments/search?query=<símbolo>` encuentra, con `type=ETF` y `exchangeId` 38 (símbolos `.DE`), EUNL.DE (id 15348, iShares Core MSCI World), SXR8.DE (id 3275, iShares Core S&P 500) e IS3N.DE (id 2914, iShares Core MSCI EM IMI). EUNK no apareció. **Real frente a CFD verificado** con `POST /api/v2/trading/info/eligibility` (solo consulta, clave real de solo lectura): los tres solo tienen configuración `settlementType` = `real` (largos), sin CFD, sin W-8BEN y con `allowOpenPosition` = true. Cotizan en tiempo real (`GET /api/v2/market-data/rates`, `quoteType` = `realtime`). **No comprobado:** la correspondencia con los ISIN (ningún endpoint leído trae ISIN; solo el nombre coincide) y la moneda de cotización | `config/universe.yml`, tabla `instrument` | Reducir el universo |
| 11 | Mínimo por orden (~10 $) y que acepte órdenes en euros. **Verificado en parte (2026-11-24, `POST /api/v2/trading/info/eligibility`, solo consulta):** `minPositionExposure` = 10 **USD** para EUNL.DE, SXR8.DE e IS3N.DE; admiten fracciones (`unitsQuantityType` = `fractional`, `allowedOrderQuantityType` = `all`). La documentación dice que `orderCurrency` y `currency` solo admiten USD, así que **no se pueden dar órdenes en euros**: el mínimo de `RiskConfig.minOrderEur` hay que convertirlo desde USD (decisión de moneda pendiente) | `RiskConfig.minOrderEur` | Ajustar universo y topes (ADR-0007) |
| 12 | Que las órdenes en real se comporten como en demo | primera orden real mínima | Ver ADR-0004 |
| 13 | Profundidad de las velas históricas. **Verificado (2026-11-24, solo lectura):** `GET /api/v1/market-data/instruments/{id}/history/candles/asc/OneDay/1000` devolvió 176 velas diarias para EUNL.DE (de 2026-03-18 a 2026-11-24), no 1000. La API no tiene parámetro de fechas, solo la cantidad. No se ha comprobado por qué son solo 176 | fase 1 | **Las velas de eToro no cubren los ≥10 años** del criterio de salida de la fase 1: usar fuente externa (ADR-0005) |

## Cómo se cierra

1. Poner la clave demo en `.env` (nunca en el repositorio ni en el chat).
2. Ejecutar un programa de prueba que lea catálogo y cartera, coloque y cierre una orden demo y guarde el resultado en PostgreSQL.
3. Por cada fila, marcar aquí «verificado» con la fecha, o corregir el código y los tests del servidor simulado.

## Verificado con la clave demo (2026-11-26)

Primera orden demo de verdad: compra de 10 USD de EUNL.DE (id 15348) y cierre posterior. Fue la única orden; no se tocó la cuenta real. El saldo demo volvió a 100000 y la cartera quedó vacía.

| Qué | Resultado | Diferencia con el código actual |
| --- | --- | --- |
| Fila 8 | La clave demo se generó sin depósito (en esta cuenta) | Ninguna |
| Fila 5 | `GET /api/v1/trading/info/demo/pnl` funciona en demo: `credit` 100000, `positions` y `orders` vacíos | Ninguna |
| Fila 1 (cuerpo de la orden) | `POST /api/v2/trading/execution/demo/orders` rechaza el cuerpo antiguo (`isBuy`): 400 «Transaction must be a valid transaction type». **Cuerpo que funciona:** `action` `open`, `transaction` `buy`, `instrumentId`, `settlementType` `real`, `orderType` `mkt`, `leverage` 1, `amount`, `orderCurrency` `usd` | **`EToroBroker.orderBody` está mal** y hay que cambiarlo |
| Fila 2 (respuesta) | `{"token", "orderId" (entero), "referenceId" (UUID)}` | El código lee `orderId` con `asText`; funciona, pero conviene guardar también `referenceId` |
| Fila 4 (consulta) | `GET /api/v2/trading/info/demo/orders:lookup?orderId=` funciona: `status` `{id:3, name:"Filled"}`, `positionExecutions[].positionId`, precio medio y coste total 0 | El código usa `/api/v2/trading/execution/orders/{id}` y lee `status` como texto: hay que cambiarlo |
| Elegibilidad en demo | La ruta real da 403 con clave demo; en demo es `POST /api/v2/trading/info/demo/eligibility` (los 3 ETF: real, largo, 1x, mínimo 10 USD) | Solo importa si se quiere preflight en demo (hoy solo corre en real) |
| Cierre de una posición | `POST /api/v1/trading/execution/demo/market-close-orders/positions/{positionId}` con cuerpo `{"InstrumentId": <id>}` (sin él: 400 «instrument id does not exist»). Respuesta `orderForClose.orderID`. La posición se cerró al instante | **El código no sabe cerrar por `positionId`.** Hay que guardar el `positionId` al abrir y añadir este cierre |
| Consulta de la orden de cierre | `orders:lookup` con el `orderID` de cierre da 404 «Order category not found» | Sin resolver: falta una ruta para el estado de los cierres |

Sigue sin comprobar: cancelación de órdenes (fila 6), enlace de una respuesta perdida (fila 7), órdenes en real (fila 12), compra en EUR y venta con coste.

### Corregido en el código el 2026-11-26

`EToroBroker` y `EToroConfig` ya usan lo verificado arriba: cuerpo de compra con `transaction`, venta como cierre por `positionId` (entera o por unidades), estado por `orders:lookup` y por `close-orders`, y la cartera con los nombres reales (`instrumentID`, `positionID`). Un 404 justo después de crear una orden se trata como «enviada, pendiente» (eToro tarda un instante en listarla; la cartera también tarda). Cada orden tiene un tope (`maxOrderAmount`) y las órdenes limitadas se rechazan porque su cuerpo no está verificado.

Prueba repetible contra la demo (tope 10, solo modo DEMO, se omite si no se pide): `ETORO_LIVE_DEMO=1 mvn -pl trading-broker-etoro -am test -Dtest=EToroDemoLiveTest`. Compra 10 USD de EUNL.DE, espera la posición y la cierra.

### Cancelación e instrumentos (2026-11-27, demo, solo consultas y una orden pendiente de 10 USD)

| Qué | Resultado |
| --- | --- |
| Fila 6 (cancelación) | **Verificada en demo.** `DELETE /api/v2/trading/execution/demo/orders/{orderId}` → 200 `{"orderId":…,"referenceId":""}`. La orden pasó de estado 12 (`PendingTriggeredRate`) a 7 (`Canceled`). Es la ruta que ya usa `EToroBroker.cancel` |
| Órdenes pendientes | Con el mercado abierto una orden de mercado se ejecuta al instante. Se obtuvo una orden pendiente con `orderType` `mit` y `triggerRate` (por debajo del precio). `lmt` y `limit` dan 400 («Error converting value»); `limitRate` con `mit` da 400 («LimitRate can only be provided for LimitIOC orders»). El cuerpo de las órdenes límite sigue sin verificar y el código las rechaza |
| Estados vistos | 1 y 3 (compra y cierre), 12 y 7 (orden pendiente y cancelada). El resto sigue solo en la documentación |
| Fila 10 (universo) | La clave demo no puede usar `/api/v2/market-data/instruments/search` (403), pero `GET /api/v1/market-data/instruments?instrumentIds=` funciona. Los nombres coinciden: 15348 «iShares Core MSCI World UCITS ETF USD (Acc)» (EUNL.DE), 3275 «iShares Core S&P 500 UCITS ETF» (SXR8.DE), 2914 «iShares Core MSCI EM IMI UCITS ETF» (IS3N.DE). **eToro no devuelve el ISIN**, así que la correspondencia ISIN–id se apoya en símbolo y nombre |
| EUNK.DE (IE00B4K48X80) | `GET /api/v1/market-data/search?internalSymbolFull=EUNK.DE` devuelve 0 resultados: **no hay instrumento en eToro con ese símbolo**. Para operar en eToro el universo se queda en 3 ETF; EUNK solo sirve para el histórico |

### Verificación en casa (2026-12-03, solo demo, con Xetra cerrada y Wall Street abierta)

Todo con la clave demo, importes de 10 USD como máximo (una prueba de 100 USD solo consultó costes, sin orden). El saldo demo bajó de
100000,01 a 99994,01 USD: son las comisiones de las compras y ventas de prueba (ver costes).

| Qué | Resultado |
| --- | --- |
| `EToroDemoLiveTest` (compra y cierre de EUNL.DE) | **Falló a las 20:20 (Berlín): no se ejecutó en 20 s.** Con Xetra cerrada la orden de mercado queda pendiente (`statusID` 11 en `ordersForOpen`). Se canceló con `DELETE /api/v2/trading/execution/demo/orders/{id}` y desapareció de la cartera. **La prueba solo es válida con el mercado del ETF abierto** (09:00–17:30 Berlín) |
| Estado de una orden de cierre (punto 1) | **Resuelto.** `GET /api/v1/trading/info/demo/close-orders/{orderId}` → `statusID` 3 (ejecutada), `proceeds`, `positions[]` con `rate`, `units` y `amount`. `orders:lookup` sigue dando 404 «Order category … not found» para ids de cierre. `EToroBroker` ya usa esa ruta (se verificó con una acción de EE. UU., porque Xetra estaba cerrada); falta repetirlo con un ETF de Xetra con el mercado abierto |
| `referenceId` (punto 2) | La respuesta de creación trae `token`, `orderId` y `referenceId`, y **`referenceId` es exactamente el `x-request-id` que enviamos** (que ya es el id interno de la orden). Consultar por él (`orders:lookup?referenceId=`) da 404 «No external operation was found for referenceId», incluso con una orden recién ejecutada: **no sirve (de momento) para enlazar una respuesta perdida**. Para eso hay que comparar con la cartera y las órdenes pendientes |
| Orden límite (punto 3) | Cuerpo aceptado: el de mercado con `orderType` `LimitIOC` (no distingue mayúsculas) y `limitRate`. Con el mercado cerrado se rechaza: estado 4 `Rejected`, `errorCode` 2039 «Limit (IOC) orders are not allowed while the market is closed». **Con el mercado abierto el límite NO se respeta:** compra de AAPL con `limitRate` 100 (precio 346) se ejecutó a 346,06. Conclusión: **no activar las órdenes límite**; el código sigue rechazándolas antes de enviar |
| Órdenes rechazadas en la cartera | Las órdenes rechazadas (2039) siguen apareciendo en `ordersForOpen` con `statusID` 1 aunque `orders:lookup` dice `Rejected` (dos de ellas seguían ahí unos minutos después; una cancelación respondió 200 y no las quitó). El bot no debe fiarse de `ordersForOpen` para contar órdenes abiertas sin cruzarlas con `orders:lookup` |
| Tipo de liquidación | En una orden rechazada de EUNL.DE, `orders:lookup` informó `settlementType` `CFD` aunque se pidió `real`. No se sabe si es un efecto de rechazo con el mercado cerrado; las ejecuciones de AAPL informaron `REAL`. Sin resolver |

**Costes medidos** (`POST /api/v2/trading/info/demo/costs`, `amount` en USD; comisión por lado, mismo valor en compra y venta salvo que se diga):

| Instrumento | Importe | `transactionFee` | `marketSpread` | `markup` |
| --- | --- | --- | --- | --- |
| EUNL.DE (ETF) | 100 / 1000 | 0 | 0,02 / 0,16 USD (≈ 2 y 1,6 pb) | 0 |
| SXR8.DE (ETF) | 100 / 1000 | **1 USD** | 0,02 / 0,2 USD | 0 |
| AAPL (acción) | 10 / 100 / 1000 / 5000 | **1 USD** | 0 / 0 / 0,09 / 0,43 USD (≈ 0,9 pb) | 0 |

- **Comisión fija de 1 USD por operación** en SXR8.DE y en las acciones (EUNL.DE no la tiene). Se vio también en las ejecuciones reales de la demo: compra de 10 USD de AAPL con `totalCosts` 1 y `frozenAmount` 11; cierre con `proceeds` 9 (10 invertidos). Ida y vuelta: 2 USD. Con 10–100 USD por posición es entre el 2 % y el 20 % del importe: **domina sobre el *spread***. La ADR-0038 decía «0 de comisión en acciones y ETF»: eso es falso para estos instrumentos (ver [ADR-0040](adr/0040-comision-fija-por-operacion.md)).
- El *spread* medido hoy (0,9–2 pb) es mucho menor que los 10 pb de la ADR-0038 (una sola consulta del 2026-11-24: 0,1 USD por 100). Con Xetra cerrada el dato de los ETF puede ser el último cotizado: repetir con el mercado abierto.
- Comisión de conversión de moneda: **no comprobada**. La estimación da `markup` 0, pero las ejecuciones se hicieron en USD; falta una operación real en un instrumento en EUR con la cuenta en USD y mirar `fees` del `openingData`.

**Ids de eToro** (búsqueda `GET /api/v1/market-data/search?internalSymbolFull=` con comprobación de nombre y bolsa; eToro no devuelve ISIN): 18 ids nuevos en `recommended.csv` (21 de 25 con id). **No existen en eToro** EUNK.DE, SXRV.DE, QDVG.DE ni QDVF.DE (se recorrieron los 13 448 instrumentos y no hay ETF con ese símbolo ni con ese nombre; solo hay iShares NASDAQ 100 EUR Hedged (NQSE.DE), que es otro ISIN, y no se ha sustituido). SAP.DE y SIE.DE cotizan en eToro en FRA (Fráncfort), no en Xetra; ASML se toma de Euronext Ámsterdam (`ASML.NV`, id 4509), no de la cotización de Nasdaq (id 4244, en USD). Los ISIN siguen sin verificar.

**Tipos del BCE:** la ingesta real (`yahoo`, `TRADING_CURRENCY_BASE=USD`) descargó 4590 días de USD y de DKK (9180 filas en `ecb_rate`, última 2026-12-03). El formato del CSV actual funciona; no hubo que tocar `EcbFxSource`.

**Dividendos:** Yahoo identificó 82 eventos (`dividend_event`). Para compararlos con lo que muestra eToro hace falta una posición que haya cobrado un dividendo: no hay ninguna en la demo, así que sigue **no comprobado**.

**Telegram y mando por chat:** no probado. El sistema impidió provocar una alerta reiniciando el bot con un token de API temporal, y no se envió nada a Telegram por otra vía. Ver el README, sección pendiente.
