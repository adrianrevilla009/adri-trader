# 0039. Tipos oficiales del BCE para el libro fiscal

- **Estado:** Aceptada
- **Fecha:** 2026-12-03
- **Fuente:** petición explícita de la persona responsable («tiene que ser real; las decisiones de esta importancia deben quedar escritas para poder cambiarlas»). Cierra el pendiente de la [ADR-0035](0035-moneda-base-configurable.md).

## Contexto

El libro de operaciones está en la moneda base (hoy USD, la de la cuenta demo). El libro fiscal ([ADR-0017](0017-fiscalidad.md))
trabaja en euros. Los tipos de Yahoo valen para valorar una posición, no como cifra declarada: no son oficiales ni quedan
fijados. El BCE publica cada día hábil TARGET (sobre las 16:00 de Fráncfort) un tipo de referencia oficial por divisa.

## Decisión

1. **Dos series separadas.** `fx_rate` (Yahoo) valora; `ecb_rate` (V14, BCE) convierte para impuestos. No se mezclan.
2. **El tipo se guarda tal como lo publica el BCE** (unidades de divisa por 1 EUR) y **nunca se sobrescribe**: lo que usó el libro
   fiscal debe seguir siendo comprobable. Se descarga cada día junto con los demás datos (todas las divisas del catálogo más la
   base, salvo el euro). Un fallo es un aviso: el siguiente día rellena el hueco.
3. **Conversión por operación:** importe y comisión de cada ejecución se convierten con el tipo del día de la operación; si no
   hay tipo ese día (fin de semana o festivo) se usa el último publicado, hasta **5 días** antes. Más allá, **el libro fiscal
   falla** (`MissingOfficialRate`): no estima.
4. **Cuenta en euros:** no se convierte nada.

## No comprobado

- La API del BCE (`data-api.ecb.europa.eu`, SDMX CSV) no se ha llamado desde el entorno de desarrollo; el *parser* lee por
  nombre de columna y está probado con una muestra. Verificar la primera descarga real.
- El criterio de la fecha (día de la ejecución en UTC, tipo del propio día o el anterior) y si Hacienda acepta el tipo del BCE
  para este caso: **lo revisa un asesor** (ADR-0017).
- La divisa de la operación puede ser distinta de la de la cuenta (una acción en euros en cuenta USD): hoy se convierte el
  importe de la cuenta, no el de la divisa original.

## Consecuencias

- Cambiar a otra fuente o criterio de fecha es una ADR nueva; las tablas y `OfficialRates` se reutilizan.
- `JdbcTaxTradeSource` recibe la moneda de la cuenta. La salida es `GET /api/agents/{id}/tax/{año}` (JSON); si falta un tipo responde 409 con el motivo.
