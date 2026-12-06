"""Build imps.json: sorted [address, class, selector] for every Objective-C method, from objc.txt."""
import json, re, sys
src, out = sys.argv[1], sys.argv[2]
imps, cls, name = [], None, None
for line in open(src):
    m = re.match(r"\s+name 0x[0-9a-f]+ (\S+)$", line)
    if m:
        # class names are indented less than method names
        if line.startswith("                     name"):
            cls = m.group(1)
        else:
            name = m.group(1)
        continue
    m = re.match(r"\s+imp 0x([0-9a-f]+)", line)
    if m and cls and name:
        imps.append([int(m.group(1), 16) & ~1, cls, name])
imps.sort()
json.dump(imps, open(out, "w"))
print(len(imps), "methods")
