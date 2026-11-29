#!/usr/bin/env python3
"""Detailed charts for the areas in REGIONS, each replacing the 250 m chart inside its box. Two kinds:

  detail  about 10 m, around harbours and towns with WA DoT surveys (metro: Two Rocks to Preston Beach, with the
          Swan/Canning rivers and the Peel-Harvey estuary; kalbarri; dongara; geraldton; abrolhos; jurien; lancelin;
          geographe; augusta; albany; bremer; hopetoun; esperance)
  shelf   about 25 m, the continental shelf between them: the west coast from the AusBathyTopo 30 m grid, and the
          survey areas off Cape Leeuwin, Bremer Bay and Cape Arid. A shelf box leaves out the detail boxes inside it.

Sources:
  * WA Department of Transport 5 m composite grids (DOT-022) and point soundings (DOT-021), CC BY 4.0.
    Heights are AHD (close to mean sea level). Soundings are in the MGA zone of their area (49 to 51).
  * AusSeabed survey grids (SURVEYS): Geoscience Australia and Australian Hydrographic Office multibeam, CC BY 4.0,
    all to mean sea level (EGM2008 for Recherche). Where two overlap, the shallower wins. Every region uses all of
    them, and the 30 m grid, where they reach.
  * AusBathyTopo 30m (Perth) 2026, Geoscience Australia, CC BY 4.0 (28 to 34 S, west of 116 E). Its LiDAR and
    multibeam cells count as survey; the rest of it is the base. Read a window at a time from the zip online.
  * OpenStreetMap coastline, breakwaters, groynes, jetties, rocks and islets, and river/harbour outlines, ODbL 1.0
  * WA Department of Transport Coastal Infrastructure (DOT-020): breakwaters, groynes, jetties and wharves, CC BY 4.0
  * AusBathyTopo 250 m (already clipped to WA) where there is nothing better, sea only

Depth is never made up for rivers and harbours: water with no soundings nearby is drawn as
water but gets no depth band, so the app reports no depth there.

Where a box meets the 250 m chart, depths fade into it so the two meet. Where it meets another box, both fade
into the same reference surface (the 30 m or 250 m grid with the AusSeabed surveys on top), so they meet too.

Usage: build_metro.py BASE_DEM.tif WORKDIR REGION     build_metro.py --list   (prints the region names)
Outputs in WORKDIR/detail: <region>_depth / _contour / _source / _land / _water .geojsonl, and <region>_check.json
(measured depths to compare with the finished chart: check_chart.mjs).
"""
import json
import os
import re
import sys
import time
import urllib.parse
import urllib.request
import zipfile

import contourpy
import numpy as np
import rasterio
import rasterio.features
import rasterio.windows
from rasterio import Affine
from rasterio.features import rasterize
from rasterio.transform import from_origin
from rasterio.warp import Resampling, reproject, transform as warp_xy
from scipy import ndimage
from scipy.interpolate import LinearNDInterpolator, NearestNDInterpolator
import shapely
from shapely.geometry import LineString, MultiPolygon, Polygon, box, mapping
from shapely.ops import linemerge, polygonize, unary_union

ABT30 = ("/vsizip//vsicurl/https://files.ausseabed.gov.au/survey/AusBathyTopo_Perth_2026_30m.zip/"
         "AusBathyTopo_Perth_2026_30m/AusBathyTopo_Perth_2026_30m_MSL_{}.tif")
AUSSEABED = "https://files.ausseabed.gov.au/survey"
CANYONS = (f"{AUSSEABED}/BremerLeeuwinAndPerthCanyons-Bathymetry-2m-64m-2020.zip",
           "Bremer_Leeuwin_and_Perth_Canyons_Bathymetry_{}_2020_2m_-_64m_MSL_cog.tif",
           "Bremer, Leeuwin and Perth canyons survey 2020 (RV Falkor and Geoscience Australia, multibeam, {})")
