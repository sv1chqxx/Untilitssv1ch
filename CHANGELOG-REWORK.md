# Untilits — NeuroAura and ClickGUI rework

## NeuroAura / KillAura
- Added `NeuroAura`, a compact online-trained neural predictor that learns target movement from recent velocity samples and predicts a short movement horizon.
- Integrated the predictor into the existing Untilits combat loop and target rotation.
- Restored the existing `kaWalls` option: target selection no longer requires `canSee()` when the option is enabled; hitbox ray targeting remains required.
- Restored multi-target behavior, with a bounded maximum of four candidates and the existing target priority/FOV/range settings.
- Added a dedicated Combat sidebar category and NeuroAura settings panel (mode, range, FOV, priority, entity types, through-wall option, multi-target, rotation, shield filter).
- The port uses Untilits/Fabric APIs rather than copying the original external-client classes. Packet spoofing and anti-cheat evasion code from the supplied variants is not included.

## ClickGUI
- Expanded the screen and adapted the supplied Panel GUI's information architecture to Untilits: dedicated combat category, left navigation rail, two-column module cards, per-module settings panel, compact active count, and dark glass styling with accent states.
- Kept the existing Untilits rendering primitives, setting widgets, binds, scrolling, theme controls, and lower-right secret-menu hotspot. The reference framework's classes were not copied because they depend on a different client renderer and module registry.

## Build status
- Target: Minecraft Java 1.21.11 / Fabric / Java 21.
- Source archive only. No JAR is claimed: this environment has no Gradle executable or wrapper distribution available, so compilation and in-game runtime testing remain outstanding.


## Исправление по замечаниям
- Боевые модули убраны из обычного меню P и оставлены в секретной вкладке «Бой».
- Обычный ClickGUI уменьшен до компактной панели 500×340 с узкой боковой навигацией и карточками в две колонки.
- В настройках KillAura добавлен отдельный переключаемый модуль NeuroAura; он управляет обучаемым прогнозом движения, а KillAura остаётся отдельным переключателем.
- Возвращены отдельные настройки ударов через стены и нескольких целей.
