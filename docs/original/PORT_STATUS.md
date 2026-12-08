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

## Done in the latest pass

Install / Uninstall and ownership (`data/Equipment.kt`, the unit and special menus), the original starting
loadout, stage-clear rewards (`addNewMach` / `addNewItem`, bonus Cr, score), cell income in the world
(`processGameRule`), the linear cell cap, BaseDefense full repair and upgrade sounds, the battle message box,
crossfire keeping its use on failure, `GobTrailEffect` (exact), sound volumes (only hit sounds positional), the
HUD bar's rest position and the map's bottom margin, the upgrade slide distance, the help screens, and the menu
screens' iPhone button rows. Checked exact (no change needed): spent-shell sides, shadows (black alpha copy),
the stage 80 boss.

## Approximations still in the port
- Loading door: the pieces, scales and open / closed places are -[GameMain start] / -[GameMain tick] (iPhone);
  the animation's timing and easing are the remake's (the original's state machine, _checkPos and sounds
  Loading_Open / Loading_Close are not ported).
- The battle's right column (build/special/formation slots, cell counter, Upgrade & Equip button) still uses the
  remake's own art and offsets and runs past the right edge on iPhone. Next step: port -[DlgBuildMach
  refreshButtonsWithType:] (iPhone path: GameUI_MachSlot / Btn_BuildMach* attached into one 256 x 1024 image) and
  the GuiGame init right-column children (anchor (96, 12) points; CellUpgrade (22, 411), cell button (62, 426),
  Btn_UpgradeEquip (74, -356), mineral numbers (60, 438) and (84, 434), all times deviceScale).
- QuickButton (MENU / BASE UPGRADE): the original QuickBtn tiles and touch areas; QobButton's push/release bounce
  (pushDepth, releaseHeight) is not ported.
- Stage summary: the reward follows -[DlgSummary addNewMach] / addNewItem (texts, colours, icons, order) inside the
  remake's own summary dialog, not at the original's exact point offsets.

1. **Hit sound volume when the original's maths is NaN**: `onDamage:From:` positions the sound at
   sqrt(pos − camera) / 10, the square root of a signed difference; for hits left of or below the camera that is
   NaN, and what Apple's OpenAL did then is unknown. Those hits play at full volume.
2. **Game clock**: `OWorld.update` runs fixed 1/60 s steps with at most 0.25 s of catch-up; the original ticks
   once per display frame (identical at 60 frames a second).
3. **Animations driven by tweens** rather than the original's per-frame easing: the base-upgrade bar slide
   (original: a fifth of the way per frame) and the build/special/formation menu switches (`setUiType:`).
4. **Menus' list layouts**: the stage list window and the save-slot rows keep the remake's own row layout (the
   buttons, backgrounds and window are the original's iPhone ones). `-[GuiSelectSlot refreshSlot:]` and
   `GuiSelectStage` rows are decoded only for their text offsets.
5. **Dialog looks**: the equipment, special and result dialogs are the remake's own panels, with the original's
   rules and texts; the original's DlgUpgradeEquip / DlgUpgradeItem / DlgSummary art and layouts are not used.
6. **Score**: counted (first clears) but not shown in the HUD (`numScore`).

## Not ported (not needed to play)

- Save import from the original app (`GlobalInfo openDataFile`), Game Center, banners/ads, the web reward
  request in `-[GlobalInfo reward:]`.

## Decided: not in the original (do not add)

- **`Efx_Dash.jpg` and `Efx_EMP.png`**: the code loads them, but neither file is in the 1.0.3 `.ipa`, so the
  original draws nothing for dashes and EMP hits either. The port matches (`OGfx.tile` returns null).
- **Bots** (items 04001–04203, `GobHvM_Bot`): `addBot:X:Y:` has no caller; they cannot be obtained in 1.0.3.
- **Enemy turret AI** beyond aiming/firing: `processAI_Turret` is empty.
- **Enemy planes**: code exists, no stage uses them.
- `ItemRegen` / `MachRegen` tables and MachList `ItemRegen`: never read.
- Point-hit bullets (`Range` 0) only damage enemies; enemy point-hit shots do not hurt the player. This is the
  original's behaviour (the tanker's DummyWeapon also deals 5 damage in the original).

## Original assets

All original art, sounds and data are now in the repo (`core/assets/gfx/orig`, `sfx/orig`, `data/`), including the
screens below that are not ported yet; they are listed so the next port knows what to use:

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
- Never used by 1.0.3 (not needed): `P_Body_01/10/13/15/32`, `P_Wpn_32x16/64x16/64x32` (no PartsInfo or code uses them), launch images
  (`Default*`), app icons (`nIcon*`), `Efx_LevelUp.jpg` (never loaded).

## Later

- iPhone build: MobiVM (RoboVM) backend on a GitHub macOS runner, signed with the owner's Apple developer account,
  uploaded to **TestFlight only**.
