# 0040. Comisión fija por operación: medida en la demo, todavía sin modelar

- **Estado:** Aceptada
- **Fecha:** 2026-12-03
- **Fuente:** verificación en casa en la cuenta demo de eToro ([fase0](../fase0-verificacion-etoro.md), «Verificación en casa»). Corrige un supuesto de la [ADR-0038](0038-costes-de-ejecucion.md); no la sustituye.

## Contexto

La ADR-0038 partía de «eToro cobra 0 de comisión en acciones y ETF reales». La demo dice otra cosa (`/api/v2/trading/info/demo/costs` y
las ejecuciones reales de 10 USD):

- Las acciones (AAPL) y SXR8.DE cobran **1 USD fijo por operación**, compra y venta. EUNL.DE no cobra comisión.
- El *spread* medido es de 0,9 a 2 pb, bastante menor que los 10 pb por defecto.
- Con 10 a 100 USD por posición, 2 USD de ida y vuelta son entre el 2 % y el 20 % del importe: la comisión fija es el coste dominante y
  el modelo actual (`CostModel`, una fracción por lado en puntos básicos) no puede representarla bien, porque depende del importe.

## Decisión

1. **Los valores por defecto de `trading.costs` no cambian** (10 pb de *spread*, 5 de deslizamiento). Siguen siendo más pesimistas que
   lo medido, y lo medido se tomó con Xetra cerrada y en un solo día. No se baja un coste por una observación.
2. **La comisión fija se declara y no se esconde:** hasta que el modelo la incluya, los resultados de arena y backtest con SXR8 o con
   acciones **subestiman el coste** para posiciones pequeñas.
3. **Siguiente paso de código (no hecho aquí):** añadir `fixedFeePerSide` por instrumento al modelo de costes (en la moneda base) y que
   `ExecutionCosts` calcule el coste con el importe de la orden, no solo con una fracción. Mientras no exista, se puede acercar con
   `trading.costs.spread-bps-by-isin` (≈ 200 pb de *spread* para 100 USD por posición), sabiendo que solo vale para ese importe.

## Consecuencias

- Con capital de 100 € por agente, una estrategia que opere acciones o SXR8 con frecuencia pierde mucho en comisiones: conviene
  preferir instrumentos sin comisión fija (EUNL.DE) o rotar poco.
- **Pendiente de verificar:** repetir la medida con el mercado abierto en Xetra, en la cuenta real (solo lectura) y con un instrumento
  en EUR con la cuenta en USD para la comisión de conversión.
