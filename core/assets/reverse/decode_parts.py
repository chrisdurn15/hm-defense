"""Export part definitions without guessing their binary field meanings."""
import argparse
import json
from mcb import load, describe


def decode(path):
    root = load(path)
    if root.type != 0 or root.data:
        raise ValueError("Unexpected PartsInfo root")
    for part in root.children:
        if part.type != 1 or part.children:
            raise ValueError(f"Unexpected part at {part.offset}")
    return [describe(part) for part in root.children]


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("path")
    args = parser.parse_args()
    print(json.dumps(decode(args.path), indent=2))
