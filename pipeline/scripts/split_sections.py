#!/usr/bin/env python3
"""Split the chart layers into sections (sections.py), cutting features at the section lines.

Usage: split_sections.py WORKDIR
Reads WORKDIR/{depth,land,contour,coast}.geojsonl (the 250 m chart, detailed boxes already cut out), WORKDIR/zones.geojson
and WORKDIR/detail/<region>_<layer>.geojsonl; writes WORKDIR/sections/<id>/ with the same layers, the detailed
areas joined as detail_<layer>.geojsonl. Zones aren't cut: each goes whole into the section with most of it.
"""
import json
import os
import sys
from importlib.util import module_from_spec, spec_from_file_location

import shapely
from shapely.geometry import box, mapping, shape

here = os.path.dirname(os.path.abspath(__file__))


def load(name):
    spec = spec_from_file_location(name, os.path.join(here, f"{name}.py"))
    m = module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


sec = load("sections")
bm = load("build_metro")
DIM = {"Polygon": 2, "MultiPolygon": 2, "LineString": 1, "MultiLineString": 1, "Point": 0, "MultiPoint": 0}


def cut(f, area):
    """The feature's geometry inside area, as a list of parts of the same kind (empty if none)."""
    g = shape(f["geometry"])
    x0, y0, x1, y1 = g.bounds
    W, S, E, N = area.bounds
    if W <= x0 and x1 <= E and S <= y0 and y1 <= N:
        return [g]
    if x1 < W or x0 > E or y1 < S or y0 > N:
        return []
    dim = DIM[g.geom_type]
    g = shapely.make_valid(g).intersection(area)
    return [p for p in shapely.get_parts(g) if not p.is_empty and shapely.get_dimensions(p) == dim]


def feature(f, geom):
    out = {"type": "Feature", "properties": f.get("properties") or {}, "geometry": mapping(geom)}
    if "tippecanoe" in f:
        out["tippecanoe"] = f["tippecanoe"]
    return json.dumps(out, separators=(",", ":"))


def main():
    work = sys.argv[1]
    areas = {k: box(*v["bbox"]) for k, v in sec.SECTIONS.items()}
    outs = {k: os.path.join(work, "sections", k) for k in areas}
    for d in outs.values():
        os.makedirs(d, exist_ok=True)
    # The 250 m chart: cut along the section lines.
    for name in ("depth", "land", "contour", "coast"):
        files = {k: open(os.path.join(d, f"{name}.geojsonl"), "w") for k, d in outs.items()}
        counts = dict.fromkeys(areas, 0)
        with open(os.path.join(work, f"{name}.geojsonl")) as src:
            for line in src:
                line = line.strip("\x1e \n")
                if not line:
                    continue
                f = json.loads(line)
                if not f.get("geometry"):
                    continue
                for k, a in areas.items():
                    for p in cut(f, a):
                        files[k].write(feature(f, p) + "\n")
                        counts[k] += 1
        for fh in files.values():
            fh.close()
        print(f"{name}: {counts}", file=sys.stderr)
    # Zones are never cut: a cut would draw a false edge along the section line. Each goes whole into the section
    # with most of it (its tiles reach past the line); readers take zones from every section at a place.
    zones = json.load(open(os.path.join(work, "zones.geojson")))
    by_zone = {k: [] for k in areas}
    for f in zones["features"]:
        if not f.get("geometry"):
            continue
        g = shapely.make_valid(shape(f["geometry"]))
        share = {k: g.intersection(a).area for k, a in areas.items()}
        k = max(share, key=share.get)
        if share[k] > 0:
            by_zone[k].append(f)
            if sum(v > 0 for v in share.values()) > 1:
                print(f"zone across a section line, kept whole in {k}: {(f.get('properties') or {}).get('name')}", file=sys.stderr)
    for k, feats in by_zone.items():
        json.dump({"type": "FeatureCollection", "features": feats}, open(os.path.join(outs[k], "zones.geojson"), "w"))
        print(f"zones {k}: {len(feats)}", file=sys.stderr)
    # Detailed areas: each lies in one section.
    by_section = {k: [] for k in areas}
    for r, cfg in bm.REGIONS.items():
        by_section[sec.section_of(cfg["bbox"])].append(r)
    for k, regions in by_section.items():
        for layer in ("depth", "land", "water", "contour", "source", "coast"):
            with open(os.path.join(outs[k], f"detail_{layer}.geojsonl"), "w") as out:
                for r in regions:
                    p = os.path.join(work, "detail", f"{r}_{layer}.geojsonl")
                    if os.path.exists(p):
                        with open(p) as src:
                            for line in src:
                                out.write(line)
        print(f"detail {k}: {' '.join(regions) or 'none'}", file=sys.stderr)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main()
