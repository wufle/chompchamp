#!/usr/bin/env python3
"""Chart sections: each is its own download (out/<id>.pmtiles) for one stretch of coast, with everything for it: the
250 m chart, the detailed areas inside it and the fishing zones. Neighbours meet at a line and never overlap, so the
app and planner can show any set of them together. Each detailed area (REGIONS in build_metro.py) lies in one section.

A chart's metadata name is "ChompChamp chart <id>"; the app and planner take the section from it. The old single
chart ("ChompChamp WA chart", before sections) counts as section "wa", which the "wa-..." sections replace.

Usage: sections.py --list          prints the ids
       sections.py --title ID      prints its title
"""
import sys

# (west, south, east, north). WA stops at the NT and SA borders (129 E) so later states can join on.
SECTIONS = {
    "wa-north": dict(title="WA north: Shark Bay to the Kimberley", bbox=(112.0, -27.0, 129.0, -13.0)),
    "wa-south": dict(title="WA south: Kalbarri to Esperance and the SA border", bbox=(112.0, -36.0, 129.0, -27.0)),
}


def section_of(bbox):
    """The section a box lies in (it must lie wholly in one)."""
    w, s, e, n = bbox
    for k, v in SECTIONS.items():
        W, S, E, N = v["bbox"]
        if W <= w and e <= E and S <= s and n <= N:
            return k
    raise SystemExit(f"box {bbox} is not inside one chart section")


if __name__ == "__main__":
    if sys.argv[1:] == ["--list"]:
        print(" ".join(SECTIONS))
    elif len(sys.argv) == 3 and sys.argv[1] == "--title":
        print(SECTIONS[sys.argv[2]]["title"])
    else:
        sys.exit(__doc__)
