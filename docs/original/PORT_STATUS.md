# Port status

Branch `units-spawn`, last green CI build after commit "Fix JVM name clashes". Per-method detail:
[METHOD_INDEX.md](METHOD_INDEX.md) (regenerate it with `gen_coverage.py` after porting).

## Ported (faithful, line by line)

| Original | Kotlin (`core/src/kotlin/fr/mesabloo/heavymachdefense/`) |
|---|---|
| `GobWorld` (setup, tick, openMap, spawning, walls, bases, kill events, setOrder) | `orig/OWorld.kt` |
| `GobHvMach` (parts, movement: bipod/vehicle/aircraft, collisions, damage, crash, sp damage) | `orig/OMach.kt` |
| `GobHvM_Player`, `GobHvM_Enemy`, `GobFieldItem`, `QColVector`, `GobEnemySpawner` | `orig/OUnits.kt` |
| `GobMachParts` | `orig/OParts.kt` |
| `PartsController_Weapon`, `PartsController_WeaponAI` | `orig/OWeapon.kt` |
| `GobBullet`, `GobTrailEffect` | `orig/OBullet.kt` |
| `GobAirStrike`, `setAirstrike:To:`, `setCrossfire:To:`, `setSpAttack:To:` | `orig/OSpecials.kt` |
| `QobParticle` | `orig/OParticle.kt` |
| `QVector` helpers, `random()` | `orig/OCore.kt` |
| Data loading (`GlobalInfo open*`) | offline: `core/assets/reverse/build_orig_data.py` → `data/orig/orig.json`, read by `orig/OData.kt` |
| Tiles, blend modes, `loadSFX` | `orig/OGfx.kt` (`OGfx`, `OSound`) |
| Drawing order (shadows, layers) | `orig/OWorldActor.kt` |
| `UiObjMach` (UI pictures of machines) | `orig/OMachModelActor.kt` |
| Battle screen glue: build slots, turrets (tap to place), specials, formation button, result popup | `screens/StageScreen.kt`, `ui/stage/**`, `listeners/stage/**` |

Also done: all 494 original images and 77 sounds are in the repo; enemy turrets/objects from MapInfo; pickups and
drops; unit pictures from parts in slots and the build queue; railgun burn, EMP paralysis, laser chain;
`calcAtkPoint` exact (rounded); the collision grid (`addColVector:` / `getColListFromPos:`); part z-order from
MachInfo.mcb; the five-purchase limit on temporary cell upgrades; 8-bit WAVs converted to 16-bit (libGDX cannot
play 8-bit).

Device: the remake plays as a **retina iPhone** (`orig/ODevice.kt`, see GAME_SPEC §0). Every deviceScale use in
the ported battle code is reproduced; the screen is 640 × 960 and the battle HUD uses the iPhone positions of
`-[GuiGame init]`. Setting `ODevice.type = ODevice.IPAD` switches the simulation and drawing back to iPad sizes,
but the screens (UI_WIDTH/UI_HEIGHT, StageScreen positions) are only laid out for iPhone now.

## Approximations still in the port (fix these to be fully faithful)

1. **Sound falloff**: `OWorld.soundGain` fades by distance from the screen centre; the original uses 3D audio
   (OpenAL positions). Decode `SoundManager`/`SoundEffect` play calls to match.
2. **Trail wind and diffuse** (`GobTrailEffect tick`): the settings are exact now (`setFire:`), but how
   `OTrail.tick` applies them is approximated. Decode `-[GobTrailEffect tick]` and `addValidPosX:Y:IsAdd:`.
3. **Shell ejection side**: ±π/2 by weapon side — verify in `PartsController_Weapon tick`.
4. **Shadow alpha**: drawn fully black; the original's shadow tile/alpha not read yet (`PartsTile shadowTile`,
   `PartsManager bakePartsTiles`).
5. **Cell regeneration**: the remake's `CellCounter` (in `StageScreen`) still produces cells; the original adds the
   CellResearch value every 0.08 s in `-[GobWorld processGameRule]` (empty in the port). Port it and drive the
   cell UI from the world.
6. **Game clock**: `OWorld.update` caps a frame's catch-up at 0.25 s (the original has no catch-up; it just ticks once
   per display frame).

## Not ported yet (priority order)

1. **Install / Uninstall** of build sets and specials (decoded, see GAME_SPEC §11): add Install/Uninstall buttons
   to the upgrade screen; the battle build menu should list only installed sets. Sounds 21/22.
2. **Upgrade screens** as in the original: `DlgUpgradeEquip`, `DlgUpgradeItem`, `DlgUpgradeBase` (with
   `drawLineFromButton:To:` tree lines), `DlgSpecialAttack` buy/upgrade. The remake has its own versions.
