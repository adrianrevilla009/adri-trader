# 0036. Agentes con varias bolsas: un día sin barra de algún instrumento no se opera

- **Estado:** Aceptada
- **Fecha:** 2026-12-03
- **Fuente:** pregunta abierta de la [ADR-0034](0034-universo-multiactivo-configurable.md) (universo con varias bolsas).

## Contexto

Con el catálogo multiactivo un agente puede mezclar instrumentos de EE. UU., Xetra, Euronext o Copenhague. Cada bolsa tiene sus
festivos, así que algunos días un instrumento no tiene barra (cerrada) y los demás sí. Hoy `TradingDayService` y
`ArenaDayService` exigen que **todos** los instrumentos del universo tengan la barra del día; si falta una, el agente no opera ese
día y se avisa.

Alternativas valoradas:

1. **Arrastrar el último precio** del instrumento cerrado. Las estrategias y el riesgo verían un precio de un día anterior como si
   fuera de hoy (y un volumen de cero o repetido), y las series dejarían de ser «barras reales»: lo contrario de la regla de datos
   del proyecto (no se inventa un precio).
2. **Dejar fuera ese instrumento ese día.** El agente operaría con un universo distinto cada día, la cartera objetivo cambiaría por
   un festivo ajeno y sería difícil de explicar y de reproducir en el backtest.
3. **No operar ese día (actual).** Es conservador y reproducible: el backtest y la arena aplican la misma regla.

## Decisión

Se mantiene la opción 3: **si algún instrumento del universo no tiene barra del día, el agente no opera ese día**. Es un día
perdido, no un error: no se reintenta y no apaga el agente.

- Coste esperado: unos 9 a 12 festivos al año por bolsa; con dos mercados, 15 a 20 días sin operar. Aceptable con decisión diaria
  y un capital de 100 €.
- Las posiciones abiertas se quedan como están ese día (no se compra ni se vende). Una posición con *stop* en el bróker sigue
  protegida por el bróker; el bot no emite stops propios todavía.
- Quien quiera operar todos los días puede **repartir las bolsas en agentes distintos** (un agente de EE. UU., otro europeo); la
  cuenta es la misma y el riesgo se mide sobre toda la cuenta.

## Consecuencias

- Sin cambios de código: ya es el comportamiento. Queda anotado para que no se «arregle» sin una decisión nueva.
- Revisar esta ADR si, con datos reales de la demo, los días perdidos pesan más que el riesgo de operar con precios no actuales.
- El aviso de «sin datos» se emite también en los festivos esperados; distinguirlos con el calendario de la bolsa para no generar
  ruido queda como mejora (README, «Pendiente en el código»).
