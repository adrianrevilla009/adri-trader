# 0035. Moneda base configurable: la de la cuenta del bróker, con precios convertidos al leer

- **Estado:** Aceptada
- **Fecha:** 2026-12-03
- **Fuente:** decisión del titular (universo multiactivo, [ADR-0034](0034-universo-multiactivo-configurable.md)); precisa el punto 4 de
  esa ADR. Los hechos de la cuenta de eToro están en [moneda-y-conversion.md](../moneda-y-conversion.md).

## Contexto

La ADR-0034 propuso EUR como moneda base. Pero el bróker toma y devuelve importes en la moneda de **su cuenta**, y la cuenta demo
de eToro es USD (verificado: `clientPortfolio.credit` en USD, mínimo por orden 10 USD, precio medio de una compra = importe /
unidades en la moneda de la cuenta). Si el capital está en EUR y el bróker en USD, cada orden y cada reconciliación mezcla monedas.
Hasta ahora el bot trataba 1 USD = 1 EUR; con acciones de EE. UU., Europa y otros países eso deja de ser aceptable.

## Decisión

1. **Una moneda base, configurable:** `trading.currency.base` (por defecto `USD`, la de la cuenta demo verificada). Capital de los
   agentes, mínimo y máximo por orden, reglas de riesgo, valoración, métricas y precios que ven las estrategias están en esa moneda.
   Con una cuenta real en euros se pone `EUR` (y el mínimo de eToro, 10 USD, se pasa a euros en `trading.etoro.min-order-amount`).
2. **Los precios se guardan en la moneda de cada instrumento** (como llegan) y **se convierten al leer** la serie limpia
   (`ConvertingBarRepository`), con el tipo de cambio del mismo día; si ese día no hay tipo, el último anterior. Una barra sin
   ningún tipo anterior se descarta (el agente ve menos datos, nunca un precio inventado).
3. **Tipos de cambio diarios** en la tabla `fx_rate` (par `from → to`: cuántas unidades de `to` compra una de `from`). Se descargan
   de Yahoo con el símbolo `<DE><A>=X` (por ejemplo `EURUSD=X`), un par por cada moneda del catálogo distinta de la base, antes de
   la ingesta de precios. Un par que no carga es una alerta crítica.
4. **Efecto cambiario real:** una acción en EUR vista desde una base USD sube o baja con el cambio, igual que en la cuenta real. Es
   deliberado: el backtest y la arena miden lo que ganaría de verdad el titular.
5. Lo que **no** hace: las comisiones de conversión de eToro (0,75 % u otras) no entran todavía en el modelo de costes y los
   tipos de Yahoo no son oficiales (no sirven para declarar impuestos; el libro fiscal pide el tipo del BCE, pendiente).

## Consecuencias

- Una sola moneda dentro del bot: reconciliación, `AgentBudgetBroker` y `OrderPlanner` no cambian.
- Cambiar la moneda base cambia el significado de todos los importes guardados: solo se hace con la base de datos vacía o
  reiniciando los agentes. El arranque no lo detecta todavía.
- Con la fuente `csv` no hay tipos de cambio: solo se pueden usar instrumentos en la moneda base.
- Sigue sin comprobarse en eToro cómo se convierte una compra de un instrumento en otra moneda (comisión y tipo aplicado).
