"""Build the remake's data files from the original game's decrypted tables.

Usage: python3 build_game_data.py <decoded-tables-dir> <MachInfo.mcb> <output-data-dir>

Writes:
- <out>/original/<Table>.json : every original table, as a list of rows (column name -> text), for reference
- <out>/combat.json            : the stats the remake uses in battle, joined from several tables
"""
import json
import os
import re
import sys

# remake machine kind -> name prefix in the original tables
MACHINE_PREFIXES = {
    "RIFLE": "MachineGun",
    "HMG": "HMG",
    "MISSILE": "Missile",
    "HEAVY_MISSILE": "HeavyMissile",
    "SHOTGUN": "ShotGun",
    "PLASMA": "PlasmaGun",
    "ION": "IonRifle",
}

# the original game ran at 60 frames per second; tank speeds are in pixels per frame
FRAMES_PER_SECOND = 60


def read_table(path):
    """Parse a tab-separated original table into a list of dicts (comments and blank lines skipped)."""
    with open(path, encoding="utf-8") as f:
        lines = [line.rstrip("\n") for line in f]
    header = [h.strip() for h in lines[0].split("\t")]
    rows = []
    for line in lines[1:]:
        if not line.strip() or line.lstrip().startswith("//"):
            continue
        cells = [c.strip() for c in line.split("\t")]
        rows.append({h: (cells[i] if i < len(cells) else "") for i, h in enumerate(header) if h})
    return rows


def num(text):
    value = float(text)
    return int(value) if value.is_integer() else value


def num_or_zero(text):
    return num(text) if text.strip() else 0


def text_or_none(text):
    text = text.strip()
    return None if text in ("", "-") else text


def weapon_stats(row):
    return {
        "name": row["Parts"],
        "type": row["Type"],
        "damage": num(row["Dmg"]),
        "splashRange": num(row["Range"]),
        "shotRange": num(row["ShtRng"]),
        "shotCount": num(row["ShtCnt"]),
        "shotDelay": num(row["ShtDly"]),
        "reloadDelay": num(row["RldDly"]),
        "bulletSpeed": num(row["Speed"]),
        "aimRate": num(row["AimRt"]),
        # extra value whose meaning depends on the weapon (EMP: seconds the targets are paralysed)
        "special1": num_or_zero(row["sp1"]),
        # visuals (see reverse/README.md)
        "bulletTile": text_or_none(row["BltTile"]),
        "effectType": text_or_none(row["EffType"]),
        "effectTile": text_or_none(row["EffTile"]),
        "explodeEffect": text_or_none(row["ExplodeEff"]),
        "explodeScale": num(row["ExplScl"]) if text_or_none(row["ExplScl"]) else 1,
        "fireSound": text_or_none(row["FireSound"]),
    }


def mach_parts(mcb_path, names):
    """Read which parts each mach is assembled from, out of MachInfo.mcb.

    Each record starts with the mach name and is followed by the names of its parts, so the parts
    of a mach are the identifier-like strings between its name and the next mach's name."""
    data = open(mcb_path, "rb").read()
    strings = [(m.start(), m.group().decode()) for m in re.finditer(rb"[A-Za-z_][A-Za-z0-9_]{2,}", data)]
    parts, current = {}, None
    for _, s in strings:
        if s in names:
            current = s
            parts.setdefault(current, [])
        elif current is not None:
            parts[current].append(s)
    return parts


