# MALLA_MVP · MALLA_AI_KNOWLEDGE

Conocimiento reutilizable. Índice por ID (R74).

## ÍNDICE
| ID | Tema | Estado | Fecha |
|---|---|---|---|
| SOL-0001 | GATT concurrency bug — bundle_exchange perdido | Activo (fix pendiente Fase 2g) | 2026-12-23 |
| SOL-0002 | Cache UI stale en loadConversation (Fase 2f) | Resuelto | 2026-12-23 |
| LES-0001 | Heredoc bash + paste largo = corrupción | Registrado | 2026-12-24 |

---

## SOL-0001 — GATT concurrency bug en bundle_exchange multi-fragmento
- **Problema:** `bundle_exchange` (871 B, 2 fragmentos de 508) falla Cubot → Xiaomi. Logs: `ACK timeout 3500ms` + `GATT_BUSY (writeCharacteristic=false, framed=512B, writeType=2)`.
- **Root cause:** dos `writeCharacteristic` solapadas en la misma conexión GATT. Android solo permite UNA operación pendiente por conexión. La segunda devuelve `false` → fragmento perdido. El workaround `NO_RESPONSE` (Fase 2a-v4) no rescata cuando `queued=false`.
- **Síntoma derivado:** Xiaomi no completa reensamblado (solo ve fragmento 2/2). Sin ratchet → mensajes de chat en `FALLBACK_QUEUED` ("falta bundle o ratchet"). Zumbidos/typing/read_all sí llegan (1 fragmento pequeño, no compiten).
- **Palomitas ✓✓:** consecuencia del mismo fallo, no bug de UI separado.
- **Decisión (R59):** fix propio. Patrón comunidad: cola FIFO por conexión con Mutex/Channel; cada `writeCharacteristic` espera su `onCharacteristicWrite` antes de lanzar siguiente.
- **Fuentes:** logs device 2026-12-23 19:06-19:22 (XIAOMI.txt, CUBOT.txt).
- **Archivo a tocar:** `BleManager.kt` (ruta por confirmar con find).
- **Estado:** fix pendiente (Fase 2g).

## SOL-0002 — Cache UI stale en MeshChatViewModel.loadConversation (Fase 2f)
- **Problema:** 3 issues UX: mensajes no aparecen al reabrir; borrados siguen visibles; botón borrar parece no borrar.
- **Root cause:** `loadConversation(convId)` línea 103 hacía `if (_conversationId.value == convId) return`. Al reabrir tras delete, `LaunchedEffect(conversationId)` se disparaba pero `refreshMessages` no se llamaba → `_messages` StateFlow con datos viejos.
- **Fix (commit `5c5460ff`, tag `cierre-fase-2f`):** quitar early return; `refreshMessages(convId)` siempre; solo limpiar `_messages`/reinit si `!isSameConv`.
- **Estado:** BUILD SUCCESSFUL, en espera de prueba en device de los 3 escenarios.

## LES-0001 — Heredoc bash + paste largo = riesgo de corrupción
- **Lección:** Heredocs con markdown extenso y varios archivos en un solo bloque (`{ }` wrapper) se corrompen cuando el paste se entrecorta. Bash no parsea y no ejecuta NADA.
- **Solución:** 1 archivo por comando, contenido compacto (~30-40 líneas máx), verificación `tail -5` o `wc -l` al final del mismo comando.
- **Alternativa más robusta (R2):** para archivos >60 líneas usar Python `Path.write_text()`.
- **Aplicado:** Round 1 (UI_UX_MAP.md, 28 líneas) funcionó con este método. Round 1 original con 4 heredocs falló.
