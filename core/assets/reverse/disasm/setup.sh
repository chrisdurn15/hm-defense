#!/bin/sh
# Rebuild the disassembly working files from the original .ipa.
# Usage: sh setup.sh path/to/MachDefense.ipa   (needs llvm-objdump and python3)
# Output goes to $HMD_WORK (default /tmp/hmd). Every other script here reads from there.
set -e
IPA="$1"; WORK="${HMD_WORK:-/tmp/hmd}"; HERE="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$WORK"
unzip -oq "$IPA" -d "$WORK/ipa"
cp "$WORK/ipa/Payload/MachDefense.app/MachDefense" "$WORK/MachDefense"
B="$WORK/MachDefense"
llvm-objdump --macho --objc-meta-data "$B" > "$WORK/objc.txt"
llvm-objdump --macho --indirect-symbols "$B" | awk '/^0x/ {print $1, $2, $3}' > "$WORK/stubs.txt"
llvm-objdump -d --no-show-raw-insn --triple=thumbv7-apple-ios --mattr=+vfp3,+neon "$B" 2>/dev/null > "$WORK/dis.txt"
( cd "$WORK" && python3 "$HERE/annotate.py" "$B" "$WORK/dis.txt" > "$WORK/ann2.txt" )
python3 "$HERE/make_imps.py" "$WORK/objc.txt" "$WORK/imps.json"
python3 "$HERE/list_methods.py" > "$WORK/methods.txt"
echo "done: $WORK"