# AusSeabed survey grids: (zip, GeoTIFF in it, label for the source layer). All CC BY 4.0, multibeam, mean sea level.
# Checked against the overlapping grids (median difference): Geographe matches the DoT grids it includes (0.0 m) and
# the 30 m grid (0.1 m); Cape Leeuwin matches the 30 m grid (0.0 m); South-west Corner is 0.3 m shallower than both;
# Recherche is 0.1 to 0.5 m deeper than the DoT grid at Esperance harbour (few cells, a dredged area).
SURVEYS = {
    "geographe": (f"{AUSSEABED}/Geographe_Marine_Park_Bathymetry_2018_5m.zip", "Geographe_Marine_Park_Bathymetry_2018_5m_cog.tif",
                  "Geographe Marine Park 5 m grid 2018 (Geoscience Australia, multibeam and LiDAR)"),
    "swcorner": (f"{AUSSEABED}/SouthWestCornerMarinePark-Bathymetry-5m-2021.zip", "Southwest_Corner_Marine_Park_Bathymetry_2021_5m_MSL_cog.tif",
                 "South-west Corner Marine Park survey 2020-21 (Geoscience Australia, multibeam, 5 m)"),
    "leeuwin": (f"{AUSSEABED}/CapeLeeuwinWA-HIPP-SI-1031-Bathymetry-30m-2022.zip", "SI1031_20220015S_CapeLeeuwinWA_30m_epsg4326_MSL_20231220.tiff",
                "Cape Leeuwin hydrographic survey 2022-23 for the Australian Hydrographic Office (multibeam, 30 m)"),
    "rech03": (f"{AUSSEABED}/RechercheArchipelago-Bathymetry-2m-2003.zip", "Recherche_Archipelago_Bathymetry_2003_2m_MSL_cog.tif",
               "Recherche Archipelago survey 2003 (Geoscience Australia and Curtin University, multibeam, 2 m)"),
    "rech05": (f"{AUSSEABED}/RechercheArchipelago-2m-2005.zip", "Recherche_Archipelago_Bathymetry_2005_2m_MSL_cog.tif",
               "Recherche Archipelago survey 2005 (Geoscience Australia and Curtin University, multibeam, 2 m)"),
    # The zip's other copy (AHO_SI1054_30m_MSL_WGS84.tiff) is labelled Web Mercator by mistake and lands in France.
    "pasley": (f"{AUSSEABED}/CapePasleyToPollockReef-Bathymetry-HIPP-SI-1054-30m-2025.zip",
               "CapePasleytoPollockReef_SI1054_epsg3857_Bathymetry_SI51_Depth_30m_2025_cog.tiff",
               "Cape Pasley to Pollock Reef hydrographic survey 2025 for the Australian Hydrographic Office (multibeam, 30 m)"),
    **{f"canyons{n}": (CANYONS[0], CANYONS[1].format(f"{res}_{n}"), CANYONS[2].format(res.replace("m", " m")))
       for n, res in ((1, "3m"), (2, "64m"), (3, "7m"), (5, "64m"), (6, "11m"), (9, "2m"))},
}
REGIONS = {
    # ---- detail: about 10 m, around the DoT surveys ----
    "metro": dict(
        bbox=(115.40, -32.90, 116.02, -31.42),
        rasters=["TwoRocks", "OceanReef", "Rottnest", "Warnbro", "CockburnSound", "Perth", "Dawesville", "Yalgorup"],
        # MH: Mandurah; DV: Dawesville and Peel Inlet; HL Hillarys; NR off Scarborough; UR Quinns Rocks, Mindarie;
        # TR Two Rocks; SE Guilderton (most of it is in the lancelin box). A file only adds the soundings inside the box.
        points=["SC", "CS", "FR", "WB", "MH", "DV", "HL", "NR", "UR", "TR", "SE"], sea_gap_m=80),
    # The 30 m grid stops at 28 S, so north of that (Kalbarri itself) only the river entrance and a few
    # offshore soundings beat the 250 m grid. Sounding lines along the coast to the south are ~500 m apart.
    "kalbarri": dict(
        bbox=(114.05, -28.45, 114.55, -27.60),
        rasters=["Kalbarri"],
        points=["KL", "PG"],                            # KL: Kalbarri; PG: Port Gregory, Horrocks, Bowes
        sea_gap_m=1200),
    # Cliff Head to Seven Mile Beach. Airborne LiDAR covers almost all of the nearshore here and agrees with the
    # DoT soundings (1991-2011) to about 0.5 m, so it wins over depths interpolated between sounding lines.
    "dongara": dict(
        bbox=(114.72, -29.60, 115.05, -29.05),
        rasters=["PortDenison"],
        points=["PD", "FP", "GN"],                      # PD: Port Denison and Dongara; FP: south to Cliff Head
        sea_gap_m=1200, lidar_first=True),
    "abrolhos": dict(                                   # Houtman Abrolhos: Wallabi, Easter and Pelsaert groups
        bbox=(113.45, -29.10, 114.05, -28.20), rasters=[], points=["AB"], sea_gap_m=1200, lidar_first=True),
    "geraldton": dict(                                  # Horrocks to Flat Rock, with Champion Bay
        bbox=(114.30, -29.05, 114.95, -28.45), rasters=["Geraldton"], points=["GN", "PG"],
        sea_gap_m=1200, lidar_first=True),
    "jurien": dict(                                     # Leeman, Green Head, Jurien Bay, Cervantes
        bbox=(114.80, -31.00, 115.40, -29.80), rasters=["Jurien", "Lancelin"], points=["LM", "GH", "JU", "CE", "LA"],
        sea_gap_m=1200, lidar_first=True),
    "lancelin": dict(                                   # Lancelin, Ledge Point, Seabird, Guilderton
        bbox=(115.15, -31.42, 115.65, -31.00), rasters=["Lancelin"], points=["LA", "LP", "SE"],
        sea_gap_m=1200, lidar_first=True),
    "geographe": dict(                                  # Preston Beach to Cape Naturaliste: Bunbury, Geographe Bay
        bbox=(114.90, -33.70, 115.80, -32.90),
        rasters=["Yalgorup", "Binningup", "Bunbury", "Capel", "Busselton", "Naturaliste"],
        points=["BU", "BS"], sea_gap_m=400),
    "augusta": dict(                                    # Hamelin Bay, Cape Leeuwin, Augusta, Flinders Bay, Hardy Inlet
        bbox=(114.95, -34.50, 115.50, -33.95), rasters=["Augusta"], points=["AU"], sea_gap_m=1200),
    # South of 34 S there is no 30 m grid: the AusSeabed surveys and soundings over the 250 m grid.
    "albany": dict(                                     # Walpole, Peaceful Bay, Denmark, Albany, King George Sound
        bbox=(116.55, -35.20, 118.35, -34.82), rasters=["Albany"], points=["WL", "PB", "DM", "AL"], sea_gap_m=1200),
    "bremer": dict(
        bbox=(119.25, -34.75, 119.80, -34.30), rasters=[], points=["BB"], sea_gap_m=1200),
    "hopetoun": dict(
        bbox=(120.00, -34.15, 120.35, -33.88), rasters=[], points=["HT"], sea_gap_m=1200),
    "esperance": dict(                                  # Esperance Bay and the inner Recherche Archipelago
        bbox=(121.75, -34.15, 122.70, -33.78), rasters=["Esperance"], points=["ES"], sea_gap_m=1200),
    # ---- shelf: about 25 m, out past the shelf edge ----
    "shelf_north": dict(bbox=(113.30, -29.80, 115.10, -28.00), shelf=True),
    "shelf_central": dict(bbox=(114.10, -31.42, 115.70, -29.80), shelf=True),
    "shelf_south": dict(bbox=(114.50, -34.00, 115.80, -31.42), shelf=True),
    "shelf_leeuwin": dict(bbox=(114.40, -35.20, 115.60, -34.00), shelf=True),
    "shelf_bremer": dict(bbox=(118.10, -35.70, 120.40, -34.50), shelf=True),
    "shelf_arid": dict(bbox=(123.20, -34.65, 123.75, -33.85), shelf=True),
}
ABT30_BBOX = (110.0, -34.0, 116.0, -28.0)
for _r in REGIONS.values():
    _r.setdefault("rasters", []); _r.setdefault("points", [])
    _r.setdefault("sea_gap_m", 1200); _r.setdefault("shelf", False)
    # About 25 m or 10 m. Every box edge (a multiple of 0.01 degree) falls on a cell edge, so neighbouring boxes
    # sample the shared grids at the same places and meet without a step.
    _r.setdefault("res", 0.00025 if _r["shelf"] else 0.0001)
    # Every region uses every AusSeabed survey and the 30 m grid where they reach: where two boxes meet, both then
    # fade into the same surface.
    _w, _s, _e, _n = _r["bbox"]
    _r["surveys"] = list(SURVEYS)
    _r["abt30"] = _w < ABT30_BBOX[2] and _e > ABT30_BBOX[0] and _s < ABT30_BBOX[3] and _n + 0.004 > ABT30_BBOX[1]
BOXES = [r["bbox"] for r in REGIONS.values()]
DETAIL_BOXES = [r["bbox"] for r in REGIONS.values() if not r["shelf"]]


def own_area(name):
    """The part of the region's box it writes: a shelf box leaves out the detail boxes inside it."""
    area = box(*REGIONS[name]["bbox"])
    if REGIONS[name]["shelf"]:
        area = area.difference(unary_union([box(*b) for b in DETAIL_BOXES]))
    return area


def _check_boxes():
    """Boxes of the same kind must not overlap, or both would draw there."""
    for kind in (True, False):
        bs = [(k, box(*r["bbox"])) for k, r in REGIONS.items() if r["shelf"] == kind]
        for i, (a, ga) in enumerate(bs):
            for b, gb in bs[i + 1:]:
                if ga.intersection(gb).area > 1e-9:
                    raise SystemExit(f"regions {a} and {b} overlap")


_check_boxes()
PAD = 0.004           # build slightly larger, then clip to the box
EDGE_OUT_M = 1500     # fade into the 250 m chart over this distance at the edge of the detailed areas
EDGE_NB_M = 500       # and into the shared reference surface where two boxes meet
S3 = "https://s3-ap-southeast-2.amazonaws.com/transport.wa/Bathymetry"
MAX_GAP_M = 80        # no depth further than this from a real sounding in rivers and harbours
OVERPASS = ["https://overpass-api.de/api/interpreter", "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter"]
UA = {"User-Agent": "chompchamp-pipeline/0.1"}

# dmin/dmax bands and contour levels (metres). FINE contours only appear when zoomed in.
# The last band runs to 12000 like the 250 m chart's (the shelf boxes reach the abyss), or deep water would be blank.
BANDS = [0, 1, 2, 3, 4, 5, 6, 8, 10, 12, 15, 20, 25, 30, 40, 50, 60, 80, 100, 150, 200, 300, 500, 1000, 12000]
LINES = [2, 5, 10, 15, 20, 25, 30, 40, 50, 60, 80, 100, 150, 200, 250, 300, 400, 500, 750, 1000, 1500, 2000, 3000, 4000, 5000]
FINE = [1, 3, 4, 6, 8, 12, 18]
# Every 5 m over the fishing grounds of the shelf, where reef lumps and drop-offs are a few metres high: zoomed in only.
MID = [35, 45, 55, 65, 70, 75, 85, 90, 95]


def log(*a):
    print(time.strftime("%H:%M:%S"), *a, file=sys.stderr, flush=True)


