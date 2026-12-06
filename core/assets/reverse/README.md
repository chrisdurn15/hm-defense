# Extracting data from the original game

These scripts read the data tables out of the original iOS app (`MachDefense.app`, version 1.0.3)
and turn them into the files in `core/assets/data`. You need your own copy of the game's `.ipa`.

## The table format

Most tables in the app end in `.tble` and start with the 6 bytes `EncTbl`.
The game decrypts them like this (found in `-[QTable initWithFile:]`):

```c
srandom(0xB27F7);
for (i = 6; i < length; i++)
    data[i] ^= random() % 227;
```

`random()` is the standard BSD/Darwin generator, reimplemented in `darwin_random.py`.
The decrypted text is tab-separated, encoded in CP949 (Korean comments).

## Steps

```sh
# 1. unzip the .ipa (it is a zip file) into its own folder
unzip MachDefense.ipa -d ipa

# 2. decrypt every table into readable text
python3 decode_tables.py ipa/Payload/MachDefense.app tables/

# 3. build the remake's data files
python3 build_game_data.py tables/ ipa/Payload/MachDefense.app/MachInfo.mcb ../data/
```

`build_game_data.py` writes:

- `data/original/*.json`: every original table as-is (one object per row), for reference.
- `data/combat.json`: the stats used in battle, joined from several tables:
  - player machines: HP from the body part, weapon from the weapon part,
    step size from the foot part (`ItemInfo` + `MachBuild_Parts` + `WeaponInfo`);
  - enemy tanks: `MachList`, with their weapons taken from `MachInfo.mcb`;
  - stage spawns: `ESpawn_NN`;
  - bases: `BaseUpgrade`, `WeaponInfo` (`BaseWpnNN`) and `MachList` (`E_Base`).

## What the columns mean

Worked out from the game's code; anything not listed here is not known yet.

- Foot parts (`ItemInfo`, type `PtBtm`): `Param1` is the step length in pixels and drives both
  movement and the walk animation. `Param3` is only shown as "Speed" in the shop description.
  `Param2` is never read by the game.
- Body parts (`PtBody`): `Param1` is HP. `Param2` is only shown as "Def" in the shop description.
- Tank speeds (`MachList.Spd`) are in pixels per frame, at 60 frames per second.
- Spawns (`ESpawn_NN`): rows are grouped by tier (`Dif`). The game picks a row of the current tier
  at random, weighted by `Rte`, spawns `Cnt` enemies, then waits `Dly` seconds.
- `MachInfo.mcb`, `PartsInfo.mcb` and `MapInfo.mcb` are QChunk trees (`mcb.py`), fully decoded: see
  `docs/original/GAME_SPEC.md` §2 for their layout.

## More

```sh
# 4. the data the faithful battle port reads (data/orig/orig.json)
python3 build_orig_data.py tables/ ipa/Payload/MachDefense.app ../data/orig/orig.json

# 5. images: Apple-crushed PNGs to normal PNGs
python3 uncrush_png.py ipa/Payload/MachDefense.app/SomeImage.png ../gfx/orig/SomeImage.png
```

Decoding the game's code (disassembly tools): `disasm/` and `docs/original/TOOLING.md`.
Everything decoded so far: `docs/original/`.
