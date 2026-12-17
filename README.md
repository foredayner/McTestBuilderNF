# AI Build Assistant NF (Minecraft 1.21.1 NeoForge)

Describe a building, an object or a piece of equipment in plain words, and an AI designs it in your
Minecraft world: buildings out of blocks, small objects and equipment out of display pieces.

이 저장소는 AI Build Assistant(1.21.4 Fabric, [McTestBuilder](https://github.com/foredayner/McTestBuilder))를
**Minecraft 1.21.1 NeoForge**로 옮긴 버전이에요. 1.21.4 버전의 최신 기능(소품 프리셋, 장비 이펙트와 활,
바지·신발, 데미지 숫자, 야외 헬퍼 등)이 모두 들어 있어요.
예전 1.20.1 Forge / NeoForge 버전은 [`mc1.20.1`](https://github.com/foredayner/McTestBuilderNF/tree/mc1.20.1) 브랜치에 있어요.

![AI Build Assistant](docs/screenshots/showcase.png)

## Install

| Component | Version |
| --- | --- |
| Minecraft | 1.21.1 |
| Loader | NeoForge 21.1.x |
| Java | 21 |

1. Get the jar from the [latest release](https://github.com/foredayner/McTestBuilderNF/releases/tag/mc1.21.1-latest)
   (or build it: `./gradlew build`).
2. Put it into `mods/` on the server **and** on every player's game. Nothing else is needed.
3. Operators (permission level 2) press **O** in game to open the AI 공방. In singleplayer, turn cheats on.

## What it does

- **AI providers**: Ollama (local), OpenAI, Claude, or a custom HTTP endpoint (Settings in the AI 공방).
- **Buildings**: the AI writes a Groovy build script (run in a locked-down sandbox, reviewed and dry-run
  first), then the build is placed block by block. Undo is one click.
- **Objects**: smooth shapes painted into a fine voxel grid and drawn with display entities; solid to walk on;
  kept as items you can place and mine back.
- **Equipment**: swords, axes, bows, staffs... and worn pieces (helmets, hats, armour, back items, pants, shoes)
  and accessories (gloves, rings, bracelets, belts, necklaces, charms; worn in Curios slots), drawn as
  the AI's 3D model, with iron stats of their kind, optional colour-dot effects and attack motions.
- **보관함**: every design is saved; take any of them out again as a blueprint, object item or gear item.
- **Cosmetic mods**: worn AI pieces work with Curios API (accessory slots) and Cosmetic Armor Reworked (cosmetic armour slots), and
  are drawn together with CosmeticArmours and Weaver's Cosmetics pieces (all optional; see PORT-1.21.1.md).
- **Multiplayer**: talking to the AI and changing settings is for operators only (checked by the server);
  everyone can use what was made.

Details of the features: [PORT-1.21.4.md](PORT-1.21.4.md). What changed for 1.21.1 NeoForge: [PORT-1.21.1.md](PORT-1.21.1.md).

## Development

```
./gradlew build                       # compile, unit tests, jar
./gradlew runClient                   # play in a dev game
./gradlew runGameTestServer           # in-world server tests
./gradlew runSmokeClient              # client screenshots (needs a display)
```

## Credits and licence

Original mod: [Minecraft-AI-Build-Assistant](https://github.com/Fyzugx-Lab/Minecraft-AI-Build-Assistant) by
Fyzugx-Lab, released under CC0 1.0. The 1.21.4 Fabric, 1.20.1 Forge and 1.21.1 NeoForge ports are by foredayner (MIT, see
[LICENSE](LICENSE)).