def download(url, path):
    if os.path.exists(path) and os.path.getsize(path) > 0:
        return path
    for attempt in range(4):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=300) as r, \
                    open(path + ".part", "wb") as fh:
                while chunk := r.read(1 << 20):
                    fh.write(chunk)
            os.replace(path + ".part", path)
            return path
        except Exception as e:  # noqa: BLE001
            if attempt == 3:
                raise
            log("retry", url, e)
            time.sleep(10 * (attempt + 1))


def fetch_osm(path, bbox):
    if os.path.exists(path):
        return json.load(open(path))["elements"]
    w, s, e, n = bbox
    m = 0.1
    b = f"{s - m},{w - m},{n + m},{e + m}"
    q = f"""[out:json][timeout:300];
(way["natural"="coastline"]({b});
 way["natural"="water"]["water"~"^(river|harbour|canal|bay)$"]({b});
 relation["natural"="water"]["water"~"^(river|harbour|canal|bay)$"]({b});
 way["natural"="water"][!"water"]({b});
 relation["natural"="water"][!"water"]({b});
 way["waterway"="dock"]({b});
 way["man_made"~"^(breakwater|groyne|pier)$"]({b});
 way["natural"="bare_rock"]({b});
 way["place"~"^(island|islet)$"]({b});
 relation["place"~"^(island|islet)$"]({b});
);out geom;"""
    tries = 3 * len(OVERPASS)
    for attempt in range(tries):
        url = OVERPASS[attempt % len(OVERPASS)]
        try:
            req = urllib.request.Request(url, data=urllib.parse.urlencode({"data": q}).encode(), headers=UA)
            with urllib.request.urlopen(req, timeout=360) as r:
                d = json.load(r)
            if not any(x["tags"].get("natural") == "coastline" for x in d["elements"]):
                raise RuntimeError("no coastline in Overpass reply")
            json.dump(d, open(path, "w"))
            return d["elements"]
        except Exception as ex:  # noqa: BLE001
            if attempt == tries - 1:
                raise
            log("Overpass retry", url, ex)
            time.sleep(20)


DOT_CI = ("https://public-services.slip.wa.gov.au/public/rest/services/SLIP_Public_Services/Infrastructure_and_Utilities/"
          "MapServer/34/query")
# Coastal Infrastructure DOT (DOT-020): breakwaters, offshore breakwaters, groynes, jetties and wharves. Seawalls are on
# the shore, and bridges are passed under.
DOT_CI_TYPES = ("BKW", "OBW", "GRN", "JET", "WHF")


def fetch_dot_structures(path, bbox):
    """DoT coastal structures in the box -> polygons. Kept in the region's raw folder like the OSM download."""
    if not os.path.exists(path):
        w, s, e, n = bbox
        m = 0.01
        feats, off = [], 0
        while True:
            q = {"where": "structype IN (%s)" % ",".join(f"'{t}'" for t in DOT_CI_TYPES),
                 "geometry": f"{w - m},{s - m},{e + m},{n + m}", "geometryType": "esriGeometryEnvelope", "inSR": "4326",
                 "spatialRel": "esriSpatialRelIntersects", "outFields": "structype,assetdesc,status", "outSR": "4326",
                 "f": "geojson", "resultOffset": off, "resultRecordCount": 1000}
            for attempt in range(4):
                try:
                    req = urllib.request.Request(DOT_CI + "?" + urllib.parse.urlencode(q), headers=UA)
                    with urllib.request.urlopen(req, timeout=120) as r:
                        got = json.load(r)
                    if "features" not in got:
                        raise RuntimeError(str(got)[:200])
                    break
                except Exception as ex:  # noqa: BLE001
                    if attempt == 3:
                        raise
                    log("DoT structures retry", ex)
                    time.sleep(10 * (attempt + 1))
            feats += got["features"]
            if len(got["features"]) < 1000:
                break
            off += len(got["features"])
        json.dump({"type": "FeatureCollection", "features": feats}, open(path, "w"))
    out = []
    for f in json.load(open(path))["features"]:
        st = ((f.get("properties") or {}).get("status") or "").lower()
        # Only what is still there (DoT's records are from 2012-14).
        if not f.get("geometry") or st in ("removed", "decommissioned", "preliminary"):
            continue
        g = shapely.geometry.shape(f["geometry"]).buffer(0)
        if not g.is_empty:
            out.append(g)
    log("DoT breakwaters, groynes, jetties and wharves", len(out))
    return unary_union(out) if out else Polygon()


def ring(geom):
    return [(p["lon"], p["lat"]) for p in geom if p]


def polys_of(g):
    if g.is_empty:
        return []
    if g.geom_type == "Polygon":
        return [g]
    return [p for p in getattr(g, "geoms", []) for p in polys_of(p)]


def osm_shapes(elements, frame):
    """-> (land incl. rivers as holes, river/harbour water) clipped to frame."""
    coast, water, untagged, walls, piers, rocks = [], [], [], [], [], []
    for el in elements:
        t = el.get("tags", {})
        if t.get("man_made") in ("breakwater", "groyne", "pier"):
            if el["type"] == "way":
                c = ring(el.get("geometry", []))
                if len(c) > 1:
                    (piers if t["man_made"] == "pier" else walls).append(c)
            continue
        # Rocks and islets mapped as an area but not as coastline (Sugar Loaf Rock): land too. Islands that are
        # coastline already are land; adding their outline again changes nothing.
        if t.get("natural") != "coastline" and (t.get("natural") == "bare_rock" or t.get("place") in ("island", "islet")):
            g = area_shape(el)
            if not g.is_empty:
                rocks.append(g)
            continue
        # natural=water with no water=* is a marina, canal estate or harbour basin (Mandurah), or a lake:
        # kept only where it joins the sea or a river, below.
        bare = t.get("natural") == "water" and "water" not in t
        if bare and t.get("intermittent") == "yes":
            continue
        into = untagged if bare else water
        if el["type"] == "way" and t.get("natural") == "coastline":
            c = ring(el["geometry"])
            if len(c) > 1:
                coast.append(LineString(c))
        elif el["type"] == "way":
            c = ring(el.get("geometry", []))
            if len(c) > 3 and c[0] == c[-1]:
                into.append(Polygon(c).buffer(0))
        elif el["type"] == "relation":
            into.append(area_shape(el))
    # Coastline ways have land on their LEFT. Cut the frame into faces, then let each face
    # be voted land or sea by points just either side of the coastline segments.
    clipped = unary_union([c.intersection(frame) for c in coast])
    faces = list(polygonize(unary_union([clipped, frame.exterior])))
    tree = shapely.STRtree(faces)
    votes = np.zeros(len(faces))
    eps = 2e-6
    for c in coast:
        xy = np.asarray(c.coords)
        d = np.diff(xy, axis=0)
        ln = np.hypot(d[:, 0], d[:, 1])
        keep = ln > 0
        mid = ((xy[:-1] + xy[1:]) / 2)[keep]
        nrm = np.stack([-d[keep, 1], d[keep, 0]], 1) / ln[keep, None]
        for side, vote in ((eps, 1), (-eps, -1)):
            pts = shapely.points(mid + nrm * side)
            _, fi = tree.query(pts, predicate="within")
            np.add.at(votes, fi, vote)
    land = unary_union([f for f, v in zip(faces, votes) if v > 0])
    log("coast faces", len(faces), "land", int((votes > 0).sum()), "undecided", int((votes == 0).sum()))
    if land.is_empty:
        raise RuntimeError("no land found from OSM coastline")
    inland = unary_union([w for w in water if not w.is_empty]).intersection(frame).intersection(land)
    sea = frame.difference(land)
    # Untagged water that touches the sea or a river (a few passes: canal -> marina -> river).
    reach = unary_union([sea, inland]).buffer(0.00002)
    left = [u for u in untagged if not u.is_empty and u.intersects(frame)]
    for _ in range(4):
        joined = [u for u in left if u.intersects(reach)]
        if not joined:
            break
        left = [u for u in left if not u.intersects(reach)]
        add = unary_union(joined).intersection(frame).intersection(land)
        inland = unary_union([inland, add])
        reach = unary_union([reach, add.buffer(0.00002)])
        log("untagged water joined", len(joined))
    # Only water that a boat can reach from the sea: drop isolated ponds and canals.
    parts = polys_of(inland.buffer(0.00025))
    connected = unary_union([p for p in parts if p.intersects(sea)])
    inland = inland.intersection(connected)
    # Breakwaters, groynes, jetties and wharves mapped only as man_made=*, not as coastline, are land too: a boat
    # can't go through them. Added after the harbour water is cut out, so a wall inside a harbour polygon stays.
    walls = wall_shapes(walls).intersection(frame)
    piers = wall_shapes(piers, PIER_HALF_M).intersection(frame)
    rocks = unary_union(rocks).intersection(frame) if rocks else Polygon()
    for what, g in (("breakwaters and groynes", walls), ("jetties", piers), ("rocks and islets", rocks)):
        if not g.is_empty:
            log(what, len(polys_of(g)))
    return unary_union([land.difference(inland), walls, piers, rocks]), inland, sea


