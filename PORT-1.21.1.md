# Minecraft 1.21.1 NeoForge port

This repository ports **AI Build Assistant** from Minecraft 1.21.4 Fabric
([foredayner/McTestBuilder](https://github.com/foredayner/McTestBuilder), version 1.0.3) to **Minecraft 1.21.1 NeoForge**.
The 1.21.4 version is itself a port of [Minecraft-AI-Build-Assistant](https://github.com/Fyzugx-Lab/Minecraft-AI-Build-Assistant)
by Fyzugx-Lab (CC0 1.0). All credit for the mod goes to the original authors.

Features are the same as the 1.21.4 Fabric version (see [PORT-1.21.4.md](PORT-1.21.4.md)).
The older 1.20.1 Forge / NeoForge port is kept on the [`mc1.20.1`](https://github.com/foredayner/McTestBuilderNF/tree/mc1.20.1) branch.

## Install

1. Install **NeoForge 21.1.x** for Minecraft 1.21.1.
2. Put `AIBuildAssistantNF-<version>.jar` (not the `-sources` one) into `mods/` on **both** the server
   and every player's game. Groovy (which runs the AI's build scripts) is bundled inside the jar.
3. The AI 공방 (O key) is for operators (permission level 2); in singleplayer, turn cheats on.

No other mods are needed.

## Build

Java 21. `./gradlew build` makes `build/libs/AIBuildAssistantNF-<version>.jar`.

| Task | What it does |
| --- | --- |
| `./gradlew build` | compile, unit tests (78), jar |
| `./gradlew runClient` / `runServer` | play in a dev game |
| `./gradlew runGameTestServer` | 34 in-world server tests (build pipeline, undo, objects, props, gear, effects, bows, permissions, two players) |
| `./gradlew runSmokeClient` | opens a flat world, equips AI gear, takes screenshots, quits (CI runs it under xvfb) |

CI (GitHub Actions) runs all of these on every push, pushes logs and screenshots to the `ci-logs` branch,
and publishes the jar to the `mc1.21.1-latest` release from `main`.

## How the sources were made

The 1.21.4 sources (Yarn names) were converted to Mojang's official names with Loom's `migrateMappings`,
then the loader parts were rewritten for NeoForge and the game API differences between 1.21.4 and 1.21.1 fixed.

## What changed from 1.21.4 Fabric

| Area | 1.21.4 Fabric | 1.21.1 NeoForge |
| --- | --- | --- |
| Toolchain | Loom, Yarn names | ModDevGradle 2, Mojang names, Java 21 |
| Mod id / package | `minecraft-ai-build-assistant`, `com.example` | `aibuildassistantnf` (NeoForge ids cannot have `-`), `io.github.foredayner.aibnf` |
| Entry points | `ModInitializer`, `ClientModInitializer` | `@Mod` class; client setup only on the client (`AiBuildAssistantClient.init`) |
| Registration | `Registry.register` at init | `RegisterEvent` |
| Networking | Fabric `PayloadTypeRegistry` / `ServerPlayNetworking` / `ClientPlayNetworking` | same payload records and stream codecs, registered with `RegisterPayloadHandlersEvent` (`network/Net`, `client/network/ClientNet`); the channel is optional, so vanilla players can still join |
| Events | Fabric callbacks | NeoForge events: server tick, entity join, chat, commands, right-click block, login/logout, client tick, key mappings, GUI layers, level render stage, colour handlers |
| Gear stats | copied components (tool, attributes, enchantable, repairable, equippable) | tool / attributes / durability components copied; enchantability, repair and tool actions passed to the iron vanilla item; worn kinds are `GearWornItem` (`Equipable`) with the armour item's protection |
| Item looks | "special" item models (`items/*.json` + `SpecialModelRenderer`) | `builtin/entity` item models + NeoForge `IClientItemExtensions` (`AibItemRenderer`), display transforms copied from vanilla handheld / bow / generated / block |
| Painted pieces | `items/paint*.json` with a dye tint | item colour handler reading the dye component |
| Worn gear | Fabric `ArmorRenderer` | a `RenderLayer` added to every humanoid renderer and player skin |
| Arm motions | mixins on render states (1.21.2+) | one mixin on `HumanoidModel.setupAttackAnimation`, which gets the entity in 1.21.1 |
| Culling of big gear | `EntityRenderer.getBoundingBoxForCulling` | `Entity.getBoundingBoxForCulling` |
| Arrows | `ArrowRenderState` | `ArrowRenderer.render(entity, ...)` |
| Damage numbers | wrap `LivingEntity.hurtServer` | wrap `LivingEntity.hurt` (server side only) |
| 3D pictures | `GuiGraphics.drawSpecial`, field made writable by an access widener | the screen's buffer source; access transformer for `Minecraft.mainRenderTarget` |
| Groovy | plain class path | bundled with Jar-in-Jar; scripts compile with the mod's class loader |
| Server tests | Fabric game tests | NeoForge `@GameTestHolder` (structure `aibuildassistantnf:empty`) |
| Client tests | Fabric client game tests (screenshots, model bench) | `runSmokeClient` (the mod drives the game itself when `-Daib.smoketest=true`); the AI model bench is not ported |

Unchanged: the AI providers and prompts, the Groovy sandbox and linter, build/object/gear pipelines,
props, effects, blueprints and 보관함, undo, multiplayer rules, config files (`config/ai_builder/`) and world
data (`<world>/ai_builder/`).

## Cosmetic and accessory mods (Farming Crossing 6)

None of these is needed; with them installed, AI worn pieces (투구, 모자, 갑옷, 등 장식, 바지, 신발) work with them.
The accessories (장갑, 반지, 팔찌, 허리띠, 목걸이, 부적) have no armour slot and are worn only in Curios slots:

| Mod | What works |
| --- | --- |
| Curios API | Worn pieces go in Curios slots: 투구/모자 → `head`, 갑옷 → `body`, 등 장식 → `back` and `tail`, 바지 → `legs`, 신발 → `feet` (the last two only where a mod or the pack adds those slots); 장갑 → `hands`, 반지 → `ring`, 팔찌 → `bracelet`, 허리띠 → `belt`, 목걸이 → `necklace`, 부적 → `charm` (right-click puts one in a free slot). Players get `head`, `body`, `back`, `hands`, `ring`, `bracelet`, `belt`, `necklace` and `charm` slots from this mod. Gloves are modelled on one arm and drawn on both; a ring or bracelet is drawn on the right hand (a second slot of its type: the left). A piece in a Curios slot is drawn on its body part, plays its idle effects, and follows the slot's show/hide button and cosmetic slot. It gives no armour there (looks only). |
| Cosmetic Armor Reworked (and its fork) | What a player shows in an armour slot comes from the mod's cosmetic slot: an AI piece in a cosmetic slot is drawn and plays its effects; a vanilla or other mod's piece there hides the AI piece in the real slot; a hidden slot shows nothing. Read through the mod's API by reflection, so it is not needed to build. |
| CosmeticArmours | Its pieces sit in Curios slots (`head`, `face`, `ears`, `tail`, `misc`); AI pieces can share `head` and `tail` and are drawn together with them. |
| Weaver's Cosmetics | Its pieces are armour items drawn by GeckoLib; they are drawn next to AI pieces on other slots (checked on an armour stand). |

`runSmokeClient` checks all four when their jars are in `run/smoke/mods/`: the AI wings in the Curios `back` slot, an AI hat in
Cosmetic Armor Reworked's head slot over an AI helmet, a CosmeticArmours piece in the Curios `head` slot and a Weaver's
Cosmetics piece on the armour stand; then every accessory in its Curios slot, close up (`8_accessories.png`).

## Known differences

- Saved items from the 1.21.4 or 1.20.1 versions do not carry over (different mod id or item data).
- Other mods that use the building API (`AiBuildApi`, e.g. the scenario map builder) must use the package
  `io.github.foredayner.aibnf.api` instead of `com.example.api`.
