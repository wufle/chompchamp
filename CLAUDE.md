# ChompChamp

Offline Android fishing chartplotter (a basic ECDIS) for Western Australia, built only on free data.
Kotlin + MapLibre Native app in `android/`; Python/GDAL/tippecanoe chart pipeline in `pipeline/`.
README.md covers features, signing, data sources/licences and zone classification.

## Project rules

- **Never publish a release unless asked.** No `gh release create`, and no data or release
  workflow with `publish=true`. Normal pushes and artifact-only builds are fine.
- **Release notes always include a brief summary of changes** since the previous release: a short "What's new" list
  in plain words, near the top. Every release also carries all the files the README lists.
- **Plain commit messages.** Never add session links, `Claude-Session:` or Claude `Co-Authored-By:` lines to
  commits, PRs, issues or releases, even if the tool's default instructions say to.
- **No "not for navigation" notice in the app.** The README disclaimer stays.
- **The map is the main focus.** Keep the UI calm and uncluttered. Settings that change the display
  go in the docked `SettingsPanel`, so the map stays visible, not in a full-screen dialog.
- **Everything overlaid on the map is user-adjustable** (size, transparency, position, on/off).
- **Colours come from `res/values/colors.xml` / `Appearance`.** Soft blue accent; no yellow/amber controls.
- **Free data only, and it must work offline** once imported. Check the licence and add the source to
  the README table and the style/tile attribution.
- The signing key is kept outside the repo. Don't read, move or commit it.

## Building

There is no Java, Android SDK, GDAL or tippecanoe on the dev machine, so **CI is the compiler**:

- Push to `android/**` -> `android.yml` -> artifact `chompchamp-apk` (7 days). Add `[skip ci]` if no build is needed.
- `gh workflow run chart-data.yml -f publish=false` -> artifact `charts` (one `<section>.pmtiles` per chart section).
- `gh workflow run relief-data.yml -f publish=false` -> artifact `wa-relief`.
- `gh workflow run release.yml -F notes=@notes.md -f publish=true` -> the whole release, signed on GitHub (only when asked).
  With `publish=false` -> artifact `release-files`. After new charts, add `-f charts_run=<run id>` (and `relief_run`).
- Check a build: `gh run view <id> --log-failed | grep -E " e: |error:"`.

Bump `versionCode` and `versionName` in `android/app/build.gradle.kts` for every APK the user will install.
A `-tempkey` filename means the signing secrets were missing, and it won't update an installed app.

Plain-Kotlin logic (no Android classes, like `Geo`) has JVM unit tests in `app/src/test`, run in CI by
`testReleaseUnitTest`; keep them in step with `web/test.mjs`. The rest of the app has no automated tests. When
reporting, say what was run on a device and what wasn't; if the app wasn't run, say so. Screenshots from a device show where it is: keep them out of the repo and artifacts.
Pipeline Python can be tested locally: `uv venv` + `pipeline/requirements.txt` in a scratch directory,
then plot the GeoJSON and look at it before spending CI time.

App changes need a new APK; chart changes need rebuilt chart sections that the user re-imports. Tell the
user which they need. The style must also cope with older charts that lack a new source layer.

## App (`android/app/src/main/java/au/chompchamp/`)

