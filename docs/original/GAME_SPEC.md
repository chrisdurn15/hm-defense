# Heavy MACH: Defense 1.0.3 — decoded game spec

Everything here comes from the original's data files or its disassembled code. Method names are the original
Objective-C selectors (`-[Class selector]`); look them up in [METHOD_INDEX.md](METHOD_INDEX.md) for addresses.
The Kotlin port in `core/src/kotlin/fr/mesabloo/heavymachdefense/orig/` follows these methods line by line and is
the most precise record: when this document and the port disagree, re-read the disassembly.

Confidence marks: **[code]** read from the disassembly, **[data]** read from the data files, **[unknown]** not
decoded yet.

---

## 0. Devices: the remake plays as a retina iPhone

The original runs on iPad and iPhone with different sizes. `-[EAGLView initWithCoder:]` sets `deviceType`:
**1 iPad, 2 iPhone, 3 retina iPhone** (content scale 2). The remake plays as **3** (`orig/ODevice.kt`); its screen is
640 × 960 retina pixels = the iPhone's 320 × 480 points.

`-[GobWorld init]` sizes by device **[code]**:

| field | iPad | iPhone |
|---|---|---|
| deviceScale | 1 | 0.5 |
| mapLen / mapHalfLen | 2048 / 1024 | 1024 / 512 |
| leftUIPos / rightUIPos (screen x of the map's edges) | 128 / 640 | 0 / 256 |
| camCenter (half the screen height) | 512 | 240 |
| radarPos / radarSize | (55, 824) / (32, 128) | (18, 398) / (16, 64) |
| colUnitSize | 128 | 64 (128 × deviceScale) |
| camera x (`setStage:`) | 0 | 32 |
| camBottomMargin (`setStage:`) | 178 | 178 |

So on iPhone the whole world is half size in points. **What is and is not scaled matters**: the original multiplies
by deviceScale in specific places only, and every other literal keeps the same number, which on iPhone means points
(twice as big relative to the map). The remake reproduces this exactly. Scaled on iPhone:
- data loading: MachList speed and radius (`openMachInfo`), weapon speed, blast range and shot range
  (`openWeaponInfo`), part sockets (`setSocket:X:Y:`, after truncating to whole pixels on every device);
- world: map objects, walls, collision grid, spawner x (±220) and y (+32), base (84) and attack line (50), unit step
  size and radius, unit spawn x (±220, `BuildItem tick`);
- AI: player `aiMove` (jitter 16, limits ±110, step 160), `checkMoveAhead:` look distance (160), enemy
  `processAI_Vehicle` limits (±110) and step (160), pickup search range (100 to 400, +10);
- effects: wreck smoke speed, air strike path (1200, 4/frame) and spread, trail width/length/diffusion (and wind
  divided by it), laser lightning and tracer thickness, recoil (5), shadow offset.

Not scaled (so different on iPhone): enemy side jitter (±16), pickup burst speed (3 to 7), damage smoke, bipod and
vehicle arrival (4), collision radius against walls (16), chase thresholds, every speed/angle constant not listed above.

**Images**: `-[QobImage tick]` draws an image flagged for retina at half scale. `-[ResMgr_Tile getTileForRetina:]`
sets the flag (never on iPad); images are cached by name, so the first load decides unless a later
`getTileForRetina:` flags it. On iPhone every world image is flagged except `Efx_BulletTrail` and `Efx_Lightning`
(whose callers scale them by deviceScale themselves). On a retina iPhone `getTile:` prefers `name@2x.ext`.
Backgrounds: a non-retina iPhone (type 2) uses `iPon_BG_*`; a retina iPhone uses the iPad `BG_*` images.

**HUD (iPhone, points from the screen centre)** **[code]** `-[GuiGame init]`: bottom bar `GameUI_BG`
(`iPon_GameUI_BG@2x`) at (0, −178); on it: stage number (−96, −28), Cr (−88, −49, right-aligned), score (−154, −5),
menu button (124, −28), base-upgrade button (124, −51), mode buttons (−89, −50)·ds, (2, −50)·ds, (97, −50)·ds,
upgrade panels `GameUI_BtmL`/`BtmR` at (−256, −384)·ds / (128, −384)·ds. HP gauge halves at (−102, 231) and
(32, 231). Right column (`baseBuildSlot`) at (96, 12): cell-upgrade icon (22, 411)·ds, cells (60, 438)·ds,
upgrade-equipment button (74, −356)·ds; the build-slot column (`DlgBuildMach`) is the same image and offsets as on
iPad. Build queue (`WndBuildSlot`) at (68, 188), items 36 points tall. Message box y = 216. iPad-only: the left
column `GameUI_BuildSlot` and the title `UiTitle`. Use `devpath.py` (TOOLING.md) to read any other device branch.

## 1. Time, space, randomness

- **[code]** The game runs at 60 frames a second and the world clock (`GobWorld time`) gains exactly `0.0166`
  per frame, so game time runs ~0.4% slower than real time. All "seconds" below are this clock.
- **[code]** World coordinates (iPad; halve everything on iPhone, see §0): x from −256 to 256, y from −1024
  (bottom, player side) to 1024 (top, enemy side). `mapHalfLen` = 1024. Angles are radians, 0 = facing right, π/2 = up the map. `deviceScale` = 1 on iPhone.
- **[code]** The player's base stands at y = −1024 + 84. The enemy base stands at y = 1024 − 50; that y is also the
  **attack line** (`-[GobWorld setStage:]`).
- **[code]** Randomness is C `random()`; a 0..1 value is `random() * 4.65661e-10`.
- **[code]** Walls: the map is a 4 × 16 grid of 128-pixel cells; `addColVector:` registers each edge in the cells it
  crosses and `getColListFromPos:` returns that cell's list; outside the grid there are no walls.
  Wall polygons come from `MapInfo.mcb` (`readColBox:`); each edge's start is cut by the bisector with the
  previous edge (`-[QColVector setPrev:]`). Machines are pushed out of walls with radius 16 every 0.02 s.

## 2. Data files and what their columns mean

All tables decode to tab-separated text (see `core/assets/reverse/README.md`). A cell of `-` or empty reads as 0.

### ItemInfo (314 rows) — every buyable or droppable thing
`Code | Icon | Type | Attr | Param1 | Param2 | Param3 | strParam | Name`. The code's first two digits are the
category: `00xxx` Cr pickups (Type `Coin`), `001xx` cell pickups (`Mineral`), `01xxx`/`02xxx` special attacks,
`04xxx` bots, `05xxx`/`10xxx` parts, etc. (check `Type`). Parts:
- Foot (`PtBtm`): `Param1` = step length in pixels (drives walking speed and animation). `Param3` is only shown as
  "Speed" in the shop text. `Param2` is never read.
- Body (`PtBody`): `Param1` = hit points. `Param2` is only shown as "Def" in the shop text.
- Weapon: `strParam` is the part name, which keys WeaponInfo.
- Pickups `0000N`/`0010N` (N = 1..5) are the five sizes of Cr / cell drops (see §7).

### MachList (131 rows) — whole machines (enemies, turrets, tankers, bases, bots)
`MachName | HP | EXP | Spd | Type | Refer | Rad | Coin% | Coin | ItemRegen | BaseParts`
- `HP` is **doubled** on load (`-[GlobalInfo openMachInfo]`: `setHp: HP << 1`).
- `Spd` is pixels per frame. `Type`: TANK 1, PLANE 2, TURRET 3, BOT 5, anything else 0 (bipod). Train (4) has
  code (`processMove_Train`, `processAI_Train`) but no machine uses it.
- `Refer`: BOT_A 0, BOT_D 1, BOT_P 2, BOT_R 3, else −1. `Rad` = collision radius.
- `Coin%` = chance (out of 100) to drop on death; `Coin` = drop value (§7).
- **[code]** `ItemRegen` is stored (`setItemGen:`) but never read, and the `ItemRegen` table is never loaded.
  The `MachRegen` table *is* used: it is what stage clears give (§12).

### MachInfo.mcb — the part tree of each machine
A QChunk tree (`mcb.py`). Per machine: name (24 bytes), u32 HP, u32 EXP, then child chunks of type 4, each
`part name (24 bytes) | socket u8 | z-order u8`, recursively. The last byte goes to `setZOrder:` (the part's
draw layer); all 332 attachment records in 1.0.3 have it at 0. Full byte layout: `core/assets/reverse/MCB_FORMAT.md`. `-[GobHvMach makeMachFromName:]` builds the machine by
attaching each part's pivot (socket 0) to socket `socket` of its parent.

### PartsInfo.mcb + PartsList + TileList — part images and sockets
Per part: name (24), `type` u8 (0 body/base, 2 foot, 3 body, 4 weapon, 7 spinning: radar/propeller),
`tileCnt` u8, socket count u8, then that many `float x, y` sockets (offsets from the image centre, y up).
Socket 0 is the pivot; for weapons sockets 1..n−1 are muzzles, cycled per shot (`setNextMuzzle`).
`PartsList` gives the common tile sheet and cell for parts that share an image; `TileList` the sheet grids.
`DummyParts` / `DummyWeapon` are invisible.

### WeaponInfo (228 rows)
`Parts | Type | Grd | Dmg | Range | ShtRng | ShtCnt | ShtDly | RldDly | Speed | AimRt | sp1 | sp2 | UiTile | BltTile | EffType | EffTile | Shell | FireEff | ExplodeEff | ExplScl | FireSound`
- `Type` → wpnType: Gun 0, Shotgun 1, Laser 2, Railgun 3, EMP 4, Bomb 5, Missile 6, Sniper 7, Nuclear 8, Bullet 9.
- `EffType` → effect: none 0, Flame 2, Ion 3, Smoke 4, Trail 5, Laser 6, Rail 7, Shotgun 8.
- `Dmg` damage per hit; `Range` = splash radius (0 = no splash); `ShtRng` = targeting range — the game uses
  **`(int)(ShtRng × 1.5)`** (`openWeaponInfo`, every device).
- A burst is `ShtCnt` shots `ShtDly` s apart, then `RldDly` s reload. `Speed` = bullet speed (÷0.0166 per frame).
- `AimRt` = spread/aim factor; `sp1`/`sp2` per type: Railgun/EMP: duration and damage of the lasting effect;
  Laser: chain radius.
- **[code]** Attack point (UI stat, `-[WeaponInfo calcAtkPoint]`):
  `(int)(Dmg × ShtCnt / (ShtCnt × ShtDly + RldDly) + 0.5)`.

### MachBuild_Parts (71 rows) / MachBuild_Name (41 rows) — what the player builds
`MachBuild_Parts`: `MachName | Cost | UpgCost | Bld | Mul | Type | Armor | Weapon | Foot | Size` — walking units made
from item codes (Armor = body item, Weapon, Foot) with collision radius `Size`. `MachBuild_Name`:
`MachName | Cost | UpgCost | Bld | Mul | Type | Bot | Turret` — machines from MachList (turrets, tankers).
`Cost` in cells, `UpgCost` in Cr, `Bld` build time. Rows named `Kind_NN` are the levels of one build set.

### SpAttackList (33) / BaseUpgrade (55) / MapList (80) / ESpawn_01..80
- `SpAttackList`: `AttackName | Cost | UpgCost | ItemId` — special attacks and their item codes.
- `BaseUpgrade`: `UpgradeName | UpgCost | Param` — base upgrades by level (BaseDefense: base HP; BaseCannon;
  CellResearch; CrResearch; ...).
- `MapList`: `Stage | ImageFile` — background per stage.
- `ESpawn_NN` (stage NN): `MachName | Dif | Rte | Cnt | Dly`. See §9.

### MapInfo.mcb — per stage
Children of type 4 are map objects (`readSpawner:`): name at +2 (16 bytes), int16 x at +0x12, y at +0x14 — added as
enemy machines (the turrets and objects in the middle of some maps). Type 3 children are wall polygons
(`readColBox:`): int16 count, then count float points.

## 3. Machines (`GobHvMach` and subclasses)

- **[code]** `GobHvM_Player` = player units, turrets, base, builder bots. `GobHvM_Enemy` = enemy tanks, turrets,
  planes, enemy base. `GobHvM_Bot` exists but `-[GobWorld addBot:X:Y:]` **has no caller**: bot items (04xxx)
  cannot be obtained in 1.0.3.
- Walking units: `addPlayerMachWithParts:X:Y:` — HP = body item `Param1`, step size = foot item `Param1`,
  radius = build row `Size`; parts set with `setParts:partsType:` (0 base DummyParts, 2 feet, 3 body, 4 weapons —
  the weapon goes on body sockets 1 and 2, the right copy flipped).
- Named machines: `makeMachFromName:` — stats from MachList, parts from MachInfo.mcb, random heading.
- Spawn headings: enemies face −π/2 (down), players π/2 (up). Layers: enemies 1, players 3, enemy base 5, base 7.
- **[code]** Damaged machines smoke: below 80% HP, a puff each frame with chance `1 / (200·hp/hpMax + 10)`.
- **[code]** Death (`onCrash`): explosion `Efx_ExplodeNPC`, sound 14; the wreck stays, smoking, and explodes again
  after 3–5 s (`processCrash`). Player bipod wrecks keep body and feet; enemy wrecks keep their first part.
- **[code]** Getting hit: `hp −= damage`; sound 8/9/10 at random. If the machine was targeting a base, it retargets
  the attacker.
- **[code]** Machines push each other apart (`onCollideObject:`) by 0.3 of the overlap, split by radius; a turret
  (MachList type 3) never moves.

## 4. Movement (`processMove`)

- **Bipod** (state machine, `processMove_Bipod` + `bipodFootChange`): states 1–2 turn toward the destination (at most
  0.5 rad a frame), 3 swings the stepping foot forward (`curStep` eases ⅛ of the way to the step size; foot scale
  +20%, body +4% at mid-step; body sways ±0.1 × step sideways), 4 brings it back. The body slides by the eased step,
  which is the actual movement. Arrival within 4 px.
- **Vehicle**: turns by (heading − rotate) / rotSpeed (30); speed eases to `Spd` (÷100 per frame) and toward 0.5 when
  within 30 px; random rumble one frame in five.
- **Aircraft / bot**: like vehicle without walls.
- Walls deflect the heading along the wall (`headingToDest` in the port). Dash: `dashVel` eased to 0 (`easyOut`,
  div 8), `Efx_Dash` puffs every ~28 px.
- Chasing: every 0.5 s, a machine with `moveToTarget` walks to its target, or stops once within 0.8 × range.

## 5. AI

- **Player units** (`-[GobHvM_Player aiAttack]`, once a second): no target → take the closest living enemy in range;
  railgun units prefer enemies not already burning. Chase only while the enemy is below the attack line.
- `aiMove` (every 1–3 s, nothing to chase): step up to 160 px up the map, ±16 px side jitter, staying within 110 px
  of the centre line, never past (attack line − 0.8 × range); `checkMoveAhead:` tries headings 0.2 rad apart,
  alternately left/right up to 60°, around allies within 160 px ahead.
- Turrets (type 3) only run `aiAttack`. Builder bots (type 5) run `aiBot`: on arrival they turn into `postBuild`.
- **Enemies** (`processAI_Attack`, once a second): closest living player machine in range (bases included); chase
  while above the player's line. `processAI_Vehicle`: step 160 px down every 1–3 s (same jitter/limits), stop for good
  0.8 × range above the player's line. **`processAI_Turret` is empty** — enemy turrets only aim and fire.
  `processAI_AirCraft` exists but no 1.0.3 stage spawns planes. EMP-paralysed enemies (flag 2) skip AI.

## 6. Weapons, bullets, damage

- `PartsController_WeaponAI`: turns the weapon part ⅒ of the way to the target each frame (gentle sweep when idle);
  bipods fire once the body is within 0.1 rad (`weaponReady`), others when the part is.
  Near targets (< √20000 px) toe the two weapons in by `0.25 − d²/80000`.
- `PartsController_Weapon`: bursts as in §2, muzzle flash, recoil, spent shell (`shell`). **Gun and Sniper hit
  instantly** (tracer; frame 0.03 / 0.05 s; shell scale 0.6 / 0.7). Others fire `GobBullet`s.
- `GobBullet`: flies at `Speed / 0.0166` px per frame (±10%) to a fixed point and explodes there. Missiles start at 5%
  speed and gain 5% a frame; only the crossfire special's missiles (`lockOn`) steer.
- **Impact (`setCollide:`)**:
  - `Range` 0: damages every enemy whose MachList radius contains the point (**only the enemy list is checked**:
    point-hit bullets never damage the player side).
  - `Range` > 0: every living victim on the target side within the box `|dx|,|dy| < Range` with
    `fall = 1 − dist/Range > 0` takes `Dmg × min(1, fall + 0.5)`. Sound 13. Nuclear/EMP add their flashes.
  - Then the `ExplodeEff` animation at `ExplScl`.
- **Railgun (3) / EMP (4)** (`setSpDamage:`): adds a lasting effect under the key `"EMP"` lasting `sp1` s. Railgun:
  burns `sp2` damage every 1 s (sound 15, `Efx_Plasma`). EMP: paralysis (target and destination cleared, no AI).
  Re-hits refresh the end time.
- **Laser (2)** (`set2ndDamage:`): arcs to every other enemy within `sp1` of the one hit, for half damage, with
  `Efx_Lightning`.

## 7. Drops and pickups

- **[code]** Enemy death (`-[GobHvM_Enemy onCrash]`): with chance `Coin%`, drops a **cell** pickup and, half of those
  times, also a **Cr** pickup. Value = `Coin + random·Coin/3`; Cr values are multiplied by the CrResearch upgrade.
  Size tier by value: ≥2000 → 05, ≥1000 → 04, ≥500 → 03, >49 → 02, else 01 (item `001NN` cell, `000NN` Cr).
- `GobFieldItem`: bursts out and slows; every 0.5 s looks for a living bipod unit within a range growing from 100 to
  400 px and flies to it; expires after 180 s. Pickup: sound 3, the item name shows above the unit for 1.6 s.
  There is **no kill reward** other than these pickups.

## 8. Special attacks, base, formation, turrets

- Specials are items (`02xxx` etc.; code = kind prefix + level). `setAirstrike:To:` → `GobAirStrike`: a plane enters
  1200 px away heading up the map (≤0.2 rad off), 4 px/frame +1%/frame; `Param2` s after the order it drops
  `ShtCnt` bombs/missiles within 0.3 s around the target (up to `AimRt × 120` px off). `setCrossfire:To:` → each
  unit fires `ShtCnt` homing missiles alternately left/right (`-[GobHvM_Player setSpAttack:To:]`).
  A spinning `Target.png` marks the spot.
- Bases: enemy `E_Base` HP = `stage × 10000 + 40000` (stage from 0). Player base = parts `Base%02d` (BaseDefense
  level), `BaseWpn%02d` (BaseCannon level), `Base%02d_Rader`; HP from BaseDefense `Param`.
  Destroying the enemy base wins; losing yours loses (`killEnemy:` / `killPlayer:`).
- Formation (`-[GobWorld setOrder:]` 0): walking units within 120 px of the highest one move to
  `top − 80 − 0.8 × (top − y)` and stop chasing.
- Turrets: built by a builder bot walking to the tapped spot, then `postBuild` turns it into the turret.

## 9. Enemy spawning (`openMap:`, `processEnemyGen`, `GobEnemySpawner`)

- ESpawn rows with `Dif` 1–5 are **tier** entries (max 32 per tier, cumulative weights `Rte`). Any other `Dif` is a
  **timed** entry starting at `(Dif / 100) × 60 + Dif % 100` seconds.
- After reading the table, 7 big **waves** are planned from the stage's last (strongest) ≤4 names with a hit-point
  budget (see `OWorld.planWaves` for the exact arithmetic).
- Difficulty: every 0.4 s two slow random phases advance; difficulty = mean of `(1 − cos)/2` of both × a ramp that
  starts at `0.3 + 0.7 × min(previousClears, 4)/4` and creeps to 1. Every `15–30 + 10–20` s (shorter when harder) a
  tier entry `difficulty × 5` is picked by weight.
- A spawner sends one enemy at a time, `Dly × (0.5..1)` s apart, from 220 px either side of the enemy base; tier
  entries send between half and all of `Cnt`.

## 10. Economy

- **[code]** Cells (a float): `-[GobWorld processGameRule]` adds CellResearch's Param every 0.08 s while cells <
  cap (no clamp, so the last step can overshoot). The battle starts with 40% of the cap. Cell pickups add their
  value and clamp at the cap.
- **[code]** Cap (`-[GlobalInfo updateBaseUpgrade]`): CellStorage's Param × (1 + temporary cell upgrades); the
  in-battle cell upgrade can be bought 5 times and costs `(int)(cap × 0.6)` cells.
- **[code]** Base upgrades (`-[DlgUpgradeBase setUpgrade]`) cost the current level row's UpgCost in Cr, sound 24;
  BaseDefense sets the base's HP *and* max HP to the new value (a full repair); BaseCannon swaps `BaseWpn%02d`.
- Build costs/upgrade costs: §2 tables. Special attacks are bought, upgraded, and installed into slots.

## 12. Equipment and stage clears

- A save owns build sets (GlobalInfo listBuyBuildSet) and special attacks (listBuyAttackSet), each with a level and
  an `onSlot` (installed) flag. A new save (`-[GlobalInfo selectSlot:]`) owns and installs MachineGun, Tanker,
  Missile, RifleTurret, and AirStrike-Bomb ×2, AirStrike-Missile ×2, AirStrike-Nuclear ×1.
- The battle's build and special buttons list the installed sets; at most 7 of each. Install / Uninstall: sounds
  21 / 22. Unit upgrade: the current level row's UpgCost in Cr (sound 25), up to the set's row count (10 units,
  5 turrets). Specials: buy one use for the row's Cost (sound 23), upgrade for UpgCost (sound 26); a use is spent
  when the attack goes off.
- **Stage clear** (`-[DlgSummary initWithClear:]`, stage n from 0): +`n × 25 + 500` Cr. First clear: score +=
  `n × 1000 + 1000`; with `random() % 40 ≤ 9`, `addNewMach` (MachRegen: a weighted pick among unowned sets,
  `random() % total`; installed if < 7), and if that gives nothing, or otherwise, `addNewItem`. Later clears:
  `addNewItem` (one of Bomb, Missile, Nuclear, EMP, Crossfire with `random() % 5`, `random() % 4 + 1` uses;
  installed if < 7). HeavyMissile and LaserTurret are commented out of MachRegen: unobtainable in 1.0.3.
- **Stage 80**: `Boss_01` is a MapInfo object (a 0.4-speed tank) at (23, 988); nothing in the code is boss-specific.

## 11. UI flows and sounds

- **Messages** (`-[GuiGame setMessage:BG:AutoHide:]`): `MessageBox.png` (2 backgrounds) at msgPos (216 points above
  the centre on iPhone), sound 6; y = msgPos + |sin(t/0.6 × 3π) × (0.6 − t) × 16| for the first 0.6 s; auto-hide
  after 10 s; hiding flattens it (scaleY += (0.09 − scaleY) × 0.25 per frame until ≤ 0.1). Texts from
  `Description_us`: "Tap to attack." while a special is armed, "Tap to build." for a turret, "Not enough Mach." when
  a crossfire finds no unit (the use is then kept).
- **Bar** (`-[GuiGame tick]`): rests at uiDefaultPos − 4 (−182 points on iPhone); the camera's bottom margin is the
  bar's y + uiWorldMargin (240 on iPhone: 58 points). The base-upgrade menu slides it to destUiPos 82 (iPhone) /
  128 (iPad), easing a fifth of the way per frame.
- **Help** (`GuiHelp`): opened by `setStage:` while the save's help counter ≤ 4 (then +5: the first battle only),
  paused; HelpScrMain then pages HelpScr01–07; taps by screen quarter (bottom: exit, left/right: previous/next).
- **Sound volume**: everything plays at full volume except the hit sounds of `onDamage:From:` (OpenAL, see
  `OWorld.hitSoundGain`).

- **Install / Uninstall** (`-[DlgBuildMach installMach:]` / `uninstallMach:`): sets the build set's `onSlot` to
  true/false, refreshes the build buttons (type 1) and the upgrade dialog, plays sound 21 / 22. No slot-count check
  in the handler. The in-battle build menu (`refreshButtonsWithType:`) lists only **installed** build sets with
  set type < 6. Specials work the same way (`installAttack:` / `uninstallAttack:`).
- Menu sounds: build menu 18, specials menu 19, formation menu 20.
- **Sound IDs** (`-[GlobalInfo loadSFX]`, `sfxID:`): 0 UI_Click, 1 UI_Btn_OK, 2 UI_Btn_Cancel, 3 Game_GetItem,
  4 Game_LowHP, 5 SFX_AirStrike, 6 SFX_OnMessage, 7 SFX_QuickSlot, 8–11 SFX_HitBody01–04, 12 SFX_GroundHit,
  13 SFX_ExplGround, 14 SFX_ExplMach, 15 DmgPlasma, 16 BuildMach, 17 BuildMachComplete, 18 UIType_BuildMach,
  19 UIType_SpAttack, 20 UIType_Formation, 21 Install, 22 Uninstall, 23 BuySpAttack, 24 UpgradeBase,
  25 UpgradeMach, 26 UpgradeSpAttack. Weapons play `FireSound` by file name. The original plays sounds in 3D.
- Stage result (`DlgSummary`): bonus Cr, newly unlocked machines (`addNewMach`), new items (`addNewItem`),
  kill count, dead count, play time.
