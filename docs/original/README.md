# What was decoded from the original game

Source: the owner's `.ipa` of Heavy MACH: Defense 1.0.3 (`Payload/MachDefense.app`). The app is an ARMv7
(Thumb) Mach-O written in Objective-C, with its game data in encrypted tables (`.tble`), chunk files (`.mcb`),
crushed PNGs and WAV sounds.

| Document | What it holds |
|---|---|
| [GAME_SPEC.md](GAME_SPEC.md) | The rules of the original, decoded: world, time, data tables and their columns, units, AI, movement, weapons, bullets, damage, drops, special attacks, spawning, bases, formation, UI and sound IDs. |
| [PORT_STATUS.md](PORT_STATUS.md) | Which Kotlin file ports which part, what is approximate, what is still to do, in priority order. |
| [METHOD_INDEX.md](METHOD_INDEX.md) | All 1,301 Objective-C methods: address range, size, and port status. Generated; do not edit. |
| [TOOLING.md](TOOLING.md) | One command to rebuild the disassembly from the `.ipa`, and how to read, search and decode a method. |
| `../../core/assets/reverse/MCB_FORMAT.md` | Byte layout of the `.mcb` chunk files (PartsInfo, MachInfo, MapInfo), validated by `test_mcb.py`. |
| `../../core/assets/reverse/README.md` | The data-extraction pipeline: table decryption, `.mcb` reading, PNG de-crushing. |

## What is where in the extracted data

| Original file | Format | Read by | Ends up in |
|---|---|---|---|
| `*.tble` (ItemInfo, MachList, WeaponInfo, PartsList, MachBuild_*, SpAttackList, BaseUpgrade, ESpawn_01..80, MapList, TileList, ItemRegen, MachRegen, Description_*) | `EncTbl` + XOR stream, CP949 tab-separated text | `decode_tables.py` | `core/assets/data/original/*.json`, and joined into `orig.json` |
| `PartsInfo.mcb` | QChunk tree | `mcb.py`, `build_orig_data.py` | `orig.json` → `parts` |
| `MachInfo.mcb` | QChunk tree | same | `orig.json` → `machs[*].tree` |
| `MapInfo.mcb` | QChunk tree | same | `orig.json` → `stages` (map objects and wall polygons) |
| `*.png` | Apple-crushed PNG | `uncrush_png.py` | `core/assets/gfx/orig/` |
| `*.wav` | WAV | copied | `core/assets/sfx/orig/` |
| `MachDefense` (the binary) | ARMv7 Mach-O | `disasm/setup.sh` | working files in `$HMD_WORK` (not committed) |

The `.ipa` itself is not in the repo. Ask the owner for it if you need to decode more code.