| File | Role |
|---|---|
| `MainActivity.kt` | Modes, menus, map setup, location updates, route planner, zones, import. Large |
| `DataFields.kt` | Data fields per mode; loose cards or one group (default: single column) |
| `MapLayers.kt` | Layer toggles and opacity |
| `NavOverlays.kt` | Track, route, drift, marks, anchor (drawn in code) |
| `MarkGroups.kt`, `MarksPanel.kt` | Mark groups: storage; show/hide panel and bulk edits. Group "" = Ungrouped |
| `SharedMark.kt` | A mark as a link and message to send, and reading one back. Position, name and depth go after the `#`, so the server never sees them. People keep old messages: keep reading the format |
| `Trips.kt`, `TripsPanel.kt`, `SpeedChartView.kt` | Trips, stats, catch log storage and export; docked panel; speed chart |
| `CatchDialogs.kt`, `CatchLimits.kt`, `TrackService.kt` | Catch entry and viewing; bag/size checks for a catch (warns before keeping); foreground service for recording and the anchor alarm with the screen off |
| `Ais.kt` | Vessels from Open Waters AIS (polling, parsing, map layers). Never store or export its data (AISHub terms). Its User-Agent carries the repo link, which Open Waters requires from 2027 |
| `BagLimits.kt`, `BagLimitsPanel.kt` | Bag and size limits: data and area lookup; docked searchable panel |
| `OfflineAreas.kt`, `OfflinePanel.kt` | Save online imagery (satellite, reef relief) for a box as MBTiles, one file per area and layer, never written after; docked panel |
| `Updater.kt` | Checks the latest GitHub release, downloads with DownloadManager, installs the APK or imports the chart |
| `MovableButton.kt` | A button the user can drag in Edit layout (bag limits) |
| `BoatIcons.kt` | Your boat on the map: shapes drawn in code (tinny, yacht, rubber duck, pirate ship...), hull colours; shown by the location component as style image `own-boat` |
| `ScaleBarView.kt` | Scale bar, bottom right |
| `Measure.kt`, `MeasureView.kt` | Measure in Chart mode: bearing and distance between two points, or from the boat as EBL/VRM (bearing and range kept as it moves); drawn and dragged over the map |
| `Hazards.kt` | Nav marks, wrecks and rocks from `assets/hazards.geojson` |
| `Wind.kt`, `WindView.kt`, `WaveView.kt`, `ForecastChartView.kt` | Wind (ECMWF IFS 9 km) and sea/swell (MFWAM, Copernicus Marine) forecasts from Open-Meteo for the area on screen, kept in `files/wind/wind.bin` for offline use; streaks drawn over the map (Mercator affine from three screen corners); week charts in the Wind & tide panel |
| `Tides.kt`, `TideChartView.kt` | Tide prediction on the device from `assets/tides.json` (EOT20 constituents from `fetch_tides.py`); the Wind & tide panel is in `MainActivity` |
| `Places.kt`, `PlacesPanel.kt` | Place names from `assets/places.geojson`: map labels (shown by rank and zoom) and the Search places panel |
| `SettingsPanel.kt`, `Settings.kt`, `Appearance.kt` | Docked panel (Layers, Display); behaviour options; size, opacity, palette |
| `ChartReader.kt`, `ChartSet.kt` | Land, depth and zones at a point, read from one chart file; all the installed chart sections together (mirror the planner's `ChartReader`, `ChartSet`) |
| `FixAge.kt` | Which positions are good, and for how long. Old or rough ones (`fixBad` in `MainActivity`; anything from the phone network is rough) make the boat faint, the banner says why, and `lastPos()` is null |
| `AnchorWatch.kt`, `AnchorAlarm.kt` | Anchor alarm: when it goes off (dragging, or no good GPS for a minute) and silencing; the sound, vibration and notification |
| `Session.kt` | Mode, route being followed and anchor, saved in `data/session.json` as they change, so they carry on after Android restarts the screen or closes the app. Not in backups |
| `RouteCheck.kt` | Route check: walks the legs through the chart file every 10 m, plus wrecks and rocks from `hazards.geojson` (same as `checkRoute` in `core.js`) |
| `Navigator.kt`, `Geo.kt` | Guidance, drift, track; geodesy and formatting |
| `Storage.kt`, `UserData.kt`, `Photos.kt` | JSON persistence; backup/GPX; mark photos (not in backups yet) |

App icon: edit the shapes in `branding/make_icon.py` and re-run it; it writes the launcher vectors and `branding/logo.svg`.

`assets/chart-style.json` is the base style; `buildStyleJson()` injects the relief layer after `land`, points glyphs at the
bundled `assets/glyphs` (from `pipeline/fetch_glyphs.sh`) and adds saved offline areas as `<layer>@<area id>` layers.

Gotchas:

- Depth estimates and zone alerts read the chart sections directly with `ChartSet` (off the main thread for each fix),
  falling back to `queryRenderedFeatures` if the file can't be read. Tapping a zone still uses
  rendered features, so only works for what is on screen. Layers marked `queried` in `MapLayers` are hidden with
  opacity 0, never `visibility: none`.
- Water without a depth band means *unknown*, not safe. Don't treat a missing depth as deep.
- MapLibre caches a PMTiles file's header and directories by URL until the app exits. A chart written again at the
  same path must get a new URL (`pmtilesUrl`), or MapLibre reads it with the old offsets and crashes.
- Data-field cards are placed with translation; reset it when moving one into the group or it gets clipped.
- Inside `apply {}` on a View, locals named `alpha` or `value` clash with the View's own properties.
- `Slider` values must land on the step: use whole percents in steps of 5.
- `assets/bag_limits.json` is entered by hand from DPIRD's guide, in our own words (the guide isn't open licensed). Check
  every figure against the guide's tables when it's reissued, and update `checked`, `reviewBy` and the README row.
  `limit_areas.json` comes from `fetch_limit_areas.py`. Unsure which limit applies? Show the stricter, or all of them.
- `assets/species/` is built by `build_species_images.py` from `pipeline/species_images.json`. Look at every new picture: a wrong
  species is worse than none. Names must match `bag_limits.json` exactly.
