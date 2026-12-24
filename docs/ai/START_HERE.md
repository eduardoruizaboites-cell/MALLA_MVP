# MALLA_MVP · START_HERE

Menú central (R76). Punto de entrada de cada sesión.

## MENÚ
- `docs/ai/MASTER_POLICY.md` — Reglas R73-R84 + ROL 22 (v7). Migración v4/v5/v6 pendiente.
- `docs/ai/MALLA_AI_KNOWLEDGE.md` — SOL/ADR/PAT/LES.
- `docs/ai/UI_UX_MAP.md` — Censo UI (pendiente censo completo R79-R80).
- `PROJECT_STATUS.md` — Bitácora append-only (475 KB). Buscar, no leer completo (R75).

## ESTADO (verificado 2026-12-24)
- Branch: `feature/multi-select-reimpl`
- HEAD: `5c5460ff` — fix(ui): Fase 2f - refreshMessages siempre en loadConversation
- Tag último: `cierre-fase-2f`
- Build último: `:app:assembleDebug` BUILD SUCCESSFUL
- Working tree: clean

## TAREA ACTUAL — Fase 2g (P0 bloqueante)
Root cause (logs device 2026-12-23 19:06-19:22):
- `bundle_exchange` multi-fragmento (871 B, 2×508) falla Cubot → Xiaomi con `ACK timeout 3500ms` + `GATT_BUSY (writeCharacteristic=false)`.
- Workaround `NO_RESPONSE` no rescata fragmento 1/2 (`queued=false`).
- Xiaomi nunca completa reensamblado → sin ratchet → mensajes en `FALLBACK_QUEUED`.
- Zumbidos/typing/read_all sí llegan (1 fragmento pequeño, no compiten).

Fix objetivo: serializar operaciones GATT por conexión (cola FIFO con Mutex/Channel; cada `writeCharacteristic` espera su `onCharacteristicWrite` antes de lanzar el siguiente).
Archivo: `BleManager.kt` (ruta por confirmar con find).

Detalles completos: `MALLA_AI_KNOWLEDGE.md` → SOL-0001.

## BACKLOG (anotado 2026-12-23)
| # | Requerimiento | Tipo | Prioridad |
|---|---|---|---|
| 1 | Fase 2g — fix concurrencia GATT en BleManager.kt | Bug bloqueante | P0 — ahora |
| 2 | Palomitas (✓✓) no se actualizan | Bug | P1 — probable auto-fix con 2g |
| 3 | Banners de conversación: reducir altura | UX | P2 |
| 4 | Permisos del clip (fotos/docs/multimedia): revisar orden | UX | P2 |
| 5 | Feature nueva: blur + emoji reaction + censura selectiva + descarga a Download/MALLA | Feature grande | P3 — sesión dedicada |

## PROTOCOLO DE ARRANQUE CORTO (R73)
Chat nuevo, enviar solo:
> "Continuemos MALLA desde docs/ai/START_HERE.md. Ejecuta protocolo de arranque en GitHub Codespaces, verifica Git y estado real, consulta solo las secciones necesarias y espera mi salida de terminal antes de modificar archivos."

No re-adjuntar PDFs completos (R84). Los documentos ya están en repo.

## VERSIÓN
- v7 instalado: 2026-12-24 (esta sesión)
- Migración v4/v5/v6 a MASTER_POLICY.md: pendiente (próxima sesión, por capítulos)
