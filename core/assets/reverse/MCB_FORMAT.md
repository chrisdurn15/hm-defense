# MCB format: structural verification (v1.0.3)

Scope: the three MCB files from the supplied Heavy MACH: Defense v1.0.3 IPA.
The structure below was independently checked by parsing every byte of all
three files. This does not establish the semantics of unnamed payload fields.

## QChunk serialization

All integers below are unsigned 32-bit little-endian.

| Offset relative to chunk | Field |
| --- | --- |
| 0 | Declared size (advisory; not a reliable serialized length) |
| 4 | Chunk type |
| 8 | Payload byte count N |
| 12 | N payload bytes |
| 12 + N | Child count |
| 16 + N | Recursively serialized children |

The root size fields differ from the observed file lengths:

| File | Declared | Actual | Root type | Direct children |
| --- | ---: | ---: | ---: | ---: |
| MachInfo.mcb | 20043 | 20134 | 2 | 126 |
| PartsInfo.mcb | 28930 | 28997 | 0 | 463 |
| MapInfo.mcb | 27708 | 28288 | 0 | 80 |

Each root has an empty payload. Advance by payload length and child count,
not the declared size. Reject truncation, impossible child counts, excessive
nesting, and trailing bytes. The 256-level depth cap is a defensive parser
decision, not a verified original game limit.

## Machine records

The 126 direct children are type 3, with 33 payload bytes and one direct
type-4 child each. Across all machines there are 332 type-4 records, each
with 26 payload bytes. Type-4 records can contain further type-4 records.
Both record types start with null-terminated ASCII names at offset zero.

## Part records

PartsInfo contains 463 type-1 leaf records with unique null-terminated
ASCII names. Observed payload lengths and counts:

| Bytes | Count |
| ---: | ---: |
| 35 | 37 |
| 43 | 258 |
| 51 | 129 |
| 59 | 27 |
| 67 | 3 |
| 75 | 1 |
| 83 | 3 |
| 91 | 1 |
| 99 | 4 |

Do not interpret bytes following a name as a string continuation.
Their meanings, including the possible presence of padding or stale bytes,
are not yet verified. The exporters preserve the complete payload as hex.

## Reproduction

Extract the three MCB files locally from an authorized copy of the IPA.
From this directory:

    python decode_machines.py /path/to/MachInfo.mcb > /tmp/machines.json
    python decode_parts.py /path/to/PartsInfo.mcb > /tmp/parts.json
    python -m unittest -v test_mcb
    MCB_DIR=/path/to/extracted/app python -m unittest -v test_mcb

The optional original-file test verifies all three files and their counts.
No original binary, extracted data, or generated JSON is included in this
change. No game runtime code is changed.

## Still unknown

Field offsets and meanings beyond names and chunk headers; attachment
coordinates; transforms and rotation; animation state and timing; weapon
origins and rendering order. Verify against the executable's loading and
update routines before using these fields in gameplay.
