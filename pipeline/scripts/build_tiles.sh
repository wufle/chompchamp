#!/usr/bin/env bash
# Combine depth, contours, land and fishing zones into one offline chart per section (sections.py):
# out/<section>.pmtiles, e.g. out/wa-south.pmtiles.
set -euo pipefail

WORK=${WORK:-build}
OUT=${OUT:-out}
PY=${PY:-python3}
mkdir -p "$OUT"
HERE=$(dirname "$0")

ATTR='Depth © Geoscience Australia (AusBathyTopo and AusSeabed surveys, incorporating AHO data), Australian Hydrographic Office, WA Department of Transport (CC BY 4.0). Coast © OpenStreetMap contributors and WA Department of Transport. Zones: WA DPIRD, DBCA (CC BY-NC 4.0), Parks Australia.'

echo ">> Splitting into sections"
"$PY" "$HERE/split_sections.py" "$WORK"

for id in $("$PY" "$HERE/sections.py" --list); do
  D="$WORK/sections/$id"
  title=$("$PY" "$HERE/sections.py" --title "$id")
  echo ">> $id ($title): depth / contours / land (z4-14)"
  tippecanoe -o "$D/base.pmtiles" --force \
    -Z4 -z14 \
    -L depth:"$D/depth.geojsonl" \
    -L land:"$D/land.geojsonl" \
    -L contour:"$D/contour.geojsonl" \
    -L coast:"$D/coast.geojsonl" \
    --detect-shared-borders \
    --coalesce-densest-as-needed \
    --extend-zooms-if-still-dropping \
    --simplification=2 \
    --attribution="$ATTR"
  parts=("$D/base.pmtiles")

  if [[ -s "$D/detail_depth.geojsonl" ]]; then
    echo ">> $id: detailed areas (z4-14)"
    tippecanoe -o "$D/detail.pmtiles" --force \
      -Z4 -z14 \
      -L depth:"$D/detail_depth.geojsonl" \
      -L land:"$D/detail_land.geojsonl" \
      -L water:"$D/detail_water.geojsonl" \
      -L contour:"$D/detail_contour.geojsonl" \
      -L source:"$D/detail_source.geojsonl" \
      -L coast:"$D/detail_coast.geojsonl" \
      --detect-shared-borders \
      --no-feature-limit --no-tile-size-limit \
      --no-tiny-polygon-reduction-at-maximum-zoom \
      --simplification=2 \
      --attribution="$ATTR"
    parts+=("$D/detail.pmtiles")
  fi

  if [[ $(grep -c '"Feature"' "$D/zones.geojson" || true) -gt 0 ]]; then
    echo ">> $id: fishing zones (z4-14, never dropped)"
    tippecanoe -o "$D/zones.pmtiles" --force \
      -Z4 -z14 \
      -L zones:"$D/zones.geojson" \
      --no-feature-limit --no-tile-size-limit \
      --no-tiny-polygon-reduction \
      --simplification=2 \
      --attribution="$ATTR"
    parts+=("$D/zones.pmtiles")
  fi

  echo ">> $id: joining"
  # The app and planner read the section from the name.
  tile-join -o "$OUT/$id.pmtiles" --force --no-tile-size-limit \
    --name="ChompChamp chart $id" --description="$title" --attribution="$ATTR" \
    "${parts[@]}"
done

ls -la "$OUT"
