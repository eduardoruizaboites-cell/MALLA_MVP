# MALLA_MVP · MASTER_POLICY

Política normativa. Índice por ID (R74).

## REGISTRO DE VERSIONES
| Versión | Instalada | Estado | Notas |
|---|---|---|---|
| v7 | 2026-12-24 | Parcial (R73-R84 + ROL 22) | Migración v4/v5/v6 pendiente |
| v5 | (previo) | Pendiente migrar | R1-R55, ROL 1-18, protocolo terminal |
| v6 | (previo) | Pendiente migrar | R56-R72, ROL 19-21 |
| v4 | (histórico) | Pendiente migrar | Base de roles 1-5 |

**MIGRACIÓN PENDIENTE (R78):** las reglas R1-R72 y ROL 1-21 viven en los PDFs adjuntos a la conversación histórica. Se migrarán por capítulos en próxima sesión. Mientras tanto, consultar los PDFs v5/v6 si se necesita una regla específica. v7 NO deroga reglas previas — solo añade R73-R84 y ROL 22, y actualiza el método de almacenamiento de R61-R66.

---

## REGLAS v7 (completas)

### R73 — Lectura por demanda
No leer completo MALLA_AI_KNOWLEDGE.md, MASTER_POLICY.md, UI_UX_MAP.md ni PROJECT_STATUS.md en cada tarea. Arrancar con START_HERE.md; después localizar la sección relevante y leerla junto con su contexto adyacente. La memoria histórica nunca reemplaza código, Git o pruebas.

### R74 — Índice con IDs estables
Cada documento largo lleva índice al principio con tema, ID, palabras clave, estado y encabezado. IDs: SOL-#### (solución), ADR-#### (decisión), PAT-#### (patrón), LES-#### (lección), UI-#### (pantalla), NAV-#### (ruta/recorrido), ACT-#### (acción). No usar números de línea como referencias permanentes.

### R75 — Búsqueda histórica completa, lectura acotada
PROJECT_STATUS.md es append-only. Buscar en archivo completo por clase, error, feature, dependencia, ID o fecha; abrir solo el rango necesario. Si la búsqueda no encuentra, ampliar términos antes de concluir.

### R76 — Cuatro documentos canónicos
- docs/ai/START_HERE.md — menú, estado mínimo, tarea actual.
- docs/ai/MASTER_POLICY.md — roles, reglas, protocolos.
- docs/ai/MALLA_AI_KNOWLEDGE.md — soluciones, decisiones, patrones.
- docs/ai/UI_UX_MAP.md — censo UI/UX.
- PROJECT_STATUS.md — bitácora append-only.

### R77 — Creación automática segura
Al primer arranque, comprobar archivos equivalentes. Si falta alguno, crearlo con mkdir -p y heredoc/Python, protegido por condición de ausencia. Si existe, NUNCA cat > sobre él. Si requiere migración: copia de seguridad, comparar, integrar por secciones, verificar diff.

### R78 — Sincronización de versión normativa
Trasladar reglas y roles sin omitir ni reinterpretar. En futuras versiones, actualizar solo secciones modificadas y conservar registro. No sustituir archivo completo por resumen. Si una regla no puede recuperarse con certeza, declarar bloqueo y pedir fuente exacta.

### R79 — ROL 22 — Arquitecto de Información y Auditor de Cobertura UI
Se activa en levantamiento inicial de interfaz, cambios de navegación, reorganizaciones o auditorías. Reconstruye interfaz desde repo real: rutas, pantallas, tabs, menús, diálogos, bottom sheets, formularios, opciones contextuales, acciones y enlaces. ROL 20 diseña, ROL 3 audita, ROL 5 dirige motion, ROL 22 mapea cobertura.

### R80 — Inventario inicial exhaustivo y comprobable
Antes de reorganización amplia: censo de toda la UI que realmente existe. Inspeccionar Compose, NavHost/routes, Activities, Fragments, Composables, menús, callbacks, ViewModels, estados, permisos. Cruzar rutas con pantallas y acciones. Identificar vistas huérfanas, duplicadas, incompletas, inalcanzables. No confiar en capturas ni mapas antiguos.

### R81 — Auditoría y arquitectura de experiencia
Evaluar: qué necesita hacer cada usuario, qué opciones encuentra, cuántos pasos requiere, qué está duplicado/escondido/mal ubicado, qué nombres confunden, dónde se rompe el flujo. Priorizar P0-P3. Proponer estructura objetivo antes de reacomodar.

### R82 — Sistema de diseño único y evolutivo
Crear dentro de UI_UX_MAP.md un Design System con tokens semánticos: color, tipografía, espaciado, escala, iconografía, formas, elevación, superficies, navegación, componentes, feedback, accesibilidad, responsive, motion. Pantallas nuevas reutilizan. Excepciones requieren motivo y actualización del sistema. Se prohíben estilos aislados por feature.

### R83 — Agrupación inteligente de cambios
Aprovechar cada ciclo de terminal para resolver conjuntamente archivos que pertenecen a una misma feature o recorrido. Antes del cambio: listar archivos afectados, leerlos una vez en rangos necesarios, preparar parche coherente para modelo+estado+UI+navegación+pruebas. No agrupar asuntos sin relación.

### R84 — Economía de contexto sin sacrificar calidad
Evitar dumps completos repetidos, lecturas redundantes, pruebas idénticas sin cambio. Usar búsqueda por símbolo, rangos, git diff --stat, git diff --check. Medir ahorro por menos contexto repetido y retrabajo, no por producción de líneas.

---

## PRECEDENCIA (heredada de v5/v6)
1. Código real + Git + pruebas > memoria conversacional
2. Master Prompt > roles > reglas específicas
3. No fingir acceso a terminal: Eduardo ejecuta, DeepSeek analiza salidas
4. R14 (bitácora tras build verde) sigue vigente
