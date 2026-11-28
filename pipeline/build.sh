#!/usr/bin/env bash
# Build the offline charts, one per section (scripts/sections.py): pipeline/out/<section>.pmtiles
# Needs: python3 with pipeline/requirements.txt, gdal (gdalwarp, gdal_contour, ogr2ogr), unzip, curl, tippecanoe + tile-join (2.17+)
set -euo pipefail
cd "$(dirname "$0")"
export WORK=${WORK:-build} OUT=${OUT:-out}
mkdir -p "$WORK" "$OUT"

python3 -I scripts/fetch_zones.py "$WORK/zones.geojson"
bash scripts/build_bathy.sh
# Detailed areas, replacing the 250 m chart there: about 10 m around the harbours and towns with WA DoT surveys,
# and about 30 m over the shelf of the South West between them. See REGIONS in build_metro.py.
PY=${PY:-python3}
for region in $("$PY" scripts/build_metro.py --list); do
  "$PY" scripts/build_metro.py "$WORK/wa_dem_smooth.tif" "$WORK" "$region"
done
"$PY" scripts/clip_metro.py "$WORK"
PY="$PY" bash scripts/build_tiles.sh

# Compare the finished chart with the source grids: the 250 m grid outside the detailed areas, and the measured
# depths inside them. Fails the build if they disagree.
"$PY" scripts/check_points.py "$WORK/wa_dem.tif" "$WORK/check_points.json"
charts=()
for id in $("$PY" scripts/sections.py --list); do charts+=("$OUT/$id.pmtiles"); done
node scripts/check_chart.mjs "${charts[@]}" "$WORK/check_points.json" "$WORK"/detail/*_check.json