def area_shape(el):
    """A closed way or a multipolygon relation (outer minus inner rings) -> polygon, or empty."""
    if el["type"] == "way":
        c = ring(el.get("geometry", []))
        return Polygon(c).buffer(0) if len(c) > 3 and c[0] == c[-1] else Polygon()
    rings = {"outer": [], "inner": []}
    for mem in el.get("members", []):
        if mem["type"] == "way" and mem.get("geometry"):
            c = ring(mem["geometry"])
            if len(c) > 1:
                rings["inner" if mem.get("role") == "inner" else "outer"].append(LineString(c))
    outer = unary_union(list(polygonize(unary_union(rings["outer"])))) if rings["outer"] else Polygon()
    inner = unary_union(list(polygonize(unary_union(rings["inner"])))) if rings["inner"] else Polygon()
    return outer.difference(inner).buffer(0)


WALL_HALF_M = 6   # a breakwater mapped as a line becomes a strip 12 m wide (most are 10 to 30 m at the waterline)
PIER_HALF_M = 3   # a jetty or pontoon mapped as a line: 6 m wide


def wall_shapes(ways, half_m=WALL_HALF_M):
    """man_made=breakwater/groyne/pier ways -> land. A closed way is an area unless it is a thin ring around a basin
    (its area much more than its outline times a wall's width); anything else is a line, widened."""
    out = []
    for c in ways:
        lat = np.radians(np.mean([p[1] for p in c]))
        half = half_m / 111320
        line = LineString(c)
        if len(c) > 3 and c[0] == c[-1]:
            poly = Polygon(c).buffer(0)
            area_m2 = poly.area * 111320 ** 2 * np.cos(lat)
            if not poly.is_empty and area_m2 < line.length * 111320 * 40:
                out.append(poly.union(line.buffer(half / 4)))
                continue
        out.append(line.buffer(half))
    return unary_union(out) if out else Polygon()


AREAS = {"SC": "Swan and Canning rivers", "CS": "Cockburn Sound", "FR": "Fremantle", "WB": "Warnbro Sound",
         "MH": "Mandurah", "DV": "Dawesville and Peel Inlet", "KL": "Kalbarri", "PG": "Port Gregory area",
         "RT": "Rottnest", "RK": "Rockingham", "JB": "Jervoise Bay", "PD": "Port Denison and Dongara",
         # Codes named after the places closest to their soundings.
         "HL": "Hillarys", "NR": "off Scarborough", "UR": "Quinns Rocks", "MK": "Mindarie", "TR": "Two Rocks",
         "SE": "Guilderton and Seabird", "LP": "Ledge Point", "LA": "Lancelin", "CE": "Cervantes", "JU": "Jurien Bay",
         "GH": "Green Head", "LM": "Leeman", "FP": "south of Port Denison", "GN": "Geraldton", "AB": "Houtman Abrolhos",
         "BU": "Bunbury", "AS": "Australind", "BS": "Busselton", "AU": "Augusta", "PB": "Peaceful Bay", "WL": "Walpole",
         "DM": "Denmark", "AL": "Albany", "AE": "Albany, Emu Point", "BB": "Bremer Bay", "HT": "Hopetoun", "ES": "Esperance"}
SUBS = {"Cliff": "Cliff Head", "Emu": "Emu Point", "African": "African Reef", "Champion": "Champion Bay",
        "Drummond": "Drummond Cove", "Flatrock": "Flat Rock", "Easter": "Easter Group", "North": "North Island",
        "Wallabi": "Wallabi Group", "Coalmine": "Coalmine Beach", "Lead Lines": "lead lines"}
METHODS = {"Single": "single beam", "Multi": "multibeam", "DigiSingle": "single beam, digitised from paper charts",
           "Hand": "hand lead line"}


def sounding_source(name, zip_code):
    """("WA DoT soundings, Rottnest, Geordie 1982 (single beam)", accuracy 1-3) from a DoT point file name.
    Codes we can't be sure of take the area of the zip they came in; technical suffixes (33khz, CR) are dropped."""
    m = re.match(r"([A-Z]{2})(\d{4})\d{4}_?(\w*?)_(Single|Multi|DigiSingle|Hand)\.txt$", os.path.basename(name))
    code, year, sub, method = m.groups()
    area = AREAS.get(code) or AREAS.get(zip_code, zip_code)
    sub = re.sub(r"(?<=[a-z])(?=[A-Z])", " ", sub)
    if len(sub) > 3 and sub.replace(" ", "").isalpha() and sub not in ("Chart", "White"):
        area = f"{area}, {SUBS.get(sub, sub)}"
    acc = 3 if method in ("DigiSingle", "Hand") else 1 if int(year) >= 2000 else 2
    return f"WA DoT soundings, {area} {year} ({METHODS[method]})", acc


