# Changelog

All notable changes to this project are documented here.

## [2.0.0+mc1.21.1] - 2026-12-15

### Changed

- Ported to Minecraft 1.21.1 NeoForge from the 1.21.4 Fabric version 1.0.3, with all of its features
  (prop presets, gear effects and bows, pants and shoes, damage numbers, outdoor helpers, the guide).
  See PORT-1.21.1.md. The 1.20.1 Forge / NeoForge version moved to the `mc1.20.1` branch.

### Added

- Works with Curios API, Cosmetic Armor Reworked, CosmeticArmours and Weaver's Cosmetics (all optional):
  worn AI pieces can go in Curios slots and in cosmetic armour slots, and are drawn and play their effects there.
- Accessories, each in its own Curios slot: 장갑 (gloves, `hands`), 반지 (ring, `ring`), 팔찌 (bracelet, `bracelet`),
  허리띠 (belt, `belt`), 목걸이 (necklace, `necklace`) and 부적 (charm, `charm`, hung at the hip). Gloves are drawn on both hands, rings and bracelets on one
  (a second ring slot: the other hand). Right-click puts one in a free slot. They need Curios.

## [1.0.2] - 2026-07-17

### Changed

- Block placement now uses vanilla `/setblock` and `/fill` as the approving player
- Building requires cheats / operator permission level 2 (no more Survival material bypass via `setBlockState`)
- Large shapes (`placeFloor`, `placeWall`, `placePillar`, `placeBox`, `clearArea`) prefer `/fill` for fewer commands

### Security

- Public Survival servers without OP/cheats can no longer place free blocks through this mod's placement path

## [1.0.1] - 2026-06-15

### Fixed

- Bundle Groovy 3.0.17 in the release JAR (`include implementation`) so scripts run outside the dev environment
- Groovy sandbox: resolve `SecureASTCustomizer` import whitelist/blacklist conflict
- Groovy sandbox: stop blocking `Object`-typed variables (fixes Accept → `ai.placeBlock(...)` scripts)
- Add `AiBuildScriptBase` so the `ai` receiver is typed correctly at compile time

### Changed

- Default `debugLogEnabled` is now `false` (prompts and generated code are not logged unless enabled)

## [1.0.0] - 2026-06-08

### Added

- Minecraft AI Build Assistant panel (O key) and settings screen
- Ollama, OpenAI, and Custom provider support
- OpenAI web search (Responses API) with manual Web:ON/OFF toggle
- Build approval flow (Accept / Cancel)
- Terrain scan (forward, ground height, obstacles) in AI prompts
- Groovy build API (placement, clearing, terrain inspection, block catalog)
- Groovy sandbox (`ScriptSecurityValidator`, `SafeGroovyShellFactory`, `SecureASTCustomizer`)
- Forbidden block management (icon picker UI + config file)
- Block placement queue (Build Speed slider)

### Fixed

- OpenAI API URL normalization (404 fix)
- Groovy numeric argument types (`Number` support)
- API calls without the `ai.` prefix
- Block name as first or last argument in placement methods
- `clearArea` 5-argument overload (single horizontal layer)
