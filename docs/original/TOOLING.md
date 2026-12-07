# Decoding more of the original

All scripts are in `core/assets/reverse/disasm/`. They need `python3` and `llvm-objdump` (LLVM 14+), and the
owner's `.ipa` (not in the repo — ask for it).

## 1. Build the working files (once per machine, ~1 minute)

```sh
sh core/assets/reverse/disasm/setup.sh /path/to/MachDefense.ipa
```

Writes to `$HMD_WORK` (default `/tmp/hmd`; every script reads the same variable):

| File | What |
|---|---|
| `MachDefense` | the binary |
| `dis.txt` | Thumb disassembly (`llvm-objdump -d --triple=thumbv7-apple-ios --mattr=+vfp3,+neon`) |
| `ann2.txt` | the same, annotated: every `movw/movt/add pc` address load resolved to `sel <selector>`, `ivar _name`, `cfstr '...'`, `str '...'`, `classref`, or a float constant |
| `objc.txt` | Objective-C metadata (classes, ivars with offsets, methods with implementation addresses) |
| `stubs.txt` | imported functions by stub address (`sinf`, `atan2f`, `objc_msgSend`, ...) |
| `imps.json`, `methods.txt` | every method: `START END Class selector` (hex) |

## 2. Find and read a method

```sh
export HMD_WORK=/tmp/hmd; cd core/assets/reverse/disasm
grep -i 'installMach' $HMD_WORK/methods.txt        # -> 2f580 2f680 DlgBuildMach installMach:
python3 pd.py 0x2f580 0x2f680     # compact listing: folded 32-bit immediates (with float value), calls as ->call
python3 dec.py 0x2f580 0x2f680    # symbolic: CALL [receiver SEL selector] args, ivar stores, float math
python3 dump_fn.py 2f580 2f680 $HMD_WORK/MachDefense   # raw annotated lines with literal-pool floats resolved
python3 who.py 'sel installMach:' # which methods reference a pattern (callers of a selector, users of an ivar)
python3 clsref.py 0x<classref>    # class name behind a classref address
```

### Device branches

Much of the UI and world setup branches on `deviceType` (1 iPad, 2 iPhone, 3 retina iPhone). `devpath.py` follows
one device's path through a method and `dec.py` decodes just that path:

```sh
python3 devpath.py 25748 27668 3 > /tmp/p3.txt     # -[GuiGame init], retina iPhone
HMD_PATH=/tmp/p3.txt python3 dec.py 0x25748 0x27668
python3 devpath.py 25748 27668 1 > /tmp/p1.txt     # same for iPad, then diff the two decodes
```

Only branches on the deviceType result are decided; other conditionals fall through and loops are not followed.
`dec.py` sometimes loses a selector on a path (`CALL [r0 r1] 68f 188f`): read those spots with `dump_fn.py`.

## 3. Reading tips (learned the hard way)

- `objc_msgSend` is the stub at `0x5cf8c`: `r0` = receiver, `r1` = selector, `r2`, `r3`, then stack = arguments.
  Floats go in core registers too (soft-float calling convention), returned in `r0`.
- `movw`+`movt` build 32-bit constants; a value in `0x40000..0x70000` followed by `add rX, pc` is an address, not a
  number. `pd.py` folds the pair and prints the float interpretation — check both.
- VFP registers alias: `d0 = s0:s1`, `d1 = s2:s3`, `d2 = s4:s5`... A `vmul.f32 d2, d3, d2` works on the low `s`.
- `vcvt.s32.f32` truncates toward zero (like Kotlin `toInt()`, including +inf → Int.MAX_VALUE, NaN → 0).
- An ivar access is `ldr rX, [ivar offset var]` then `[self, rX]`: `ann2.txt` names the ivar.
- Methods of 4 bytes are empty (`bx lr`). Methods ≤ 20 bytes are getters/setters.
- Before saying a feature exists, check it has a caller (`who.py 'sel name'`). `addBot:X:Y:` has none.
- The game's `random()` sequence matters only statistically; use `ORandom`.

## 4. After porting

- Cite the method on the Kotlin function: `/** -[Class selector] */`.
- Run `HMD_WORK=/tmp/hmd python3 core/assets/reverse/disasm/gen_coverage.py` to refresh METHOD_INDEX.md.
- Update PORT_STATUS.md (move items out of "Not ported" / "Approximations").
- Push and build on CI (see `CLAUDE.md`).

## Data pipeline

See `core/assets/reverse/README.md`: `decode_tables.py` (tables), `build_game_data.py` (remake data +
`data/original/*.json`), `build_orig_data.py` (`data/orig/orig.json` for the port), `uncrush_png.py` (images),
`mcb.py` (chunk files).