3. **Stage result** `DlgSummary` (`addNewMach`, `addNewItem`, `GlobalInfo reward:`): which machines/items unlock per
   stage, bonus Cr formula.
4. **Boss_01 on stage 80**: confirm how it spawns (ESpawn_80 / MapInfo) and its MachList type, then check the port
   handles it.
5. **HUD (iPhone)**: positions of the bar, right column, gauges, radar and build queue are from the iPhone branch;
   still to port: the bar's slide animations (`setUiType:`, `-[GobWorld setUIPos:]` camBottomMargin changes), the
   score number, `CellUpgrade` icon, message box, the HP-gauge fill positions (the remake keeps its own fill
   offsets), the menu screens' iPhone layouts (`GuiTitle`, `GuiSelectSlot`, `GuiSelectStage` and dialogs: run
   `devpath.py` on them; only their background art was switched so far). Also `GuiGame` (messages `setMessage:BG:AutoHide:`, gauges, `refreshCellUpgradeCost`), `DlgRadar`,
   `DlgSystemMenu`, camera (`processCamera`, `validCamPos`, `onTap_ControlCam`).
6. **Save data** (`GlobalInfo openDataFile`/`saveDataFile`, slots) — only needed to import original saves.
7. Remaining uncited methods: see `TODO` rows in METHOD_INDEX.md.

## Decided: not in the original (do not add)

- **`Efx_Dash.jpg` and `Efx_EMP.png`**: the code loads them, but neither file is in the 1.0.3 `.ipa`, so the
  original draws nothing for dashes and EMP hits either. The port matches (`OGfx.tile` returns null).
- **Bots** (items 04001–04203, `GobHvM_Bot`): `addBot:X:Y:` has no caller; they cannot be obtained in 1.0.3.
- **Enemy turret AI** beyond aiming/firing: `processAI_Turret` is empty.
- **Enemy planes**: code exists, no stage uses them.
- `ItemRegen` / `MachRegen` tables and MachList `ItemRegen`: never read.
- Point-hit bullets (`Range` 0) only damage enemies; enemy point-hit shots do not hurt the player. This is the
  original's behaviour (the tanker's DummyWeapon also deals 5 damage in the original).

## Original assets not in the repo yet

Checked against the `.ipa` by pixel content (renamed copies in Mesabloo's `gfx/` count as present). Battle data,
battle images (every PartsInfo tile) and all 77 sounds are complete; all 94 `.tble` tables and the 3 `.mcb` files are
decoded (`MachBuild_Parts.tbl` is an unused leftover: the game only loads `.tble`). Still only in the `.ipa`, needed
when the original screens are ported:

- Upgrade/equip screens: `CommonUI_*`, `UpgradeBtn_*`, `UpgradeEquip_*`, `UpgradeLine`, `UpgradeMachBG`,
  `UpgradeTarget`, `Btn_BaseUpgrade_*`, `Btn_UpgradeBase_*`, `Btn_UpgradeEquip`, `InvenPage`, `Inven_BtnItem`,
  `ItemBox`, and the 36 item icons `Icon02001`-`Icon02115` (`Icon%05d.png`).
- HUD and dialogs: `NumSet01/01b/02/02b`, `NumSet_Cr/Level/Mineral/Stage` (bitmap digits), `MessageBox`,
  `PlaceNameBG`, `EnemyGauge`, `RaderMark`, `MachButton`, `SelMach`, `Btn_MachBuild`, `Btn_BuildMachInd`,
  `Ani_BuildMach/Formation/SpAttack`, `SysMenu_*`, `VolOption`, `Common_Btn_*` (13 buttons).
- Result screen: `StageClear01/02`, `SummaryBtn_*`.
- Menus: `UiTitle`, `Main_Copyright`, `Title_Main`, `SelSlot_Btn/Sel`, `SelStage_Btn_Stage`,
  `SelStage_CompleteMark`, `Loading_*`, `NowLoading`, `Support`, `Banner_Portrait_HM1`.
- Help screens: `HelpScrMain` and `HelpScr01`-`07`, English and Korean (iPhone, iPhone @2x and iPad).
- 216 country flags (`ad.png`...`zw.png`) for the leaderboard.
- Not needed: `P_Body_01/10/13/15/32`, `P_Wpn_32x16/64x16/64x32` (no PartsInfo or code uses them), launch images
  (`Default*`), app icons (`nIcon*`), `Efx_LevelUp.jpg` (never loaded).

## Later

- iPhone build: MobiVM (RoboVM) backend on a GitHub macOS runner, signed with the owner's Apple developer account,
  uploaded to **TestFlight only**.
