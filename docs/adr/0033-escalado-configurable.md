# 0033. Escalado del capital configurable: pasos y límites

- **Estado:** Aceptada
- **Fecha:** 2026-11-28
- **Fuente:** decisión del titular («el escalado tiene que poder ser configurable, tanto los pasos como los límites»); desarrolla
  [ADR-0008](0008-escalado.md) y [ADR-0030](0030-agentes-dinamicos-api-ui.md)

## Contexto

La ADR-0008 fija la regla (como máximo duplicar cada 3 meses, tope fijado por el usuario) pero el código solo guardaba los
pasos de escalado como datos: nada imponía el ritmo ni el tope, y nada subía de paso. «Confirma una persona» no tenía botón.

## Decisión

- **Pasos, por agente** (ya existían): `afterDays` y `capital`, editables por API y pantalla y auditados.
- **Límites, por configuración** (`trading.scaling.*`, variables `TRADING_SCALING_*`, valores por defecto = ADR-0008):
  | Límite | Variable | Defecto | Efecto |
  | --- | --- | --- | --- |
  | Tope de capital por agente | `TRADING_SCALING_MAX_CAPITAL` | 1000 | Ningún capital, inicial, de paso o editado, lo supera |
  | Salto máximo | `TRADING_SCALING_MAX_GROWTH_FACTOR` | 2 | Cada paso, y cada subida a mano, multiplica como mucho por esto |
  | Separación mínima | `TRADING_SCALING_MIN_DAYS_BETWEEN_STEPS` | 90 | El primer paso va ≥ N días tras el inicio y cada siguiente ≥ N días tras el anterior |
- **El servidor lo impone siempre** (`ScalingPolicy` en el dominio, dentro de `CapitalPolicy`): al crear, al editar y al
  confirmar. Bajar el capital siempre se puede. La pantalla solo muestra los límites (`GET /api/limits`).
- **Confirmar un paso:** `POST /api/agents/{id}/escalate`. Lo pide una persona (en la pantalla: «Subir de paso», con
  confirmación). El servidor comprueba que han pasado los días del paso **desde que el agente se guardó por primera vez**
  (`agent.created_at`) y, si no, responde 409 con el motivo. Sube al siguiente paso, descarta los ya alcanzados y deja una fila
  de auditoría. Nada escala solo.
- **Lo ya guardado siempre se carga:** `JdbcAgentStore` lee con los límites de escalado desactivados, para que apretar un
  límite no deje un agente ilegible. Los límites se aplican a lo que se escribe.
- **Los límites no se cambian desde la API.** Quien tenga el token podría subir su propio techo; por eso viven en la
  configuración del servidor (reinicio). Si se quiere editarlos en caliente, debería pasar por el mismo MFA que PROD.

## Consecuencias

- Un agente nuevo con pasos de 30 días ya no se acepta con los valores por defecto: para practicar en demo, baja
  `TRADING_SCALING_MIN_DAYS_BETWEEN_STEPS`.
- **Límite conocido:** subir el capital «a mano» (editar) está acotado por el salto máximo y el tope, pero no por el tiempo:
  dos ediciones seguidas pueden duplicar dos veces. La separación en días solo se exige a los pasos. Para dinero real conviene
  que subir el capital sea solo por pasos (decisión pendiente del titular; entonces la edición solo podría bajarlo).
- **El tope por defecto (1000 €) es provisional:** la ADR-0008 exige que lo fije el titular antes de la fase 5.
- **No verificado:** el comportamiento con una base de datos con agentes antiguos en un despliegue real.
