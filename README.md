# ChompChamp

<img src="branding/logo.svg" alt="ChompChamp logo: a goofy blowfish about to chomp a hook" width="120">

A free, offline fishing chartplotter for Android. Western Australia first.

![ChompChamp on a tablet: 5 m reef relief in Cockburn Sound, the chart of Cockburn Sound, wind forecast streaks off Kalbarri, and a route from Geraldton out to the Abrolhos Islands](docs/images/banner.webp)

Depths, contours, fishing zones, reef relief, satellite, tides, wind, swell, bag limits and a catch log. Works with no
signal. Built only from free public data.

> ⚠️ **NOT FOR NAVIGATION.** A hobby project, not an official chart (those come from the Australian Hydrographic
> Office). Rocks, reefs, bars and wrecks are missing and depths can be badly wrong. Depths are from about mean sea
> level, so there is **less water than shown at low tide**. Zones may be incomplete or out of date: check the rules with
> [DPIRD](https://www.dpird.wa.gov.au/) and [Parks Australia](https://parksaustralia.gov.au/marine/). Use at your own risk.

## Install

Android 8.0 or newer. From the [**latest release**](https://github.com/wufle/chompchamp/releases/latest):

| File | What it is | Needed? |
|---|---|---|
| `chompchamp-<version>.apk` | The app | Yes |
| `wa-south.pmtiles` (~105 MB) | Offline chart, Kalbarri to Esperance and the SA border: depths, contours, coast, zones | Yes, for the south |
| `wa-north.pmtiles` (~80 MB) | Offline chart, Shark Bay to the Kimberley | Yes, for the north |
| `wa-relief.pmtiles` (~55 MB) | Offline 5 m seabed imagery, ~30 nearshore areas | Optional (streams when online) |
| `chompchamp-planner.html` | [Planner](#planner-pc-and-iphone) for PC (also [on the web](https://wufle.github.io/chompchamp/)) | Optional |

1. **Install the APK.** Allow "install unknown apps" when asked. It isn't on the Play Store, so Play Protect may warn.
2. **Allow location.**
3. **Add the chart:** with no chart installed, the app offers to download one at start, with the section for where you
   are ticked; tick any others you fish. Later: ☰ → **Charts, offline areas & updates… → Download charts…**. Or
   download the files yourself and use **Import chart or relief file…** (don't unzip them). Sections show together and
   replace the older single `wa.pmtiles`.
4. **Seabed imagery (optional):** tick the reef relief pack too, or import `wa-relief.pmtiles`.
5. **Satellite offline (optional):** ☰ → Charts, offline areas & updates… → **Save an area for offline use…**, fill the
   screen with your area, **Download this area**.

**Updates:** ☰ → Charts, offline areas & updates → **Check for updates…** downloads a new app, chart or relief pack
from GitHub. Your data is kept. Automatic checks are off unless you turn them on in Settings. Uninstalling deletes
your data, so export first (☰ → Data). Photos aren't exported yet.

**Problems?** *Blank map:* no chart imported for that part of the coast, or you're outside WA. *"App not installed":* an older copy was signed with
a different key; export, uninstall, reinstall. *"That isn't a .pmtiles chart file":* a zip or partial download.

Official builds are signed with this certificate (SHA-256):
`0D:D2:B4:04:B7:83:0C:A0:D3:0F:F4:CD:2A:69:5C:17:57:E0:1A:1B:6F:D2:42:18:CF:38:CB:96:32:F0:D6:46`

## What it does

Four modes, from the button at the top:

- **Chart:** depth shading, contours, labels and zones (no fishing red, restricted orange, parks green). Alerts when
  you enter a no-fishing zone. Tap a zone for its rules. Long-press for depth, tide, where the depth came from and how
  good it is, "Navigate here" or "Add mark". **Measure** gives the bearing and distance between two points you drag,
  or from the boat as an EBL and range ring (VRM) that move with it.
- **Route:** tap to add waypoints. Distance and time, saved routes, and **Check** for land, shallows, wrecks,
  rocks and no-fishing zones.
- **Navigate:** BRG, DTW, XTE, VMG, TTG and ETAs; moves on to the next waypoint at the arrival radius, or once you've
  rounded this one, however wide.
- **Fish:** drift prediction, anchor alarm, nearest mark. The anchor alarm keeps watching with the phone locked (which
  uses more battery) and sounds like an alarm clock if the boat leaves the circle or GPS is lost for a minute. **Mark**
  logs the catch and spot together (species, size, kept/released, bait, photos), warning before you keep a protected,
  closed, undersize or over-bag fish.

| Chart | Route | Long-press |
|:---:|:---:|:---:|
| <img src="docs/images/cockburn-sound.webp" width="260" alt="Chart mode over Cockburn Sound and Garden Island, with depth shading, contours, nav marks and place names over satellite imagery"> | <img src="docs/images/route.webp" width="260" alt="Route mode: four waypoints from Geraldton out to the Abrolhos, 29.1 nm, 1 h 57 m at 15 knots"> | <img src="docs/images/depth-info.webp" width="260" alt="Long-press popup off Rottnest: position, estimated depth 8 to 10 m, tide now and depth now"> |
| <sub>Cockburn Sound, from 5 m surveys</sub> | <sub>Geraldton to the Abrolhos</sub> | <sub>Depth, tide and depth now</sub> |

Also in the ☰ menu:

- **Search places:** towns, ramps, jetties, islands, reefs, bays. Ramps show lanes and trailer bays. Or type a position
  in any common format (`-32.0533, 115.7491`, `32°03.198'S 115°44.946'E`, degrees-minutes-seconds) to go there and
  mark it or navigate to it. Offline.
- **Bag & size limits:** for where you are, with pictures and closed seasons. Copied by hand from DPIRD's guide and not
  self-updating, so check the [current rules](https://www.dpird.wa.gov.au/individuals/recreational-fishing/recreational-fishing-rules/recreational-bag-and-size-limits/).
- **Share a mark:** tap a mark, then **Share**, to send its name, position and depth in a message, with a link. Whoever
  gets it can save it in the app, or see it on the web planner without installing anything. On Android the link opens
  the app if it's installed; some message apps show the web planner first, which has an **Open in the app** button. The link can also be pasted into Search places.
- **Trips & catches:** tap **Record** (or start a route, or mark a catch). Hold it to stop. Keeps recording with the screen
  off. Each trip has its track, speed chart, stats and catches; export as GPX or CSV. Pick the line colour of a trip shown
  on the map in Display.
- **Wind, waves & tide:** wind streaks and sea & swell on the map, week charts, and tides worked out on the device
  (EOT20; within ~0.1 m of the Fremantle, Esperance, Port Hedland and Broome gauges). Forecasts download for the area on
  screen and are kept for offline use.
- **Vessels (AIS)** (online): nearby boats from volunteer stations. Tap one for its details and its track for the last
  24 hours. For interest, not collision avoidance.
- **Velocity vectors:** your boat and AIS vessels show where they'll be in 3, 6, 12 or 30 minutes (Display), drawn as an
  ECDIS draws them: a line along the course over ground with a mark every minute and a bigger one every six; AIS vectors
  are dashed, and each vessel's arrow points the way its bow does.

| Bag & size limits | Zone details | Zones |
|:---:|:---:|:---:|
| <img src="docs/images/bag-limits.webp" width="260" alt="Bag and size limits panel searching snapper in the West Coast area, with pictures, sizes and closed seasons"> | <img src="docs/images/zone.webp" width="260" alt="Tapping a zone: Abrolhos Islands Fish Habitat Protection Area, its order and source"> | <img src="docs/images/abrolhos.webp" width="260" alt="Kalbarri to Geraldton and the Abrolhos Islands, with restricted areas in orange and no-fishing zones in red"> |
| <sub>Limits where you are</sub> | <sub>Tap a zone for its rules</sub> | <sub>Kalbarri to the Abrolhos</sub> |

| Wind | Sea & swell | Tide |
|:---:|:---:|:---:|
| <img src="docs/images/wind.webp" width="260" alt="Wind forecast streaks drifting over the coast from Shark Bay to Geraldton"> | <img src="docs/images/waves.webp" width="260" alt="Sea and swell: combined wave height as colour, with swell arrows and heights in metres"> | <img src="docs/images/tide.webp" width="260" alt="Wind, waves and tide panel: tide now, a two-day tide curve, and the next highs and lows"> |
| <sub>ECMWF 9 km</sub> | <sub>Height and swell direction</sub> | <sub>Worked out offline</sub> |

**Make it yours:** data fields per mode (drag, resize, group), every layer on/off with its own opacity, button and panel
size and transparency, and your boat: tinny, yacht, kayak, rubber duck, pirate ship and more. **Units** (Settings): boat
and wind speed in kn, km/h, mph or m/s, distance in nm, km or miles, depth in metres, feet or fathoms, and waves and tide
in metres or feet. **Data:** snapshots, backup files and GPX import/export.

| Layers | Display |
|:---:|:---:|
| <img src="docs/images/layers-panel.webp" width="260" alt="Map layers panel: a switch and opacity slider for each layer"> | <img src="docs/images/display.webp" width="260" alt="Display panel: boat size and opacity, scale bar, AIS colour and a row of boat shapes"> |

### Layer by layer

Each layer comes from its own free source, and each can be switched off or faded. Here they are over Rottnest Island:

<p align="center"><img src="docs/images/layers-stack.webp" width="720" alt="Exploded view of the map layers over Rottnest Island, bottom to top: satellite, depth shading, land, 5 m reef relief, contours and depth labels, fishing zones and marine parks, nav marks, hazards and place names"></p>

![Each map layer over Rottnest Island on its own (satellite, depth shading, land, reef relief, contours, zones, marks and names), then all of them together](docs/images/layers-grid.webp)

### Cockburn Sound up close

Around the South West's harbours and towns, from Kalbarri and the Abrolhos to Esperance, depths come from WA DoT 5 m
surveys, soundings and LiDAR (about 10 m), and over the shelf between them from GA's 30 m grid and multibeam surveys,
not the 250 m national grid. With reef relief on, you see the seabed: channels, banks and the deep basin.

| Reef relief | Closer: Woodman Point | Same spot, chart only |
|:---:|:---:|:---:|
| <img src="docs/images/cockburn-relief.webp" width="260" alt="Cockburn Sound with the 5 m reef relief layer: shallow banks in red and yellow, the deep basin in blue"> | <img src="docs/images/cockburn-relief-close.webp" width="260" alt="Reef relief zoomed in near Woodman Point and Jervoise Bay: seagrass banks, channels and the basin edge in fine detail"> | <img src="docs/images/cockburn-chart-close.webp" width="260" alt="The same view near Woodman Point with relief off: depth shading, 5 m survey contours and nav marks"> |

## Planner (PC and iPhone)

The phone app in a browser, reading the same chart sections, offline once opened: same modes, panels, data fields,
tides, wind, AIS, trips and catch log. Swap data with the phone by backup or GPX. It can't save satellite imagery
offline or keep photos.

- **PC:** download `chompchamp-planner.html` and the chart sections, open the HTML and pick them (once). Right-click
  where the phone long-presses. Keep the file's name and place: some browsers tie your data to it.
- **iPhone:** in Safari, download `wa-south.pmtiles` (or `wa-north`), open [wufle.github.io/chompchamp](https://wufle.github.io/chompchamp/),
  **Share → Add to Home Screen**, open it from there and pick the chart. GPS only runs while it's open with the screen
  on. Not yet tested on a real iPhone.

Data stays in that browser, so export a backup now and then.

## Privacy

No accounts, ads or analytics. Your position, trips, catches, marks and photos stay on the phone unless you export
or share them (or Android's device backup copies them). Your position is never sent. Online, these see your IP address and the
area on screen:

- **Map imagery:** WA Government (SLIP) and Digital Earth Australia.
- **Wind and waves:** Open-Meteo, when a forecast downloads.
- **AIS layer:** Open Waters, about once a minute (logs kept 90 days).
- **Update checks:** GitHub, only when you ask or turn on automatic checks.
- **Google Images** on a fish opens a Google search.

## Data sources and licences

The code is [MIT](LICENSE). **The data isn't:** each layer keeps its source's licence (including the bundled
`hazards.geojson` and `places.geojson`). **Marine park outlines are non-commercial**, so don't sell charts with them.

| Layer | Source | Licence |
|---|---|---|
| Depth, contours, land (statewide, 250 m) | Geoscience Australia, [AusBathyTopo 250m (Australia) 2026](https://pid.geoscience.gov.au/dataset/ga/151280). Incorporates source bathymetry data reproduced under licence by permission of the Australian Hydrographic Office © Commonwealth of Australia 2009-2026 | CC BY 4.0 |
| Depth, contours: detailed areas (about 10 m) at Kalbarri, the Abrolhos, Geraldton, Dongara, Jurien Bay, Lancelin, Two Rocks to Preston Beach (with Rottnest, Cockburn Sound, the Swan and Canning rivers, Mandurah and Peel–Harvey), Bunbury and Geographe Bay, Augusta and Cape Leeuwin, Walpole to Albany, Bremer Bay, Hopetoun and Esperance | WA Department of Transport 5 m composite grids (DOT-022) and point soundings (DOT-021), 1972–2014. Heights relative to AHD (about mean sea level), not chart datum | CC BY 4.0 |
| Depth, contours: the west coast shelf from Kalbarri to Cape Leeuwin (about 30 m), and LiDAR and multibeam in the detailed areas there | Geoscience Australia's [AusBathyTopo 30m (Perth) 2026](https://ecat.ga.gov.au/geonetwork/srv/eng/catalog.search#/metadata/61a348f7-077f-476a-b8a2-b8e3feb2a304), incorporating data © Commonwealth of Australia (AHO) | CC BY 4.0 |
| Depth, contours: survey grids in Geographe Bay, off Cape Leeuwin, at Esperance and over the Bremer, Albany and Leeuwin canyons | © Commonwealth of Australia (Geoscience Australia), via [AusSeabed](https://www.ausseabed.gov.au/): [Geographe Marine Park 5 m grid 2018](https://pid.geoscience.gov.au/dataset/ga/121158), [South-west Corner Marine Park survey 2020–21](https://pid.geoscience.gov.au/dataset/ga/145281), Recherche Archipelago surveys [2003](https://pid.geoscience.gov.au/dataset/ga/145655) and [2005](https://pid.geoscience.gov.au/dataset/ga/145658) (with Curtin University), [Bremer, Leeuwin and Perth canyons survey 2020](https://pid.geoscience.gov.au/dataset/ga/145543) (RV Falkor) | CC BY 4.0 |
| Depth, contours: hydrographic surveys off Cape Leeuwin and Cape Arid | © Commonwealth of Australia (Australian Hydrographic Office), Hydroscheme Industry Partnership Program, via AusSeabed: [Cape Leeuwin 2022–23](https://pid.geoscience.gov.au/dataset/ga/149146), [Cape Pasley to Pollock Reef 2025](https://pid.geoscience.gov.au/dataset/ga/151055) | CC BY 4.0 |
| Coastline, breakwaters, jetties, rocks and islets, river, estuary and marina outlines (detailed areas) | © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright) | ODbL 1.0 |
| Breakwaters, groynes, jetties and wharves missing from OpenStreetMap (detailed areas) | WA Department of Transport, Coastal Infrastructure DOT (DOT-020), via [SLIP](https://public-services.slip.wa.gov.au/public/rest/services/SLIP_Public_Services/Infrastructure_and_Utilities/MapServer/34) | CC BY 4.0 |
| No-fishing / restricted zones | WA DPIRD Fisheries Guide, consolidated notices and orders (DPIRD-061), via [SLIP](https://public-services.slip.wa.gov.au/public/rest/services/SLIP_Public_Services/DPIRD_Fisheries_Guide/MapServer) | CC BY 4.0 |
| State marine park outlines | WA DBCA Legislated Lands and Waters (DBCA-011) | CC BY-NC 4.0 (non-commercial) |
| Commonwealth marine park zones | Australian Marine Parks © Commonwealth of Australia (DCCEEW), via [Parks Australia](https://gis.environment.gov.au/gispubmap/rest/services/ogc_services/Australian_Marine_Parks/FeatureServer) | CC BY 4.0 |
| Reef relief (5 m, ~30 nearshore areas) | WA Department of Transport bathymetry imagery, via [SLIP](https://public-services.slip.wa.gov.au/public/rest/services/Landgate_Public_Maps/WA_Bathymetry/MapServer) | CC BY 4.0 |
| Navigation marks | WA Department of Transport, Navigation Aids (DOT-004), via SLIP | CC BY 4.0 |
| Wrecks, rocks, obstructions | © OpenStreetMap contributors (OpenSeaMap seamark tags) | ODbL 1.0 |
| Place names | © OpenStreetMap contributors | ODbL 1.0 |
| Boat ramps, harbours, public jetties | WA Department of Transport, Public Boat Ramps (DOT-033) and Maritime Facility Locations (DOT-030), via SLIP | CC BY 4.0 |
| Wind forecast | [Open-Meteo.com](https://open-meteo.com/), ECMWF IFS 9 km open data | CC BY 4.0 |
| Wave forecast (sea and swell) | MFWAM via [Open-Meteo.com](https://open-meteo.com/): generated using E.U. Copernicus Marine Service Information ([doi:10.48670/moi-00017](https://doi.org/10.48670/moi-00017)) | Copernicus Marine licence (free, with attribution) |
| Tide predictions | EOT20 global ocean tide model, Hart-Davis et al. 2021, DGFI-TUM ([doi:10.17882/79489](https://doi.org/10.17882/79489)) | CC BY 4.0 |
| Satellite | © Geoscience Australia, [Digital Earth Australia](https://www.dea.ga.gov.au): coast from [DEA Tidal Composites](https://knowledge.dea.ga.gov.au/data/product/dea-tidal-composites/) (Sentinel-2, low tide, 2024), inland from [DEA GeoMAD](https://knowledge.dea.ga.gov.au/data/product/dea-geometric-median-and-median-absolute-deviation-landsat/) (Landsat 8 and 9, 2025). Contains modified Copernicus Sentinel and USGS Landsat data | CC BY 4.0 |
| Vessels (AIS) | [Open Waters AIS](https://openwaters.io/ais/), passing on AIS from [AISHub](https://www.aishub.net) contributors and [aisstream.io](https://aisstream.io) | Not open data. Free for personal use and display with credit; AISHub's terms don't allow passing on the raw data, so the app never stores or exports it. aisstream.io publishes no licence |
| Bag and size limits | Facts from WA DPIRD's [Recreational fishing guide 2026](https://www.dpird.wa.gov.au/siteassets/documents/fisheries/recreational/guides-and-infographics/recreational-fishing-guide.pdf) (June 2026, edition 2), checked 25 November 2026. The guide is © State of Western Australia with no open licence, so only the limits, dates and places are used, in our own words | Not open data |
| Closure areas for bag limits | WA DPIRD Fisheries Guide (DPIRD-061), via SLIP, simplified | CC BY 4.0 |
| Species pictures | [iNaturalist](https://www.inaturalist.org) observers and [Wikimedia Commons](https://commons.wikimedia.org) contributors, resized. Credits in [species_images.json](pipeline/species_images.json) and in the app | Public domain, CC0, CC BY or CC BY-SA, by picture |
| Label font | Noto Sans, via [OpenFreeMap](https://openfreemap.org) glyphs | SIL OFL 1.1 |

**Zone classification** (`pipeline/scripts/fetch_zones.py`) goes by each area's schedule heading, not the order's
title: marine park orders ban fishing park-wide, then allow it back by schedule.

- `notake` (red): sanctuaries, wreck sites, single-area "Prohibition on Fishing" orders (Burswood Lake, Esperance Jetty,
  Greens Pool, Hamelin Pool, Bernier Island), and Commonwealth National Park (II) and Sanctuary (Ia) zones.
- `restricted` (orange): recreation, special purpose and protected areas, fish habitat protection areas, Abrolhos reef
  observation areas, gear and netting rules. Fishing allowed with limits.
- `park` (green outline): general use and other marine park waters.
- Commercial-only closures and whole-park schedules are skipped.

Depth and no-fishing alerts read the chart file, so they work with the boat off screen (and vibrate with the screen
off while recording or anchored). The route check reads the chart file too, every 10 m along the route. The anchor alarm
stops if you swipe ChompChamp away from the recent apps (a notification says so). Isolated rocks
known only from official surveys (AHO ENCs) aren't in any free dataset.

## Roadmap

- [x] High-detail South West, Kalbarri to Esperance (DoT surveys, GA's 30 m grid, AusSeabed surveys)
- [ ] High-detail areas further north (DoT surveys at Carnarvon, Exmouth, Dampier, Broome)
- [ ] GA's 30 m Northern Australia grid
- [ ] Depths adjusted to chart datum
- [ ] Photos in backups
- [ ] Sea surface temperature and chlorophyll (IMOS)
- [ ] DoT tide stations and marine weather
- [ ] Other states

Done: the 2026 national depth grid, offline fonts, off-screen zone alerts, offline satellite, in-app updates, planner with GPS, tides, weather and
catches, bag and size limits.

## For developers

```
android/     Kotlin app, MapLibre Native, reads a local .pmtiles chart
pipeline/    Builds the offline chart sections (wa-south.pmtiles, wa-north.pmtiles) and relief pack from public data
web/         Planner: plain JavaScript, built into one HTML file and the website
branding/    Logo; make_icon.py writes the launcher icons
.github/     CI: APK on every push to android/; chart and relief on demand
```

- **App:** `cd android && ./gradlew assembleDebug` (JDK 17 + Android SDK). Every push builds an APK artifact (7 days).
- **Chart** (Python 3.12+, GDAL, `unzip`, `curl`, tippecanoe 2.17+; first run downloads ~4 GB):
  ```sh
  python3 -m venv .venv && .venv/bin/pip install -r pipeline/requirements.txt
  PY="$PWD/.venv/bin/python" ./pipeline/build.sh      # -> pipeline/out/wa-south.pmtiles, wa-north.pmtiles
  ```
- **Relief pack** (`pip install pillow pmtiles`): `python3 pipeline/scripts/build_relief.py pipeline/out/wa-relief.pmtiles`
- **Refresh bundled data:** `fetch_zones.py pipeline/build/zones.geojson`, `fetch_hazards.py` and `fetch_places.py`
  (into `android/app/src/main/assets/`), and `fetch_tides.py /tmp/eot20` (2.3 GB; numpy, scipy, netCDF4), all in
  `pipeline/scripts/`.
- **Workflows:** *Build WA chart data* and *Build WA reef relief pack* make artifacts, and only publish a release if
  **publish** is ticked.
- **Release:** *Release* builds and signs the app and planner, adds the charts and relief pack from the latest release (or
  from the `charts_run` / `relief_run` build), and only publishes if **publish** is ticked. It needs release notes, a new
  `versionName` and a higher `versionCode`.
- **Planner:** `python3 web/build.py`, test with `node web/test.mjs`, publish with `gh workflow run planner.yml -f deploy=true`.

Outside the detailed areas (`REGIONS` in `pipeline/scripts/build_metro.py`) the 250 m grid is smoothed before contouring: it looks better but adds no detail.

### Signing

Every APK must be signed with the same key or Android won't update the app. CI reads it from three secrets:
`ANDROID_KEYSTORE_B64` (base64 PKCS12 keystore), `ANDROID_KEYSTORE_PASSWORD` and `ANDROID_KEY_ALIAS`. Create them once
with `scripts/create-signing-key.sh` (needs `openssl` and `gh`) and back up the keystore outside the repo. Forks get a
throwaway key (`-tempkey` in the filename) and can't update an official install.
