// node check_chart.mjs a.pmtiles [b.pmtiles ...] points.json [region_check.json ...]: compare finished chart sections
// with the source grids (points.json from check_points.py, the others from build_metro.py). Reads the sections
// together with the planner's own chart reader.
// Exits 1 if any depth band, or any detailed area, is badly wrong.
import fs from 'node:fs';
import vm from 'node:vm';

const web = new URL('../../web/', import.meta.url);
vm.runInThisContext(fs.readFileSync(new URL('src/core.js', web), 'utf8'));
const pmtiles = vm.runInThisContext(`${fs.readFileSync(new URL('vendor/pmtiles.js', web), 'utf8')};pmtiles`);
const args = process.argv.slice(2);
const charts = args.filter((a) => a.endsWith('.pmtiles'));
const [points, ...detail] = args.filter((a) => !a.endsWith('.pmtiles'));
// All the sections together, as the planner and the app read them.
const C = globalThis.ChompCore;
const reader = new C.ChartSet();
for (const chart of charts) {
  const fd = fs.openSync(chart, 'r');
  const archive = new pmtiles.PMTiles({ getKey: () => chart, async getBytes(offset, length) {
    const b = Buffer.alloc(length);
    fs.readSync(fd, b, 0, length, offset);
    return { data: b.buffer.slice(b.byteOffset, b.byteOffset + length) };
  } });
  const header = await archive.getHeader();
  const meta = await archive.getMetadata();
  const id = C.chartSection(meta);
  reader.set(id, new C.ChartReader(async (z, x, y) => { const t = await archive.getZxy(z, x, y); return t && t.data; }, header.maxZoom,
    C.chartHasSource(meta)), [header.minLon, header.minLat, header.maxLon, header.maxLat]);
  console.log(`${id}: ${chart} (${(fs.statSync(chart).size / 1e6).toFixed(0)} MB)`);
}

// The same rules for each group of points: the 250 m grid outside the detailed areas, and the measured depths
// (surveys, soundings, LiDAR) inside them.
async function check(name, pts) {
  const bands = {};
  const regions = {};
  let sea = 0, sourced = 0;
  for (const [lon, lat, elev, band, region] of pts) {
    const r = await reader.at({ lat, lon });
    if (elev < -5) { sea++; if (r.source && r.source.src) sourced++; }
    const b = bands[band] ??= { n: 0, land: 0, good: 0 };
    b.n++;
    let good = false;
    if (r.land) b.land++;
    else if (r.depth) {
      // Contours are smoothed, so allow for the edges of a band.
      const tol = Math.max(3, -elev * 0.15);
      if (-elev >= r.depth[0] - tol && -elev <= r.depth[1] + tol) { b.good++; good = true; }
    }
    if (region) {
      const g = regions[region] ??= { n: 0, deep: 0, good: 0 };
      if (elev < -5) { g.deep++; if (good) g.good++; }
      g.n++;
    }
  }
  let failed = false;
  console.log(`${name}:`);
  for (const [band, b] of Object.entries(bands)) {
    const top = Number(band.split('..')[1]), bottom = Number(band.split('..')[0]);
    const rule = top <= -5 ? ['depth right', b.good / b.n, 0.97] : top <= -2 ? ['depth right', b.good / b.n, 0.9]
      : bottom >= 2 ? ['land', b.land / b.n, 0.97] : null;   // the shoreline itself is fuzzy
    const ok = !rule || rule[1] >= rule[2];
    if (!ok) failed = true;
    console.log(`  ${ok ? 'ok  ' : 'FAIL'} ${band.padEnd(14)} ${b.n} points, land ${b.land}, depth right ${b.good}`);
  }
  for (const [region, g] of Object.entries(regions)) {
    const ok = !g.deep || g.good / g.deep >= 0.95;
    if (!ok) failed = true;
    console.log(`  ${ok ? 'ok  ' : 'FAIL'} ${region.padEnd(14)} ${g.n} points, deeper than 5 m right ${g.good} of ${g.deep}`);
  }
  // Every depth should say where it came from (the "source" layer).
  console.log(`  ${sea && sourced / sea >= 0.99 ? 'ok  ' : 'FAIL'} source         ${sea} sea points, ${sourced} with a source`);
  if (!sea || sourced / sea < 0.99) failed = true;
  return failed || (name === '250 m grid' && Object.keys(bands).length < 10);
}
let failed = await check('250 m grid', JSON.parse(fs.readFileSync(points, 'utf8')));
if (detail.length) failed = (await check('Detailed areas', detail.flatMap((f) => JSON.parse(fs.readFileSync(f, 'utf8'))))) || failed;
if (failed) { console.error('Chart does not match the source grid'); process.exit(1); }