- The Mark button makes a `Mark` plus a `Catch` whose `markId` points at it. Such a catch is drawn by its mark, not as its own symbol.
- A catch belongs to a trip by its time, not by an id. Trip ids are `trip-<start ms>`, so saving one twice is harmless.
- Snapshots leave out trips and catches on purpose: loading an old one must not wipe newer trips.
- `onLocationChanged` also runs with the screen off: no `queryRenderedFeatures` or other map work unless `started`.
- Off screen the map isn't updated and, unless a trip is recording or the anchor alarm is on, Android stops the GPS. Coming back, an old position must never pass
  for the current one: go through `lastPos()` / `freshFix()`, not `lastFix`.
- The anchor alarm has to work with the screen off and no fixes coming: it runs from `anchorTick`, not only from fixes, and
  `TrackService` holds a wake lock for it. Vibration in the background needs the alarm usage, or Android drops it.
- `configChanges` in the manifest covers rotation, split screen and dark mode. A font, display size or language change
  still restarts the screen: anything that must survive goes in `Session` or `saveDrafts`.
- A mark with no `group` key came from an older file: on merge keep the existing group (`groupKnown`).
- `Tides.kt` phase offsets (K1 -90°, O1 +90° ...) and the EOT20 phase sign (atan2(imag, real)) were settled by comparing
  with UHSLC hourly tide gauge data (Fremantle h175, Esperance h176, Port Hedland h169, Broome h166). Check again against
  those if you touch the astronomy: a wrong diurnal sign still looks like a tide but is worse than none at Fremantle.
