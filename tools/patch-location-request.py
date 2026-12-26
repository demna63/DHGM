#!/usr/bin/env python3
"""DHGM: მდებარეობის ნებაყოფლობითი მოთხოვნის შედეგი — ATAKActivity.onRequestPermissionsResult.

overlay-ის Permissions.java მდებარეობას ცალკე კოდით (DHGM_LOCATION_REQUEST_ID) ითხოვს,
რადგან upstream-ის LOCATION_REQUEST_ID-ის handler-ი უარზე მოთხოვნას უსასრულოდ იმეორებს.
აქ შედეგზე (თანხმობა თუ უარი) activity wait mode-იდან გამოდის — onCreate(null),
upstream-ის REQUEST_ID-ის ნაკადის ანალოგიით.

იდემპოტენტური; ნიმუშის დაკარგვაზე ხმამაღლა ვარდება.

    python3 tools/patch-location-request.py <ATAKActivity.java>
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "DHGM: optional location request"

ANCHOR = """        super.onRequestPermissionsResult(requestCode, permissions,
                grantResults);
"""

INSERT = """
        // ==== %(m)s ====
        // Permissions.requestLocationOnce() — ნებაყოფლობითი; უარზეც ჩატვირთვა გრძელდება.
        if (requestCode == Permissions.DHGM_LOCATION_REQUEST_ID) {
            Log.d(TAG, "DHGM: location permission "
                    + (Permissions.onRequestPermissionsResult(
                            Permissions.LOCATION_REQUEST_ID, permissions,
                            grantResults) ? "granted" : "not granted"));
            onCreate(null);
            return;
        }
        // ==== /%(m)s ====
""" % {"m": MARKER}


def patch(path: Path) -> bool:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        return False
    if text.count(ANCHOR) != 1:
        raise SystemExit("✗ onRequestPermissionsResult-ის ნიმუში ვერ ვიპოვე (upstream შეიცვალა): %s"
                         % path)
    path.write_text(text.replace(ANCHOR, ANCHOR + INSERT, 1), encoding="utf-8")
    return True


def main() -> int:
    if len(sys.argv) != 2:
        print("usage: patch-location-request.py <ATAKActivity.java>", file=sys.stderr)
        return 1
    path = Path(sys.argv[1])
    if not path.is_file():
        raise SystemExit("✗ %s ვერ მოიძებნა — ATAK-ის ხე შეიცვალა" % path)
    print("  ✓ location request handler %s: %s"
          % ("დაიდო" if patch(path) else "უკვე დადებულია", path))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
