"""Print every Objective-C method as: START END Class selector (hex addresses, END exclusive).
Feed START END to pd.py / dec.py to read one method."""
import json
import os
WORK = os.environ.get("HMD_WORK", "/tmp/hmd")
imps = json.load(open(WORK + "/imps.json"))
for i, (a, c, s) in enumerate(imps):
    end = imps[i + 1][0] if i + 1 < len(imps) else a + 4
    print(f"{a:x} {end:x} {c} {s}")
