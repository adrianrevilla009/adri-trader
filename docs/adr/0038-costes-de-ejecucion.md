# 0038. Costes de ejecución: un solo modelo configurable, anclado a lo medido en eToro

- **Estado:** Aceptada
- **Fecha:** 2026-12-03
- **Fuente:** petición explícita de la persona responsable («tiene que ser real, hay que adaptarse a la realidad, y la decisión debe quedar escrita para poder cambiarla»). Complementa la [ADR-0004](0004-ejecucion.md).

## Contexto

La arena y el backtest usaban costes distintos y escritos en el código (arena: 5 pb de *spread* y 2 de deslizamiento; backtest:
10 y 5), sin base real. eToro cobra 0 de comisión en acciones y ETF reales, pero hay *spread* de mercado y, si el instrumento
cotiza en una moneda distinta de la de la cuenta, una comisión de conversión.

**Lo único medido** (2026-11-24, `POST /api/v2/trading/info/costs`, consulta sin orden, ver
[fase0](../fase0-verificacion-etoro.md)): 100 USD de EUNL.DE → `markup` 0, `marketSpread` 0,1 USD, `overnightFee` 0 EUR. Es una
observación de un solo ETF; no se sabe si el *spread* devuelto es por lado o ida y vuelta, ni cómo se comporta en acciones o
instrumentos poco líquidos.

## Decisión

1. **Un solo modelo para arena y backtest**, configurable (`trading.costs.*`, en puntos básicos): `spread-bps` (por defecto 10,
   la única medida), `slippage-bps` (5, supuesto propio), `conversion-bps` (0) y `spread-bps-by-isin` (por instrumento). El
   coste por lado es medio *spread* + deslizamiento + conversión.
2. **La comisión de conversión** se aplica solo a los instrumentos que cotizan en una moneda distinta de la base
   ([ADR-0035](0035-moneda-base-configurable.md)). Por defecto 0, porque la de la cuenta del usuario **no está verificada**
   (eToro documenta 0,75 % entre cuenta EUR y USD). Debe fijarse con la cifra real antes de comparar estrategias con acciones
   extranjeras.
3. Un valor por defecto no verificado **no se presenta como real**: el informe del backtest imprime los costes usados.
4. El CLI del backtest lee `TRADING_COSTS_SPREAD_BPS` y `TRADING_COSTS_SLIPPAGE_BPS`; no conoce la moneda de cada instrumento,
   así que no aplica conversión.

## Consecuencias

- Cambiar los costes es cambiar una variable, no el código; esta ADR sigue siendo la referencia de por qué 10 y 5.
- Los resultados de arena y backtest anteriores (con 5/2 y 10/5) no son comparables con los nuevos.
- **Pendiente de verificar en casa:** medir el coste real de varias operaciones (compra y cierre, ETF y acción, con y sin
  conversión) en la demo y la cuenta real, y ajustar. La ruta de coste de venta sigue sin comprobar.
