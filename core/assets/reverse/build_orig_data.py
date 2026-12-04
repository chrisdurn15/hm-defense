"""Build the data the faithful battle port reads, from the original game's files.

Usage: python3 build_orig_data.py <decoded-tables-dir> <MachDefense.app> <out-json>

Everything here is copied from the original files, only reshaped:
- parts   : PartsInfo.mcb (type, sockets) joined with PartsList (common tile sheet and cell)
- machs   : MachInfo.mcb part trees joined with MachList (HP is doubled, as -[GlobalInfo openMachInfo] does)
- weapons : WeaponInfo, with Type and EffType turned into the numbers -[GlobalInfo openWeaponInfo] uses
- items   : ItemInfo
- stages  : MapInfo.mcb, per stage: map objects (readSpawner:) and wall polygons (readColBox:)
- builds  : MachBuild_Parts and MachBuild_Name
"""
import json
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(__file__))
import mcb  # noqa: E402
from build_game_data import read_table, num  # noqa: E402

WPN_TYPES = {"Gun": 0, "Shotgun": 1, "Laser": 2, "Railgun": 3, "EMP": 4, "Bomb": 5, "Missile": 6,
             "Sniper": 7, "Nuclear": 8, "Bullet": 9}
EFFECT_TYPES = {"Trail": 5, "Smoke": 4, "Ion": 3, "Laser": 6, "Rail": 7, "Flame": 2, "Shotgun": 8}
MACH_TYPES = {"TANK": 1, "TURRET": 3, "PLANE": 2, "BOT": 5}
REFER_TYPES = {"BOT_A": 0, "BOT_D": 1, "BOT_P": 2, "BOT_R": 3}


def cname(data, offset=0, size=24):
    return data[offset:offset + size].split(b"\0")[0].decode()


def parts(app, tables):
    plist = {r["PartsName"]: r for r in tables["PartsList"]}
    splits = {r["TileName"].replace(".png", ""): [int(r["X"]), int(r["Y"])] for r in tables["TileList"]}
    out = {}
    for c in mcb.load(os.path.join(app, "PartsInfo.mcb")).children:
        d = c.data
        name = cname(d)
        count = d[26]
        sockets = [list(struct.unpack_from("<2f", d, 27 + 8 * i)) for i in range(count)]
        assert 27 + 8 * count == len(d), name
        row = plist.get(name)
        tile = row["TileName"] if row else "-"
        if tile != "-":
            image, cell, split = tile.replace(".png", ""), int(row["No"]), splits[tile.replace(".png", "")]
        elif os.path.exists(os.path.join(app, name + ".png")):
            image, cell, split = name, 0, [1, 1]
        else:
            image, cell, split = None, 0, [1, 1]
        out[name] = {"type": d[24], "tileCnt": d[25], "sockets": sockets,
                     "image": image, "cell": cell, "split": split}
    return out


def machs(app, tables):
    mlist = {r["MachName"]: r for r in tables["MachList"]}
    out = {}

    def tree(chunk):
        return [{"part": cname(ch.data), "socket": ch.data[24], "flag": ch.data[25], "children": tree(ch)}
                for ch in chunk.children if ch.type == 4]

    for c in mcb.load(os.path.join(app, "MachInfo.mcb")).children:
        name = cname(c.data)
        hp_raw, exp_raw = struct.unpack_from("<II", c.data, 24)
        row = mlist.get(name)
        entry = {"tree": tree(c), "chunkHp": hp_raw, "chunkExp": exp_raw}
        if row:
            entry.update({
                "hp": int(row["HP"]) * 2,  # setHp: HP << 1
                "exp": int(num(row["EXP"])),
                "speed": float(row["Spd"]),
                "type": MACH_TYPES.get(row["Type"], 0),
                "refer": REFER_TYPES.get(row["Refer"], -1),
                "radius": int(num(row["Rad"])),
                "coinRate": int(num(row["Coin%"])),
                "coin": int(num(row["Coin"])),
                "itemRegen": None if row["ItemRegen"] in ("", "NULL") else row["ItemRegen"],
            })
        out[name] = entry
    return out


