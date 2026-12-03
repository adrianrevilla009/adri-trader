# 0041. Comisión fija por operación en el modelo de costes

- **Estado:** Aceptada
- **Fecha:** 2026-12-03
- **Fuente:** el «siguiente paso de código» de la [ADR-0040](0040-comision-fija-por-operacion.md). Complementa la [ADR-0038](0038-costes-de-ejecucion.md).

## Contexto

En la demo, las acciones y SXR8.DE cobran **1 USD por operación** (EUNL.DE no). Con 10 a 100 USD por posición es el coste
dominante, y una fracción en puntos básicos no puede representarlo porque depende del importe.

## Decisión

1. `ExecutionCosts` tiene `fixedFee(Isin)`, en la moneda base y por ejecución (cero si no se redefine). `CostModel` la calcula con
   una comisión por defecto y un valor por ISIN.
2. **Cómo se cobra**, como se vio en la demo (compra de 10 USD: 11 congelados; cierre: 9 de 10): en una **compra** se paga **encima**
   del importe invertido (el efectivo tiene que cubrir ambos; una compra que no puede pagar la comisión se rechaza); en una **venta**
   sale del **producto**. Cada ejecución parcial paga la suya (pesimista).
3. **Configuración** (`trading.costs`): `fixed-fee` (por defecto **1**) y `fixed-fee-by-isin`. El valor por defecto es el medido
   para acciones y SXR8; para los instrumentos sin comisión (EUNL.DE, `IE00B4L5Y983`) hay que ponerlo a 0 con `fixed-fee-by-isin`.
   Se eligió un defecto pesimista a propósito: con 100 € por agente, subestimar una comisión del 1 % por lado es peor que
   sobreestimarla. En el CLI del backtest, `TRADING_COSTS_FIXED_FEE` (por defecto 1).
4. Los valores de `spread-bps` y `slippage-bps` no cambian (ADR-0040, punto 1).

## No comprobado

- La cifra está en **USD**; con otra moneda base hay que convertirla a mano.
- Que las comisiones sean las mismas con el mercado abierto, en la cuenta real o con otros importes (la medida es de la demo, con Xetra
  cerrada).
- Si eToro cobra la comisión de forma distinta en un cierre parcial.

## Consecuencias

- Los resultados de arena y backtest anteriores no son comparables: con comisión fija las estrategias que rotan mucho salen peor.
- Los agentes con 100 € deberían operar poco o preferir instrumentos sin comisión fija.