def read_points(path, T, shape, add_source):
    """Bin soundings (shallowest per cell), newest survey first; older data only fills gaps.
    -> (depth grid, source id grid) where ids come from add_source(label, accuracy)."""
    grid = np.full(shape, np.nan, "float32")
    ids = np.zeros(shape, "uint8")
    files = []
    for z in path:
        zf = zipfile.ZipFile(z)
        zcode = os.path.basename(z)[:2]
        for n in zf.namelist():
            m = re.match(r"[A-Z]{2}(\d{8})\w*_(Single|Multi|DigiSingle|Hand)\.txt$", os.path.basename(n))
            if m:
                files.append((m.group(1), zf, n, zcode))

    def cells(lon, lat):
        c = ((np.asarray(lon) - T.c) / T.a).astype(int)
        r = ((np.asarray(lat) - T.f) / T.e).astype(int)
        return r, c, (c >= 0) & (r >= 0) & (c < shape[1]) & (r < shape[0])

    # An older survey only fills gaps more than about 40 m from a newer one (in cells).
    margin = max(1, round(4 * 0.0001 / T.a))
    for date, zf, n, zcode in sorted(files, key=lambda f: f[0], reverse=True):
        with zf.open(n) as fh:
            raw = fh.read().replace(b",", b" ")
        try:
            vals = np.array(raw.split(), dtype="float64")
        except ValueError:   # a text header: keep the lines that are three numbers
            rows_ = []
            for line in raw.splitlines():
                t = line.split()
                if len(t) == 3:
                    try:
                        rows_.append([float(a) for a in t])
                    except ValueError:
                        pass
            vals = np.array(rows_, "float64").ravel()
        if len(vals) < 3 or len(vals) % 3:
            log("  skip", n, len(vals))
            continue
        p = vals.reshape(-1, 3)
        p = p[(p[:, 2] < 3) & (p[:, 2] > -45) & (p[:, 2] != 0)]
        if "SC" in os.path.basename(n)[:2]:
            p = p[p[:, 2] > -25]
        if not len(p):
            continue
        # Each file is in the MGA zone of its area (49 Abrolhos, 50, 51 Esperance and Hopetoun): take the one
        # that puts a sample of its points inside this grid.
        sample = p[:: max(1, len(p) // 500)]
        best = (0, 50)
        for zone in (50, 49, 51):
            lo_, la_ = warp_xy(f"EPSG:283{zone}", "EPSG:4326", sample[:, 0], sample[:, 1])
            best = max(best, (int(cells(lo_, la_)[2].sum()), zone))
        if best[0] == 0:
            continue
        lon, lat = warp_xy(f"EPSG:283{best[1]}", "EPSG:4326", p[:, 0], p[:, 1])
        r, c, ok = cells(lon, lat)
        if not ok.any():
            continue
        r, c, z = r[ok], c[ok], p[ok, 2].astype("float32")
        r0, r1, c0, c1 = max(r.min() - 5, 0), r.max() + 6, max(c.min() - 5, 0), c.max() + 6
        sub = grid[r0:r1, c0:c1]
        new = np.full(sub.shape, -np.inf, "float32")
        np.maximum.at(new, (r - r0, c - c0), z)
        near_newer = ndimage.binary_dilation(np.isfinite(sub), iterations=margin)
        use = np.isfinite(new) & ~near_newer
        sub[use] = new[use]
        if use.any():
            ids[r0:r1, c0:c1][use] = add_source(*sounding_source(n, zcode))
        log(f"  {n}: {len(p)} soundings (MGA zone {best[1]}), {int(use.sum())} cells used")
    return grid, ids


def read_abt30(raw, bbox, T, shape):
    """AusBathyTopo 30m (Perth) 2026 on our grid: (depth, real, tid) where real = LiDAR or multibeam (TID 11, 15)."""
    os.environ.setdefault("GDAL_HTTP_USERAGENT", UA["User-Agent"])
    os.environ.setdefault("GDAL_DISABLE_READDIR_ON_OPEN", "EMPTY_DIR")
    w, s, e, n = bbox
    out = []
    for kind, rs in (("cog", Resampling.bilinear), ("tid", Resampling.nearest)):
        cache = os.path.join(raw, f"abt30v2_{kind}_{w}_{s}_{e}_{n}.tif")   # a new box gets a new window
        if not os.path.exists(cache):
            for attempt in range(4):
                try:
                    with rasterio.open(ABT30.format(kind)) as src:
                        # Whole pixels: a fractional window is read rounded but keeps its fractional georeferencing,
                        # which shifts the grid by up to a cell, differently in each box.
                        win = rasterio.windows.from_bounds(w - 0.02, s - 0.02, e + 0.02, n + 0.02, transform=src.transform)
                        win = win.round_offsets(op="floor").round_lengths(op="ceil")
                        win = win.intersection(rasterio.windows.Window(0, 0, src.width, src.height))
                        a = src.read(1, window=win)
                        prof = dict(driver="GTiff", width=a.shape[1], height=a.shape[0], count=1, dtype=a.dtype,
                                    crs="EPSG:4326", transform=src.window_transform(win), nodata=src.nodata,
                                    compress="deflate")
                    with rasterio.open(cache + ".part", "w", **prof) as dst:
                        dst.write(a, 1)
                    os.replace(cache + ".part", cache)
                    break
                except Exception as ex:  # noqa: BLE001
                    if attempt == 3:
                        raise
                    log("AusBathyTopo 30 m retry", ex)
                    time.sleep(20)
        dst = np.full(shape, np.nan if kind == "cog" else 255, "float32" if kind == "cog" else "uint8")
        with rasterio.open(cache) as src:
            reproject(rasterio.band(src, 1), dst, dst_transform=T, dst_crs="EPSG:4326",
                      src_nodata=src.nodata, dst_nodata=np.nan if kind == "cog" else 255, resampling=rs)
        out.append(dst)
    z, tid = out
    z[(z > 1e30) | (z < -12000)] = np.nan
    real = np.isfinite(z) & np.isin(tid, (11, 15))
    log(f"AusBathyTopo 30 m: {np.isfinite(z).mean():.1%} of the box, LiDAR/multibeam {real.mean():.2%}")
    return z, real, tid


def read_surveys(names, cache, T, shape):
    """The AusSeabed grids in names on our grid, the shallower where two overlap: (depth, index into names + 1).
    Finer grids are resampled to the shallowest value in each of our cells, like the DoT grids."""
    z = np.full(shape, np.nan, "float32")
    which = np.zeros(shape, "uint8")
    x0, y1 = T.c, T.f
    x1, y0 = x0 + T.a * shape[1], y1 + T.e * shape[0]
    for i, name in enumerate(names, 1):
        url, member, label = SURVEYS[name]
        tif = os.path.join(cache, member)
        if not os.path.exists(tif):
            # Read from a plain file: random reads inside a compressed zip member are slow.
            zpath = download(url, os.path.join(cache, os.path.basename(url)))
            with zipfile.ZipFile(zpath) as zf, zf.open(member) as src, open(tif + ".part", "wb") as dst:
                while chunk := src.read(1 << 22):
                    dst.write(chunk)
            os.replace(tif + ".part", tif)
        tmp = np.full(shape, np.nan, "float32")
        with rasterio.open(tif) as src:
            w, s, e, n = rasterio.warp.transform_bounds(src.crs, "EPSG:4326", *src.bounds)
            if e < x0 or w > x1 or n < y0 or s > y1:
                continue
            src_m = src.res[0] * (111000 if src.crs.is_geographic else 1)
            fine = src_m < T.a * 111000 * 0.75
            reproject(rasterio.band(src, 1), tmp, dst_transform=T, dst_crs="EPSG:4326", src_nodata=src.nodata,
                      dst_nodata=np.nan, resampling=Resampling.max if fine else Resampling.bilinear)
        tmp[(np.abs(tmp) > 1e30) | (tmp < -12000)] = np.nan
        use = np.isfinite(tmp) & ~(z >= tmp)
        z[use] = tmp[use]
        which[use] = i
        log(f"  survey {name}: {np.isfinite(tmp).mean():.2%} of the box")
    return z, which


def coast_lines(land, area):
    """The coastline and river banks: land's edges inside area, without the straight edges where it was cut at the
    box (drawn as a line, those would show every box on the map)."""
    edge = area.boundary.buffer(1e-6)
    lines = shapely.get_parts(shapely.line_merge(shapely.intersection(land.boundary, area).difference(edge)))
    return [ln for ln in lines if ln.length > 0]


NEAR = [100, 250, 500, 1000, 2000, 5000]   # metres to the nearest measured depth, rounded up to these


def source_layer(sources, sid, from_survey, water_m, river_m, valid, abt_have, abt30, T, shape, lat):
    """Polygons saying where the depth came from and how good it is: src (text), acc (1 good, 2 fair, 3 poor,
    4 rough: background grid; 0: no depth), near (metres to the nearest measured depth, rounded up to NEAR).
    Outside the detailed boxes there is no source layer: readers take a chart that has one anywhere to mean the
    250 m grid there (ChartReader.NATIONAL_GRID in the app, NATIONAL_GRID in the planner)."""
    res = T.a
    F = max(1, round(0.0005 / res))   # source cells are F x F depth cells (about 50 m)
    R, C = shape[0] // F * F, shape[1] // F * F
    blk = lambda a, how: getattr(a[:R, :C].reshape(R // F, F, C // F, F), how)((1, 3))
    meas = blk(sid > 0, "any")
    ids = blk(sid, "max")
    water = blk(water_m, "mean") > 0.5
    unknown = water & (blk(river_m & ~valid, "mean") > 0.5)
    survey = blk(from_survey, "mean") > 0.5
    cm = (res * F * 111320 * np.cos(np.radians(lat)), res * F * 110900)
    if meas.any():
        dist, (ir, ic) = ndimage.distance_transform_edt(~meas, sampling=(cm[1], cm[0]), return_indices=True)
        near_id = ids[ir, ic]
    else:
        dist, near_id = np.full(meas.shape, np.inf), np.zeros(meas.shape, "uint8")
    bg250 = len(sources)
    sources = sources + [("AusBathyTopo 250 m national grid (Geoscience Australia), compiled from charts and surveys", 4),
                         ("AusBathyTopo 30m (Perth) 2026 compiled grid, between surveys", 4)]
    bucket = np.minimum(np.searchsorted(NEAR, np.where(meas, 0, dist)), len(NEAR) - 1)
    abt_c = blk(abt_have, "mean") > 0.5 if abt_have is not None else np.zeros(meas.shape, bool)
    bg = ~survey | (near_id == 0)
    acc_of = np.array([0] + [a for _, a in sources[1:]], "int32")
    src = np.where(bg, np.where(abt30 & abt_c, bg250 + 1, bg250), near_id.astype("int32"))
    acc = np.where(bg, 4, np.minimum(acc_of[np.minimum(near_id, len(acc_of) - 1)] + np.digitize(bucket, [1, 3]), 3))
    near = np.where(bg, -1, bucket)
    src[unknown], acc[unknown], near[unknown] = 0, 0, -1
    key = (src * 10 + acc) * 10 + (near + 1)
    keys, inv = np.unique(np.where(water, key, -1), return_inverse=True)
    out = inv.reshape(key.shape).astype("int32") + 1
    out[~water] = 0
    props = {}
    for j, k in enumerate(keys):
        if k >= 0:
            props[j + 1] = (int(k // 100), int(k // 10 % 10), int(k % 10) - 1)
    log("source classes", len(props))
    Tc = T * rasterio.Affine.scale(F, F)
    for geom, v in rasterio.features.shapes(out, mask=out > 0, transform=Tc, connectivity=4):
        i, a, b = props[int(v)]
        p = {"src": "No depth survey here" if i == 0 else sources[i][0], "acc": a if i else 0}
        if b >= 0:
            p["near"] = NEAR[b]
        g = shapely.geometry.shape(geom).simplify(res * 0.5)
        if not g.is_empty:
            # Only the most detailed tiles: that is all the app and planner read depths from.
            yield g, p, {"minzoom": 14}


def edge_weights(region, T, shape, lat):
    """(k_out, k_nb): 0 at the edge of the box, rising to 1 inside. k_out where the box meets the 250 m chart
    (no box beyond it), over EDGE_OUT_M; k_nb where it meets another box, over EDGE_NB_M."""
    res = T.a
    f = max(1, round(0.001 / res))            # blocks of about 100 m
    Rb, Cb = -(-shape[0] // f), -(-shape[1] // f)
    Tb = T * Affine.scale(f, f)
    covered = rasterize([box(*b) for b in BOXES], (Rb, Cb), transform=Tb, dtype="uint8").astype(bool)
    own = rasterize([own_area(region)], (Rb, Cb), transform=Tb, dtype="uint8").astype(bool)
    samp = (res * f * 110900, res * f * 111320 * np.cos(np.radians(lat)))

    def ramp(beyond, width):
        if not beyond.any():
            return np.ones((Rb, Cb), "float32")
        d = ndimage.distance_transform_edt(~beyond, sampling=samp)
        return np.clip((d - max(samp)) / width, 0, 1).astype("float32")

    def up(a):
        return a if f == 1 else ndimage.zoom(a, f, order=1, grid_mode=True, mode="nearest")[:shape[0], :shape[1]]

    k_out, k_nb = ramp(~covered, EDGE_OUT_M), ramp(covered & ~own, EDGE_NB_M)
    log(f"edges: next to the 250 m chart {(k_out < 1).mean():.1%}, next to another box {(k_nb < 1).mean():.1%}")
    return up(k_out), up(k_nb)


CHECK_BANDS = [-12000, -1000, -500, -200, -100, -50, -30, -20, -10, -5, -2, 0]


def main():
    base_path, work, region = sys.argv[1:4]
    cfg = REGIONS[region]
    res = cfg["res"]
    raw = os.path.join(work, f"{region}_raw")         # this region's own downloads (OSM, 30 m grid window)
    dot = os.path.join(work, "dot")                    # DoT files and AusSeabed surveys, shared by the regions
    surveys_dir = os.path.join(work, "surveys")
    out_dir = os.path.join(work, "detail")
    for d in (raw, dot, surveys_dir, out_dir):
        os.makedirs(d, exist_ok=True)
    w, s, e, n = cfg["bbox"]
    clip = own_area(region)
    frame = box(w - PAD, s - PAD, e + PAD, n + PAD)
    cols, rows = round((e - w + 2 * PAD) / res), round((n - s + 2 * PAD) / res)
    T = from_origin(w - PAD, n + PAD, res, res)
    shape = (rows, cols)
    lat = (s + n) / 2
    log(region, "grid", shape, f"{res * 111000:.0f} m")

    land, inland, sea = osm_shapes(fetch_osm(os.path.join(raw, f"osm_v3_{w}_{s}_{e}_{n}.json"), cfg["bbox"]), frame)
    # Structures OSM doesn't have (the offshore breakwaters at James Point, Bunbury and Esperance...): land too.
    land = unary_union([land, fetch_dot_structures(os.path.join(raw, f"dot_ci_{w}_{s}_{e}_{n}.json"),
                                                   cfg["bbox"]).intersection(frame)])
    land_m = rasterize([land], shape, transform=T, dtype="uint8").astype(bool)
    river_m = rasterize([inland], shape, transform=T, dtype="uint8").astype(bool) if not inland.is_empty \
        else np.zeros(shape, bool)
    water_m = ~land_m
    log(f"land {land_m.mean():.2%} river/harbour {river_m.mean():.2%}")

    # Where each depth came from, for the "source" layer: id -> (label, accuracy 1 good .. 4 rough).
    sources = [None]

    def add_source(label, acc):
        if (label, acc) not in sources:
            sources.append((label, acc))
        if len(sources) > 255:
            raise SystemExit(f"{region}: more than 255 depth sources")
        return sources.index((label, acc))
    sid = np.zeros(shape, "uint8")   # measured cells only

    # 1. DoT survey grids, shallowest 5 m value per cell.
    surv = np.full(shape, np.nan, "float32")
    for name in cfg["rasters"]:
        path = download(f"{S3}/Rasters/{name}_5m.tif", os.path.join(dot, f"{name}_5m.tif"))
        tmp = np.full(shape, np.nan, "float32")
        with rasterio.open(path) as src:
            # Most use -9999 for no data; Albany and Esperance the lowest float.
            reproject(rasterio.band(src, 1), tmp, dst_transform=T, dst_crs="EPSG:4326",
                      src_nodata=src.nodata if src.nodata is not None else -9999, dst_nodata=np.nan,
                      resampling=Resampling.max)
        ok = np.isfinite(tmp) & (tmp > -200)
        surv[ok] = tmp[ok]
        sid[ok] = add_source(f"WA DoT survey grid, {re.sub(r'(?<=[a-z])(?=[A-Z])', ' ', name)} (multibeam, LiDAR or laser, 5 m)", 1)
        log(f"  {name}: {ok.mean():.2%}")
    surv[land_m] = np.nan

    # 1b. AusSeabed survey grids where the DoT grids don't reach.
    svy = None
    if cfg["surveys"]:
        svy, which = read_surveys(cfg["surveys"], surveys_dir, T, shape)
        svy[land_m] = np.nan
        ok = np.isfinite(svy) & ~np.isfinite(surv)
        surv[ok] = svy[ok]
        for i, name in enumerate(cfg["surveys"], 1):
            sid[ok & (which == i)] = add_source(SURVEYS[name][2], 1)
        del which
    grid_m = np.isfinite(surv)

    # 2. Soundings, interpolated between survey lines, only close to real data: within MAX_GAP_M in
    # rivers and harbours, sea_gap_m at sea (where lines can be a few hundred metres apart).
    zips = [download(f"{S3}/PointData/{p}.zip", os.path.join(dot, f"{p}.zip")) for p in cfg["points"]]
    pts, pid = read_points(zips, T, shape, add_source)
    pts[land_m | np.isfinite(surv)] = np.nan
    measured = np.isfinite(pts)   # sounding cells, before filling between the lines
    cellx = res * 111320 * np.cos(np.radians(lat))
    celly = res * 110900
    gap = cfg["sea_gap_m"]
    reach = int(np.ceil(gap / 2 / min(cellx, celly)))
    if reach <= 12:
        lab, k = ndimage.label(ndimage.binary_dilation(np.isfinite(pts), iterations=12))
    else:
        lab, k = ndimage.label(ndimage.distance_transform_edt(~np.isfinite(pts), sampling=(celly, cellx)) <= gap / 2 + 10)
    log("sounding clusters", k)
    filled = 0
    # How much an interpolated depth counts against the background grid: fades out between half the sea
    # gap and the full gap from the nearest sounding, so sparse soundings don't end in a hard edge.
    weight = np.ones(shape, "float32")
    for i, sl in enumerate(ndimage.find_objects(lab)):
        r0, r1, c0, c1 = sl[0].start, sl[0].stop, sl[1].start, sl[1].stop
        r0, c0 = max(r0 - 10, 0), max(c0 - 10, 0)
        r1, c1 = min(r1 + 10, rows), min(c1 + 10, cols)
        sub, lnd = pts[r0:r1, c0:c1], land_m[r0:r1, c0:c1]
        have = np.isfinite(sub)
        if have.sum() < 20:
            continue
        # Banks count as 0.3 m deep so the bed shelves up to the shore.
        bank = lnd & ndimage.binary_dilation(~lnd)
        rr, cc = np.nonzero(have | bank)
        zz = np.where(have, sub, -0.3)[rr, cc]
        dist = ndimage.distance_transform_edt(~have, sampling=(celly, cellx))
        want = ~lnd & ~np.isfinite(surv[r0:r1, c0:c1]) & ~have & (
            (dist <= MAX_GAP_M) | (~river_m[r0:r1, c0:c1] & (dist <= gap)))
        qr, qc = np.nonzero(want)
        if len(qr):
            far = (dist[qr, qc] > MAX_GAP_M) & ~river_m[r0:r1, c0:c1][qr, qc]
            v = np.full(len(qr), np.nan)
            v[~far] = LinearNDInterpolator(np.c_[rr * celly, cc * cellx], zz)(np.c_[qr[~far] * celly, qc[~far] * cellx])
            if far.any():
                # Further out at sea: from the soundings alone (the shore points would make long thin
                # triangles), and past the outermost ones from the nearest, faded out by the weight below.
                hr, hc = np.nonzero(have)
                pts_xy = np.c_[hr * celly, hc * cellx]
                q = np.c_[qr[far] * celly, qc[far] * cellx]
                vf = LinearNDInterpolator(pts_xy, sub[hr, hc])(q)
                miss = ~np.isfinite(vf)
                if miss.any():
                    vf[miss] = NearestNDInterpolator(pts_xy, sub[hr, hc])(q[miss])
                v[far] = vf
            sub[qr, qc] = v
            filled += int(np.isfinite(v).sum())
            dq = dist[qr, qc]
            far = (dq > MAX_GAP_M) & ~river_m[r0:r1, c0:c1][qr, qc]
            if far.any():
                wsub = weight[r0:r1, c0:c1]
                wsub[qr[far], qc[far]] = np.clip((gap - dq[far]) / (gap / 2), 0, 1)
    log("interpolated cells", filled)
    ok = np.isfinite(pts) & ~np.isfinite(surv)
    surv[ok] = pts[ok]
    sid[ok & (pid > 0)] = pid[ok & (pid > 0)]
    del pts, lab, pid
    abt = None
    if cfg["abt30"]:
        # 2b. LiDAR and multibeam from the 30 m compilation, where the surveys don't reach.
        abt, real, tid = read_abt30(raw, cfg["bbox"], T, shape)
        both = measured & real & (abt < 0)
        if both.sum() > 100:
            d = (surv - abt)[both]
            log(f"soundings minus LiDAR/multibeam: median {np.median(d):+.2f} m, middle half {np.percentile(d, 25):+.2f} "
                f"to {np.percentile(d, 75):+.2f} m, over 1 m shallower {(d > 1).mean():.1%} ({both.sum()} cells)")
        ok = real & ~land_m & ~river_m & ~np.isfinite(surv) & (abt < 0)
        if cfg.get("lidar_first"):
            # Also over soundings and what was filled between them, but not the survey grids, and not a
            # sounding over 1 m shallower than the LiDAR (a shoal it may have smoothed away).
            shoal = measured & (surv > abt + 1)
            ok |= real & ~land_m & ~river_m & ~grid_m & ~shoal & (abt < 0)
            weight[ok] = 1
            log(f"LiDAR over soundings: {(ok & measured).sum()} sounding cells, kept {shoal.sum()} shoaler ones")
        surv[ok] = abt[ok]
        for code, what in ((15, "airborne LiDAR"), (11, "multibeam")):
            sid[ok & (tid == code)] = add_source(f"{what[0].upper() + what[1:]}, from AusBathyTopo 30m (Perth) 2026", 1)
        del real, tid
    have = np.isfinite(surv)
    log(f"surveyed share of river/harbour water: {(have & river_m).sum() / max(1, river_m.sum()):.1%}; "
        f"of all water: {(have & water_m).sum() / water_m.sum():.1%}")
    # The measured depths, for checking the finished chart.
    meas = np.where((sid > 0) & water_m, surv, np.nan).astype("float32")

    # 3. Sea without survey: the 30 m grid where there is one, else the 250 m grid, shifted to meet the surveys.
    base = np.full(shape, np.nan, "float32")
    with rasterio.open(base_path) as src:
        reproject(rasterio.band(src, 1), base, dst_transform=T, dst_crs="EPSG:4326",
                  src_nodata=src.nodata, dst_nodata=np.nan, resampling=Resampling.bilinear)
    base250 = base
    abt_have = None
    if abt is not None:
        base = np.where(np.isfinite(abt), abt, base250)
        abt_have = np.isfinite(abt)
        del abt
    # Where two boxes meet, both fade into this, so they agree: the base grid with the AusSeabed surveys on top.
    ref = base if svy is None else np.where(np.isfinite(svy), svy, base)
    del svy
    f = max(1, round(0.001 / res))   # blocks of about 100 m
    R, C = rows // f * f, cols // f * f
    hv = have[:R, :C] & ~river_m[:R, :C] & np.isfinite(base[:R, :C]) & (weight[:R, :C] > 0.999)
    dl = np.where(hv, np.nan_to_num(surv[:R, :C] - base[:R, :C]), 0)
    blk = lambda a: a.reshape(R // f, f, C // f, f).sum((1, 3))
    num, den = blk(dl), blk(hv.astype("float32"))
    G = lambda a: ndimage.gaussian_filter(a.astype("float64"), 5)
    gn, gd = G(num), G(den) / (f * f)
    shift = np.where(gd > 1e-4, gn / (f * f) / np.maximum(gd, 1e-4), 0) * np.clip(gd * 2, 0, 1)
    big = np.zeros(shape, "float32")
    big[:R, :C] = ndimage.zoom(shift, f, order=1, grid_mode=True, mode="nearest")[:R, :C]
    z = base + big
    z = np.where(have, np.where(np.isfinite(z), weight * surv + (1 - weight) * z, surv), z)
    from_survey = have & (weight >= 0.5)
    del weight, surv, big
    # Meet the 250 m chart exactly where no box lies beyond, and the neighbouring box where one does.
    k_out, k_nb = edge_weights(region, T, shape, lat)
    sea_m = water_m & ~river_m
    z = np.where(sea_m, z * k_out + base250 * (1 - k_out), z)
    z = np.where(sea_m, z * k_nb + ref * (1 - k_nb), z)
    z[river_m & ~have] = np.nan
    inner = np.minimum(k_out, k_nb)
    from_survey &= ~sea_m | (inner >= 0.5)
    meas[inner < 0.999] = np.nan
    del base, base250, ref, k_out, k_nb, inner

    # 4. Light smoothing that never lowers a shoal by more than 0.25 m.
    z[water_m] = np.minimum(z[water_m], -0.05)
    z[land_m] = np.nan
    valid = np.isfinite(z)
    g = ndimage.gaussian_filter(np.where(valid, z, 0), 1.2) / np.maximum(
        ndimage.gaussian_filter(valid.astype("float32"), 1.2), 1e-3)
    z = np.where(valid, np.maximum(g, z - 0.25), np.nan).astype("float32")
    # Run the depths a few cells under the land polygons, so there is no gap at the shore.
    grow = land_m & ndimage.binary_dilation(valid, iterations=4)
    idx = ndimage.distance_transform_edt(~valid, return_distances=False, return_indices=True)
    z[grow] = z[tuple(idx)][grow]
    del idx, g

    unsurveyed = river_m & ~valid
    log(f"river/harbour water without depths: {unsurveyed.sum() / max(1, river_m.sum()):.1%}")

    if os.environ.get("CHART_DEBUG_TIF"):   # for looking at the result before it is cut into bands
        with rasterio.open(os.environ["CHART_DEBUG_TIF"], "w", driver="GTiff", width=cols, height=rows, count=1,
                           dtype="float32", crs="EPSG:4326", transform=T, nodata=np.nan, compress="deflate") as dbg:
            dbg.write(z, 1)

    # Check points: measured depths inside this region's own area, in every depth band (check_chart.mjs).
    rng = np.random.default_rng(1)
    in_own = rasterize([clip], shape, transform=T, dtype="uint8").astype(bool)
    ok = np.isfinite(meas) & np.isfinite(z) & in_own
    checks = []
    xs = T.c + (np.arange(cols) + 0.5) * res
    ys = T.f - (np.arange(rows) + 0.5) * res
    for lo, hi in zip(CHECK_BANDS, CHECK_BANDS[1:]):
        rr, cc = np.nonzero(ok & (meas >= lo) & (meas < hi))
        for i in rng.choice(len(rr), min(150, len(rr)), replace=False):
            checks.append([round(float(xs[cc[i]]), 6), round(float(ys[rr[i]]), 6), round(float(meas[rr[i], cc[i]]), 2),
                           f"{lo}..{hi}", region])
    json.dump(checks, open(os.path.join(out_dir, f"{region}_check.json"), "w"))
    log("check points", len(checks))
    del meas, in_own, ok

    src_feats = source_layer(sources, sid, from_survey, water_m, river_m, np.isfinite(z), abt_have,
                             cfg["abt30"], T, shape, lat)
    del sid, from_survey, abt_have

    # 5. Vectorise.
    x = T.c + (np.arange(cols) + 0.5) * res
    y = T.f - (np.arange(rows) + 0.5) * res
    depth = np.ma.masked_invalid(-z)
    del z
    gen = contourpy.contour_generator(x, y, depth, name="serial", corner_mask=True,
                                      fill_type=contourpy.FillType.OuterOffset,
                                      line_type=contourpy.LineType.Separate)
    min_area = 3 * res * res
    step = 0.02
    land_tiles = [q for i in np.arange(w - PAD, e + PAD, step) for j in np.arange(s - PAD, n + PAD, step)
                  for q in polys_of(land.intersection(box(i, j, i + step, j + step)))]
    land_tree = shapely.STRtree(land_tiles)
    shapely.prepare(clip)

    def write(name, feats):
        path = os.path.join(out_dir, name)
        k = 0
        with open(path, "w") as fh:
            for geom, props, tc in feats:
                # Most features lie wholly inside: only cut the ones that cross the box or a hole in it.
                if not clip.contains(geom):
                    geom = geom.intersection(clip)
                if geom.is_empty:
                    continue
                geom = shapely.set_precision(geom, 1e-6)
                ft = {"type": "Feature", "properties": props, "geometry": mapping(geom)}
                if tc:
                    ft["tippecanoe"] = tc
                fh.write(json.dumps(ft, separators=(",", ":")) + "\n")
                k += 1
        log(name, k, "features", os.path.getsize(path) // 1_000_000, "MB")

    def bands():
        hi_all = float(depth.max())
        polys, props = [], []
        for lo, hi in zip(BANDS, BANDS[1:]):
            if lo > hi_all:
                break
            pts_l, off_l = gen.filled(lo, hi)
            for p, o in zip(pts_l, off_l):
                rings = [p[o[i]:o[i + 1]] for i in range(len(o) - 1)]
                # The same test as for the holes, so a band left out leaves no hole in the one around it.
                if Polygon(rings[0]).area < min_area / 3:
                    continue
                poly = Polygon(rings[0], [r for r in rings[1:] if Polygon(r).area >= min_area / 3])
                if not poly.is_valid:
                    poly = poly.buffer(0)
                poly = shapely.set_precision(poly, 1e-6)
                if poly.is_empty:
                    continue
                polys.append(poly)
                props.append({"dmin": lo, "dmax": hi})
        # Simplified together so neighbouring bands keep sharing their edges. Each simplified on its own, they
        # pulled apart into hairline gaps that showed the background as white slivers.
        simple = shapely.coverage_simplify(np.array(polys, dtype=object), res * 0.2, simplify_boundary=False)
        log("depth bands", len(polys), "vertices", int(shapely.get_num_coordinates(np.array(polys, dtype=object)).sum()),
            "->", int(shapely.get_num_coordinates(simple).sum()))
        for g, pr in zip(simple, props):
            if not g.is_empty:
                yield g, pr, None

    def lines():
        for lv in sorted(LINES + FINE + MID):
            for p in gen.lines(lv):
                closed = len(p) > 3 and np.allclose(p[0], p[-1])
                if len(p) < 4 or (closed and Polygon(p).area < min_area):
                    continue
                ln = LineString(p).simplify(res * 0.2)
                # Depths run slightly under the land; trim that part off the contours.
                hit = land_tree.query(ln, predicate="intersects")
                if len(hit):
                    ln = ln.difference(unary_union([land_tiles[i] for i in hit]))
                for part in shapely.get_parts(ln):
                    if part.length > res * 1.5:
                        yield part, {"depth": lv}, ({"minzoom": 12} if lv in FINE or lv in MID else None)

    write(f"{region}_depth.geojsonl", bands())
    write(f"{region}_contour.geojsonl", lines())
    write(f"{region}_source.geojsonl", src_feats)
    write(f"{region}_land.geojsonl", ((p, {}, None) for p in polys_of(land)))
    write(f"{region}_coast.geojsonl", ((ln.simplify(res * 0.2), {}, None) for ln in coast_lines(land, clip)))
    write(f"{region}_water.geojsonl", ((p, {}, None) for p in polys_of(inland)))


if __name__ == "__main__":
    if sys.argv[1:] == ["--list"]:
        print(" ".join(REGIONS))
    elif len(sys.argv) == 4 and sys.argv[3] in REGIONS:
        main()
    else:
        sys.exit(__doc__)