def fnum(text):
    """The original reads a missing number ('-' or empty) as 0."""
    try:
        return float(text)
    except ValueError:
        return 0.0


def weapons(tables):
    out = {}
    for r in tables["WeaponInfo"]:
        def text(key):
            v = r.get(key, "-").strip()
            return None if v in ("", "-") else v
        out[r["Parts"]] = {
            "wpnType": WPN_TYPES.get(r["Type"], 0),
            "type": r["Type"],
            "dmg": int(fnum(r["Dmg"])),
            "dmgRange": int(fnum(r["Range"])),
            "shotRange": int(fnum(r["ShtRng"])),
            "shotCnt": int(fnum(r["ShtCnt"])),
            "shotDly": fnum(r["ShtDly"]),
            "reloadDly": fnum(r["RldDly"]),
            "spd": fnum(r["Speed"]),
            "aimRate": fnum(r["AimRt"]),
            "sp1": fnum(r["sp1"]),
            "sp2": fnum(r["sp2"]),
            "uiTile": int(fnum(r["UiTile"])),
            "bulletTile": text("BltTile"),
            "effectType": EFFECT_TYPES.get(text("EffType") or "", 0),
            "effectTile": text("EffTile"),
            "shell": int(fnum(r["Shell"])),
            "explodeTile": text("ExplodeEff"),
            "explodeScale": fnum(r["ExplScl"]),
            "fireSound": text("FireSound"),
        }
    return out


def items(tables):
    out = {}
    for r in tables["ItemInfo"]:
        out[r["Code"]] = {k: r[k] for k in r}
    return out


def stages(app):
    out = {}
    for s in mcb.load(os.path.join(app, "MapInfo.mcb")).children:
        name = cname(s.data, 0, 32)
        spawners, walls = [], []
        for o in s.children:
            if o.type == 4:  # -[GobWorld readSpawner:]: name at +2, x and y (int16) at +0x12 and +0x14
                x, y = struct.unpack_from("<hh", o.data, 0x12)
                spawners.append({"name": cname(o.data, 2, 16), "x": x, "y": y})
            elif o.type == 3:  # -[GobWorld readColBox:]: int16 count, then that many float points
                (count,) = struct.unpack_from("<h", o.data, 0)
                walls.append([list(struct.unpack_from("<2f", o.data, 2 + 8 * i)) for i in range(count)])
                assert 2 + 8 * count == len(o.data)
        out[name] = {"spawners": spawners, "walls": walls}
    return out


def main(tables_dir, app, out_path):
    tables = {}
    for name in sorted(os.listdir(tables_dir)):
        if name.endswith(".txt") and not name.endswith(".plain.txt"):
            tables[name[:-4]] = read_table(os.path.join(tables_dir, name))
    data = {
        "parts": parts(app, tables),
        "machs": machs(app, tables),
        "weapons": weapons(tables),
        "items": items(tables),
        "stages": stages(app),
        "machBuildParts": tables["MachBuild_Parts"],
        "machBuildName": tables["MachBuild_Name"],
        # the ESpawn_NN tables, rows as they are (Dif 1-5: difficulty tier; anything else: a start time)
        "spawns": {name.split("_")[1].lstrip("0"): rows for name, rows in tables.items() if name.startswith("ESpawn_")},
        "spAttacks": tables["SpAttackList"],
        "baseUpgrades": tables["BaseUpgrade"],
    }
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, separators=(",", ":"))
    print("parts", len(data["parts"]), "machs", len(data["machs"]), "weapons", len(data["weapons"]),
          "stages", len(data["stages"]))


if __name__ == "__main__":
    main(*sys.argv[1:4])
