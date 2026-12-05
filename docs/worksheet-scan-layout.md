# Scannable worksheets – layout contract (version 1)

Printed worksheets (Epic #111) can be photographed with the app after filling them in by hand (Epic #120). The app
reads the sheet **without recognising its layout**: everything it needs follows from the QR code and the fixed
positions described here. Source of truth: `WorksheetScanLayout`; the app has a Kotlin twin. Both are tested against
`src/test/resources/worksheet-scan-layout-v1.json` (a copy lives in the app's test resources).

## Coordinates

PDF points (1/72 inch) on A4 (595.28 × 841.89), origin **top left**, y downwards.

## On every page

| Element | Position |
|---|---|
| Corner markers | solid black squares, 18 × 18, top left corners at (20, 20), (557.28, 20), (20, 803.89), (557.28, 803.89) – their centres give the perspective transform |
| QR code | 64 × 64 at (481.28, 80), error correction M, quiet zone of white around it |

## QR code content

`BMWS;v=<layout version>;t=<template>;id=<vehicle id>[;c=<cylinders>;vpc=<valves per cylinder>];p=<page>/<pages>[;s=<rows>]`

Examples: `BMWS;v=1;t=TIRES;id=7;p=1/1`, `BMWS;v=1;t=VALVE_CLEARANCE;id=42;c=8;vpc=4;p=2/3`,
`BMWS;v=1;t=CUSTOM;id=7;p=1/1;s=12:1.2,15:-3.0`.
Only the vehicle id and target value ids – no names, plates or other personal data. `c`/`vpc` only for
`VALVE_CLEARANCE`, `s` only for `CUSTOM`.

**Demo sheets (trial, backend#138):** while the account is in its trial (`accessStatus` `TRIAL`), every page carries
`BMWD;v=<layout version>;t=<template>[;c=…;vpc=…];p=<page>/<pages>` instead – same layout, but **no vehicle id**,
and the word "DEMO" below the code (baseline 22 pt below the code, outside its quiet zone). The app recognises the
prefix `BMWD` and explains that sheets printed during the trial cannot be scanned and have to be printed again after
the upgrade; it also refuses to scan while the account is in its trial or read-only, since the format is public.
Example: `BMWD;v=1;t=TIRES;p=1/1`. Households and paid accounts always get `BMWS`.

## Fields

- **Digits:** one box of 18 × 24 per digit, boxes directly next to each other; after the integer digits (if there are
  decimals) a gap of 8 holding the decimal separator of the owner's language. Integers are written right-aligned,
  decimals left-aligned; empty boxes count as nothing (integer) or zero (decimals).
- **Sign box (CUSTOM only):** a signed field starts with one more box of 18 × 24, shaded light grey, before the
  integer digits. It holds a minus sign for a negative value and stays empty otherwise.
- **Checkbox:** 16 × 16.
- Field ids map to the app's measurement drafts, e.g. `valves.<cylinder>.<INTAKE|EXHAUST>.<index>.measured|shimOld|shimNew`,
  `brakes.padFront`, `chain.cleaned`, `tires.dotRear`.
- Free-text findings (condition, brake fluid), the "ok" boxes, "engine cold"/"TDC checked" and the fill-in lines are
  printed but not part of the contract.

| Template | Fields (integer + decimal digits) |
|---|---|
| Valve clearance | per valve: measured 1+3, shim old 1+3, shim new 1+3 |
| Brakes | pad and disc thickness front/rear 2+2 |
| Chain | slack 2+1, wear length 3+1; checkboxes cleaned, lubricated |
| Tyres | pressure front/rear 1+2, tread 2+1, DOT 4 digits |
| Own target values (`CUSTOM`) | per target value `custom.<id>`, format from the QR code (see below) |

Valve clearance spreads over several pages: as many cylinder tables per page as fit (4 valves: 3, 3 valves: 3,
2 valves: 4); a cylinder is never split. The fill-in fields (date, mileage, …) follow the last table or get a page of
their own.

## Own target values (`CUSTOM`, Epic #192)

The rows depend on the vehicle, so the QR code of each page lists them: `s=<id>:[-]<integer digits>.<decimal digits>`
per row, comma-separated, in the order printed, e.g. `s=12:1.2,15:-3.0` (target value 12 with one integer and two
decimal digits, target value 15 with a sign box and three integer digits). With that the app knows every position
without asking the server, even if the target values were changed after printing.

- One table per page at the top of the content area (heading, header row, one row of 30 per target value), at most
  **8 rows per page**, so the QR code stays at version 8 or below; the fill-in fields follow the last table.
- The boxes sit in the "actual" column like on the check sheets (`left` = column start + 5, centred in the row).
- The server derives the format from the limits (`WorksheetScanLayout.CustomRow.of`): decimals none for whole-number
  limits, otherwise one more than the limits have (at most 3); integer digits those of the larger limit, one more if a
  limit is missing; a sign box if a limit is negative; at most 8 boxes. The app reads the format from the QR code and
  does not need this rule.

## Changing the layout

Any change of a position or size is a new layout version: raise `WorksheetScanLayout.VERSION`, regenerate the JSON
(`./mvnw test -Dtest=WorksheetScanLayoutTest -Dbm.writeScanLayout=true`, which writes the file of the new version),
copy it into the app and teach the app the new version – old printouts carry the old version and must stay readable.