def main(tables_dir, mcb_path, out_dir):
    tables = {}
    for name in sorted(os.listdir(tables_dir)):
        if name.endswith(".txt") and not name.endswith(".plain.txt"):
            tables[name[:-4]] = read_table(os.path.join(tables_dir, name))

    os.makedirs(os.path.join(out_dir, "original"), exist_ok=True)
    for name, rows in tables.items():
        with open(os.path.join(out_dir, "original", name + ".json"), "w", encoding="utf-8") as f:
            json.dump(rows, f, ensure_ascii=False, indent=1)

    items = {r["Code"]: r for r in tables["ItemInfo"]}
    weapons = {r["Parts"]: r for r in tables["WeaponInfo"]}
    parts_list = {r["PartsName"]: r for r in tables["PartsList"]}
    mach_list = {r["MachName"]: r for r in tables["MachList"]}

    # --- player machines
    machines = {}
    build_rows = {r["MachName"]: r for r in tables["MachBuild_Parts"]}
    for kind, prefix in MACHINE_PREFIXES.items():
        levels = []
        for level in range(1, 11):
            row = build_rows[f"{prefix}_{level:02d}"]
            body, weapon, foot = items[row["Armor"]], items[row["Weapon"]], items[row["Foot"]]
            levels.append({
                "level": level,
                "hp": num(body["Param1"]),
                "stepSize": num(foot["Param1"]),
                "footSprite": int(parts_list[foot["strParam"]]["No"]) + 1,
                "size": num(row["Size"]),
                "upgradeCost": num(row["UpgCost"]),
                "weapon": weapon_stats(weapons[weapon["strParam"]]),
            })
        machines[kind] = levels
    tanker_builds = {r["MachName"]: r for r in tables["MachBuild_Name"]}
    machines["TANKER"] = [
        {
            "level": level,
            "hp": num(mach_list[f"Tanker_{level:02d}"]["HP"]),
            "speed": num(mach_list[f"Tanker_{level:02d}"]["Spd"]) * FRAMES_PER_SECOND,
            "size": num(mach_list[f"Tanker_{level:02d}"]["Rad"]),
            "upgradeCost": num(tanker_builds[f"Tanker_{level:02d}"]["UpgCost"]),
        }
        for level in range(1, 11)
    ]

    # --- enemies
    enemy_parts = mach_parts(mcb_path, set(mach_list))
    enemies = {}
    for name, row in mach_list.items():
        if not name.startswith("E_Tank_"):
            continue
        enemies[name] = {
            "hp": num(row["HP"]),
            "speed": num(row["Spd"]) * FRAMES_PER_SECOND,
            "radius": num(row["Rad"]),
            "exp": num(row["EXP"]),
            "coinChance": num(row["Coin%"]),
            "coin": num(row["Coin"]),
            "sprite": int(name.rsplit("_", 1)[1]),
            "weapons": [weapon_stats(weapons[p]) for p in enemy_parts.get(name, []) if p in weapons],
        }

    # --- stage spawns
    spawns = {}
    for name, rows in tables.items():
        if not name.startswith("ESpawn_"):
            continue
        stage = int(name.split("_")[1])
        # A few original rows are incomplete. The game reads an empty number cell as 0, so do the same;
        # this makes a row with no tier (only in ESpawn_77) belong to no tier at all, like in the original.
        spawns[str(stage)] = [
            {
                "tier": int(num_or_zero(r["Dif"])),
                "enemy": r["MachName"],
                "weight": num_or_zero(r["Rte"]),
                "count": num_or_zero(r["Cnt"]),
                "delay": num_or_zero(r["Dly"]),
            }
            for r in rows
            if r.get("MachName")
        ]

    # --- bases
    defense = [r for r in tables["BaseUpgrade"] if r["UpgradeName"].startswith("BaseDefense_")]
    bases = {
        "allyHp": [num(r["Param"]) for r in defense],
        "allyWeapons": [weapon_stats(weapons[f"BaseWpn{level:02d}"]) for level in range(1, 8)],
        "enemyHp": num(mach_list["E_Base"]["HP"]),
    }

    # --- machines that can be won by clearing a stage, with their relative chances (MachRegen);
    # turrets in that table are left out, since the remake cannot build turrets yet
    regen_names = {prefix: kind for kind, prefix in MACHINE_PREFIXES.items()}
    regen_names["Tanker"] = "TANKER"
    new_machines = {
        regen_names[r["MachName"]]: num(r["Rate"])
        for r in tables["MachRegen"]
        if r["MachName"] in regen_names
    }

    # --- special attacks: Cr price of one use and of the next level, and the weapon they use
    special_kinds = {
        "AirStrike-Bomb": ("AIRSTRIKE_BOMB", "AS_BOMB"),
        "AirStrike-Missile": ("AIRSTRIKE_MISSILE", "AS_MISSILE"),
        "AirStrike-Nuclear": ("AIRSTRIKE_NUKE", "AS_NUCLEAR"),
        "AirStrike-EMP": ("AIRSTRIKE_EMP", "AS_EMP"),
        "Crossfire-Missile": ("CROSSFIRE_MISSILE", "CF_MISSILE"),
    }
    specials = {}
    for r in tables["SpAttackList"]:
        prefix, level = r["AttackName"].rsplit("_", 1)
        if prefix not in special_kinds:
            continue
        kind, weapon_prefix = special_kinds[prefix]
        item = items.get(r["ItemId"], {})
        specials.setdefault(kind, []).append({
            "level": int(level),
            "cost": num(r["Cost"]),
            "upgradeCost": num(r["UpgCost"]),
            # seconds between calling the attack and its payload arriving (ItemInfo Param2)
            "delay": num_or_zero(item.get("Param2", "")),
            "weapon": weapon_stats(weapons[f"{weapon_prefix}_{level}"]),
        })

    combat = {
        "specials": specials,
        "machines": machines,
        "enemies": enemies,
        "spawns": spawns,
        "bases": bases,
        "newMachines": new_machines,
    }
    with open(os.path.join(out_dir, "combat.json"), "w", encoding="utf-8") as f:
        json.dump(combat, f, indent=1)


if __name__ == "__main__":
    main(*sys.argv[1:4])
