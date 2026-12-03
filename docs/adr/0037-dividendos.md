# 0037. Dividendos: identificar el evento y devengar por agente (estimación hasta verificar eToro)

- **Estado:** Aceptada
- **Fecha:** 2026-12-03
- **Fuente:** petición explícita de la persona responsable («añade la identificación de dividendos; es una decisión de peso y debe quedar escrita para poder cambiarla»).

## Contexto

Con acciones en el catálogo ([ADR-0034](0034-universo-multiactivo-configurable.md)) hay dividendos en efectivo. Los ETF de
acumulación no los pagan; los de distribución y las acciones sí. Sin registrarlos, el libro infravalora la rentabilidad y el
libro fiscal no tiene de dónde sacar el rendimiento del capital mobiliario.

Dos hechos condicionan la decisión:

- Las barras guardadas son el cierre **sin ajustar** de Yahoo (`quote.close`). En la fecha ex-dividendo el precio cae por el
  importe; un backtest con esas barras **no incluye** los dividendos (la rentabilidad de las acciones que reparten sale
  infravalorada). El texto de la ADR-0034 habla de precios ajustados: es incorrecto y esta ADR lo corrige.
- No está **verificado** cómo informa eToro (cuenta demo o real) del dividendo cobrado: importe, fecha de pago ni retención.

## Decisión

1. **Identificar** los dividendos con la fuente de datos (Yahoo, `events=div`): se guardan como eventos de mercado
   (`dividend_event`: instrumento, fecha ex-dividendo, importe por acción, fuente). Una carga diaria descarga el historial
   completo y solo inserta los nuevos (idempotente). Un fallo es un aviso, no detiene nada.
2. **Devengar por agente** (`dividend_accrual`): para cada evento de los últimos 45 días (configurable en código por ahora) se
   calcula, por agente, las unidades que tenía **antes** de la fecha ex-dividendo (compras menos ventas, según los *fills*) y se
   anota `unidades × importe por acción` **bruto, en la moneda del instrumento**. Es una anotación única por
   (agente, instrumento, fecha ex) y de solo inserción (corrección = anotación compensatoria).
3. Todo devengo nace con estado **ESTIMATE**. Pasará a **CONFIRMED** solo cuando se compruebe contra lo que eToro abona de
   verdad. Hasta entonces **no se mueve el efectivo del libro** ni se usa para la fiscalidad: es información, no contabilidad.
4. **No comprobado** (queda como pendiente): retención en origen y su importe, fecha real de abono, tratamiento de dividendos en
   especie o scrip, instrumentos distintos de los de Yahoo, y el equivalente en CFD (eToro ajusta los CFD de forma distinta a la
   acción real).

## Consecuencias

- Se puede ver, con fecha y evidencia, qué dividendos habría cobrado cada agente.
- Un dato erróneo de Yahoo produce una estimación errónea, no un movimiento de dinero.
- Cambiar esta decisión (por ejemplo, abonar al efectivo o usar la fuente de eToro) es una ADR nueva que sustituya a esta; las
  tablas y el puerto `DividendHoldings` se reutilizan.
- Backtest: sigue sin dividendos (cierre sin ajustar). Revisar antes de comparar acciones que reparten con el benchmark.
