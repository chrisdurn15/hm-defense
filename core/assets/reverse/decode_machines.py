"""Export machine and nested part records; unknown fields remain raw."""
import argparse
import json
from mcb import load, describe


def decode(path):
    root = load(path)
    if root.type != 2 or root.data:
        raise ValueError("Unexpected MachInfo root")

    def validate_part(part):
        if part.type != 4 or len(part.data) != 26:
            raise ValueError(f"Unexpected machine part at {part.offset}")
        for child in part.children:
            validate_part(child)

    for machine in root.children:
        if machine.type != 3 or len(machine.data) != 33:
            raise ValueError(f"Unexpected machine at {machine.offset}")
        for part in machine.children:
            validate_part(part)
    return [describe(machine) for machine in root.children]


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("path")
    args = parser.parse_args()
    print(json.dumps(decode(args.path), indent=2))