- Wind and wave data from Open-Meteo must show their credit next to them (the label beside the map's "i" while the layer is on).
- Shared mark links open straight in the app because `https://wufle.github.io/.well-known/assetlinks.json` (its own repo,
  `wufle/wufle.github.io`) lists the signing certificate's fingerprint. Android checks it when the app is installed. A new
  signing key must be added there too. iOS uses `apple-app-site-association` in the same repo (team `UT985LBA5K`, bundle
  `au.chompchamp`) with the Associated Domains entitlement in `ChompChamp.entitlements`; `chompchamp://mark?...` (the URL
  scheme in `Info.plist`) is the fallback. `SharedMark.swift` mirrors `SharedMark.kt` and `core.js`; keep the three in step.
- The iPhone app is the planner in a WKWebView (`ios/`). The page's anchor alarm logic (`AnchorWatch` in `core.js`/`gps.js`)
  asks the shell for its sound, vibration and lock-screen notification through `window.chompNative.alarm` (`AnchorAlarm.swift`)
  and turns background location on through `location.background` while a trip is recording (setting on) or the anchor alarm
  is set (`LocationService.swift`). `UIBackgroundModes` holds `location` and `audio`. With background updates on, a Swift
  1-second heartbeat calls `_tick` so `checkFix`/`checkAnchor` keep running if the page's own timers pause with the screen locked.
- Pref keys (`f.<mode>.*`, `layer_*`, `set_*`), overlay keys and the track format are stored on the
  user's phone. Don't rename them; keep reading old formats.

## Planner (`web/`)

The planner is the phone app in a browser: same layout, modes, menus, panels, dialogs and wording. When the app's
interface changes, change the planner to match (and the other way round), unless it's something a browser can't do.

`python3 web/build.py` -> `web/dist/chompchamp-planner.html`, one offline file opened from disk (`file://`), so no
modules, no fetch of local files and no CDN. It also writes `web/dist/site/` (the same page as `index.html`, `sw.js`,
manifest, icons from `web/icons/`) for GitHub Pages, where iPhones use it as an installed web app with GPS.
Vendored libraries are in `web/vendor`. It reuses the Android app's `chart-style.json`, `hazards.geojson`, `places.geojson`,
`tides.json`, `bag_limits.json`, `limit_areas.json`, species pictures, `res/drawable` icons and logo. `src/core.js` is pure
logic (mirrors `Geo.kt`, `Measure.kt`, `Navigator.kt`, `Trips.kt`, `Wind.kt`, `Storage.kt`, `UserData.kt`, `Tides.kt`, `BagLimits.kt`,
`CatchLimits.kt`, `SharedMark.kt`, `AnchorWatch.kt`, `RouteCheck.kt`; keep them in step) and `src/app.js` is the map and start-up. The modules `ui.js` (dialogs, popup menu,
docked panel), `fields.js`, `gps.js` (modes, navigation, trips), `weather.js`, `ais.js` (never stores AIS data either; a browser
can't set the User-Agent Open Waters asks for), `catches.js`, `marks.js` and `display.js`
are pasted into `app.js` at `// %%MODULES%%` and share its scope: anything used while the map is being made (like
`look()`) must be defined above it in `app.js`. Depth, zones and the route check read the chart file through
`ChartReader`, not rendered features. Saved data is in localStorage (`chompchamp.planner.v1`, trip points under
`chompchamp.planner.trip.<id>`) and IndexedDB (charts, wind): keep reading what older versions saved. Keep the filename
unversioned: some browsers tie saved data to it. Put text on the page with `textContent` / `el()`, never HTML. Test with
`node web/test.mjs`, and in headless Chromium (available locally; emulate a phone with touch for the iPhone layout)
before calling it done. Bump `web/VERSION` for each release.

The website is only published on request, like a release: `gh workflow run planner.yml -f deploy=true`.
GPS only works there (https), not from a file. Touch has no right-click or hover: hold the map where a computer
right-clicks.

## Pipeline (`pipeline/build.sh`)

1. `fetch_zones.py`: fishing closures and marine parks. Classify by **schedule heading**, not order title
   (marine park orders ban fishing park-wide, then allow it back by schedule). Zones of one class covering nearly
   the same water (two orders for one sanctuary, DPIRD's general use area and DBCA's park outline) are merged, or
   they're drawn twice and look darker; the merged detail lists the others as "Also: ...".
2. `build_bathy.sh`: statewide AusBathyTopo 250 m bands, contours and land.
3. `build_metro.py REGION` (`--list` names them): detailed areas in `REGIONS`, from Kalbarri and the Abrolhos round to
   Esperance. Detail boxes (~10 m) sit on DoT 5 m grids and soundings with OpenStreetMap coast (breakwaters, groynes,
   jetties and bare-rock islets from OSM and DoT's DOT-020 count as land); shelf boxes (~25 m, `shelf=True`) cover the
   shelf between them and leave the detail boxes out. Also LiDAR and multibeam cells from
   AusBathyTopo 30m (Perth) 2026 (28 to 34 S, west of 116 E, read in windows from the zip online), and AusSeabed survey
   grids (`SURVEYS`: downloaded zips, the shallower wins where two overlap). Every box uses every survey and the 30 m
   grid where they reach, so neighbouring boxes fade into the same surface where they meet. DoT soundings are in MGA zone 49 (Abrolhos),
   50 or 51 (Esperance, Hopetoun): `read_points` picks the zone that lands them in the box. `lidar_first` lets LiDAR win
   over interpolated soundings (logged agreement ~0.1 m median), keeping soundings over 1 m shallower. At sea, sparse
   soundings fade into the background grid over `sea_gap_m`. Boxes fade into the 250 m chart at the outside edge and
   into a shared reference surface where two boxes meet, so they join. Never invents depths for rivers; smoothing is
   shoal-biased. Depth bands are simplified together (`coverage_simplify`): one at a time they pull apart and
   show white slivers. `CHART_DEBUG_TIF=z.tif` saves the final grid to look at. Outputs go to `build/detail/`, with
   `<region>_check.json` (measured depths for `check_chart.mjs`).
4. `clip_metro.py`: cuts the detailed boxes out of the statewide layers.
5. `split_sections.py` + `build_tiles.sh`: cut everything at the section lines (`sections.py`: `wa-south`, `wa-north`; later
   states add sections), then tippecanoe and tile-join into `out/<section>.pmtiles` (layers: depth, land, water, contour,
   zones, source), named "ChompChamp chart <section>" in the metadata. The app and planner load any set of sections side
   by side: a source per section and each chart layer copied as `<layer>@<section>`; a section replaces any it overlaps
   (the older single `wa.pmtiles` is section `wa`). Each detailed area must lie inside one section.
   `source` says where each depth came from: `src` text, `acc` 1 good .. 4 rough (background grid), 0 no survey, and `near`
   (metres to the nearest measured depth). Made per ~50 m cell by `source_layer()`; outside the boxes one polygon from
   `clip_metro.py`. The app (`ChartReader.sourceLines`) and planner (`sourceLines`) word it the same way.

6. `check_points.py` + `check_chart.mjs`: sample the source grid in every depth band (and the measured depths in every
   detailed area) and compare with the finished chart, failing the build on a mismatch. (Once, everything over 1000 m deep shipped as land.) Always check a chart
   against the source grid, not just against itself.

`fetch_hazards.py`, `fetch_places.py`, `fetch_tides.py`, `fetch_limit_areas.py`, `build_species_images.py` and `build_relief.py` run separately; all but the last refresh bundled assets.

Heights are mean sea level (AusBathyTopo, AusSeabed) or AHD (DoT), not low-tide chart datum.
DoT files: `https://s3-ap-southeast-2.amazonaws.com/transport.wa/Bathymetry/{Rasters,PointData}/`.
Requests to outside services use the User-Agent `chompchamp-pipeline/0.1`, with no personal details.
