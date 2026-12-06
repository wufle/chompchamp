  // ---- Vessels (AIS), from Open Waters AIS (Ais.kt) ---------------------------------------------------------------------------
  // Only while the layer is on and the page is on screen: about once a minute for the area on screen. Shown live, never
  // stored or exported (AISHub's terms). A browser can't set its own User-Agent, so requests can't carry the app's.
  const AIS_API = 'https://ais.openwaters.io/v1/vessels';
  const AIS_OLD_MS = 10 * 60000, AIS_GREY = '#78909C';
  const ais = { all: [], fetched: null, lastTry: 0, failures: 0, busy: false, lastOk: 0, timer: 0, running: false,
    // Tracks asked for from a vessel's details: mmsi → { track, at }. In memory while shown, never saved (AISHub's terms).
    tracks: new Map(), trackBusy: false };
  const AIS_TRACK_EVERY_MS = 5 * 60000;
  const aisOn = () => layerState('ais', false).on;
  const aisVessels = (now = Date.now()) => ais.all.filter((v) => now - v.seen <= setting('ais_age') * 60000);

  /** The layer was switched on or off. Off: forget everything. */
  function aisChanged() {
    const on = aisOn();
    $('aislabel').hidden = !on;
    if (!on) {
      clearTimeout(ais.timer);
      Object.assign(ais, { all: [], fetched: null, lastTry: 0, failures: 0, lastOk: 0, running: false });
      ais.tracks.clear();
      drawAis();
      return;
    }
    if (!ais.running) { ais.running = true; aisTick(); }
  }
  function aisTick() {
    clearTimeout(ais.timer);
    if (!aisOn()) { ais.running = false; return; }
    if (document.visibilityState === 'visible') { aisFetch(); aisRefreshTracks(); }
    drawAis();
    ais.timer = setTimeout(aisTick, 5000);
  }
  document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible' && ais.running) aisTick(); });

  function aisFetch() {
    if (ais.busy || navigator.onLine === false) return;
    const b = map.getBounds(), want = C.aisClip({ s: b.getSouth(), w: b.getWest(), n: b.getNorth(), e: b.getEast() });
    if (!(want.n > want.s && want.e > want.w)) return;
    const now = Date.now();
    const due = ais.failures > 0 ? 30000 * 2 ** Math.min(3, ais.failures - 1)   // 30 s, 1, 2, then 4 min
      : !ais.fetched || !C.aisContains(ais.fetched, want) ? 10000 : 60000;
    if (now - ais.lastTry < due) return;
    ais.lastTry = now; ais.busy = true;
    const box = C.aisPad(want);
    const url = `${AIS_API}?bbox=${[box.s, box.w, box.n, box.e].map((x) => x.toFixed(2)).join(',')}&max_age=${setting('ais_age') * 60}`;
    (async () => {
      try {
        const r = await fetch(url, { referrerPolicy: 'no-referrer', credentials: 'omit' });
        if (r.status !== 200) throw new Error(`HTTP ${r.status}`);
        const text = await r.text();
        if (text.length > 8e6) throw new Error('answer too big');
        const list = C.parseVessels(JSON.parse(text));
        if (aisOn()) Object.assign(ais, { all: list, fetched: box, failures: 0, lastOk: Date.now() });
      } catch (e) { ais.failures++; }
      ais.busy = false;
      drawAis();
    })();
  }

  /** The last 24 hours of a vessel's track (Ais.showTrack); throws a message to show. */
  async function aisTrack(mmsi) {
    let r;
    try { r = await fetch(`${AIS_API}/${mmsi}/track`, { referrerPolicy: 'no-referrer', credentials: 'omit' }); } catch (e) { throw new Error("Couldn't load the track. It needs the internet."); }
    if (r.status !== 200) throw new Error("Couldn't load the track. It needs the internet.");
    const t = C.parseTrack(JSON.parse(await r.text()));
    if (!t.parts.length) throw new Error('No track was heard for this vessel in the last 24 hours.');
    return t;
  }
  async function aisShowTrack(mmsi) {
    snack('Loading the track…');
    try { const track = await aisTrack(mmsi); if (aisOn()) { ais.tracks.set(mmsi, { track, at: Date.now() }); drawAis(); } } catch (e) { snack(e.message); }
  }
  /** Fetch shown tracks again every few minutes, one at a time, so they keep up with the vessel. */
  function aisRefreshTracks() {
    if (ais.trackBusy) return;
    const now = Date.now(), due = [...ais.tracks].find(([, t]) => now - t.at > AIS_TRACK_EVERY_MS);
    if (!due) return;
    const [mmsi, t] = due;
    t.at = now;   // not again for a while, even if this fails
    ais.trackBusy = true;
    aisTrack(mmsi).then((track) => { if (ais.tracks.has(mmsi)) { ais.tracks.set(mmsi, { track, at: now }); drawAis(); } }, () => {}).finally(() => { ais.trackBusy = false; });
  }
  function drawAis() {
    const now = Date.now(), list = aisOn() ? aisVessels(now) : [];
    setData('ais', list.map((v) => {
      const dir = v.heading ?? v.cog, moving = C.vesselMoving(v), old = now - v.seen > AIS_OLD_MS;
      // Turned to its heading when it sends one, to its course over ground if not. No heading line (Ais.kt).
      const icon = `ais-${moving && dir !== null ? 'move' : 'stop'}${old ? '-old' : ''}`;
      return point(v, { mmsi: String(v.mmsi), name: C.vesselLabel(v), icon, rot: moving ? dir ?? 0 : 0 });
    }));
    // Where it will be at the end of the vector time, if it was heard recently.
    const z = map.getZoom(), vecs = list.filter((v) => C.vesselMoving(v) && v.sog !== null && v.cog !== null && now - v.seen <= AIS_OLD_MS)
      .map((v) => [C.Vectors.of(v, v.cog, v.sog, vectorMin(), z), v.cog]).filter(([x]) => x);
    setData('ais-vector', vecs.map(([x]) => line([x.from, x.to])));
    setData('ais-vector-marks', vecs.flatMap(([x, cog]) => vectorMarks(x, cog, 'vec-ais', false)));
    // Tracks asked for, until hidden (or the layer is switched off), joined on to the vessel while it's on the map.
    const byMmsi = new Map(list.map((v) => [v.mmsi, v]));
    setData('ais-track', [...ais.tracks].flatMap(([mmsi, t]) => C.trackLines(t.track, byMmsi.get(mmsi)).map((pts) => line(pts))));
    $('cleartracks').hidden = !(aisOn() && ais.tracks.size);
    $('aislabel').textContent = aisStatus();
  }
  /** A short line by the map, with the credit AISHub asks to see next to its data. */
  function aisStatus() {
    if (!ais.lastOk) return ais.failures > 0 ? 'AIS: no connection' : 'AIS: loading…';
    const n = aisVessels().length, age = Math.floor((Date.now() - ais.lastOk) / 60000);
    return `AIS: Open Waters, AISHub contributors\n${n} vessel${n === 1 ? '' : 's'}${age >= 3 ? `\nNo update for ${age} min` : ''}`;
  }
  $('aislabel').onclick = () => showAisInfo();
  $('cleartracks').onclick = () => { ais.tracks.clear(); drawAis(); };

  /** Arrow for a moving vessel, dot for a stopped one. 22 units at 2x. */
  function aisIcon(moving, colour) {
    const n = 22, cv = Object.assign(document.createElement('canvas'), { width: n * 2, height: n * 2 }), c = cv.getContext('2d');
    c.scale(2, 2); c.lineJoin = 'round';
    const m = n / 2;
    c.beginPath();
    if (moving) { c.moveTo(m, m - 9); c.lineTo(m + 6, m + 8); c.lineTo(m, m + 4.5); c.lineTo(m - 6, m + 8); c.closePath(); } else c.arc(m, m, 4.5, 0, 7);
    c.fillStyle = colour; c.fill(); c.strokeStyle = '#ffffff'; c.lineWidth = 1.4; c.stroke();
    return c.getImageData(0, 0, n * 2, n * 2);
  }
  function addAisIcon(id) {
    if (!map.getStyle()) return;
    if (map.hasImage(id)) map.removeImage(id);
    map.addImage(id, aisIcon(id.includes('move'), id.endsWith('-old') ? AIS_GREY : aisColour()), { pixelRatio: 2 });
  }
  /** The colour or size changed in Display. */
  function styleAis() {
    for (const id of ['ais-move', 'ais-stop', 'ais-move-old', 'ais-stop-old']) if (map.hasImage(id)) addAisIcon(id);
    for (const id of ['vec-ais-1', 'vec-ais-6']) if (map.hasImage(id)) addVectorIcon(id);
    for (const id of ['ais', 'ais-vector-marks']) if (map.getLayer(id)) map.setLayoutProperty(id, 'icon-size', look().ais_scale);
    for (const id of ['ais-vector', 'ais-track']) if (map.getLayer(id)) map.setPaintProperty(id, 'line-color', aisColour());
  }

  function showVessel(v) {
    const b = lastPos(), min = Math.floor((Date.now() - v.seen) / 60000);
    const size = v.length > 0 ? `${C.Units.short(v.length)}${v.beam > 0 ? ` × ${C.Units.short(v.beam)}` : ''}` : null;
    const lines = [[C.vesselType(v.type), size, C.vesselStatus(v.navStatus)].filter(Boolean).join(' · '),
      `Last heard ${min < 1 ? 'less than a minute ago' : `${min} min ago`}`,
      v.sog !== null ? `${C.Units.speedText(v.sog)}${v.cog !== null && C.vesselMoving(v) ? ` → ${C.fmtBearing(v.cog)}` : ''}` : null,
      b ? C.fromBoat(b, v) : null, v.destination ? `Destination: ${v.destination}` : null,
      [`MMSI ${v.mmsi}`, v.callsign || null, v.flag || null].filter(Boolean).join(' · '), C.fmtPos(v)].filter(Boolean);
    const link = (text, href) => el('a.link', { href, target: '_blank', rel: 'noopener noreferrer' }, text);
    // Its track for the last 24 hours, fetched when asked for and kept only while it's on the map (AISHub's terms).
    const shown = ais.tracks.has(v.mmsi);
    dialog(C.vesselLabel(v), [el('p.msg', {}, lines.join('\n')), link('Open Waters AIS', 'https://openwaters.io/ais/'), el('br', {}),
      v.source === 'aisstream' ? link('Received by aisstream.io', 'https://aisstream.io') : link('Data: AISHub contributors', 'https://www.aishub.net')],
    [[shown ? 'Hide track' : 'Show track (24 h)', 'track', 'neutral'], ['OK', true, 'primary']]).then((a) => {
      if (a !== 'track') return;
      if (shown) { ais.tracks.delete(v.mmsi); drawAis(); } else aisShowTrack(v.mmsi);
    });
  }
  function showAisInfo() {
    const link = (text, href) => [el('a.link', { href, target: '_blank', rel: 'noopener noreferrer' }, text), el('br', {})];
    dialog('Vessels (AIS)', ['Boats that transmit AIS, picked up by volunteer shore stations and passed on over the internet. Positions run a minute ' +
      "or more behind, and boats without AIS or out of range of a station aren't shown.",
    'Arrow: moving, pointing the way its bow does; the dashed line shows where it will be at the end of the vector time (Display). Dot: stopped. ' +
      'Grey: not heard for 10 minutes. Tap a vessel for its details and its track for the last 24 hours. ' +
      'Change how long they stay in Settings, the size in Display and the opacity in Layers.',
    ...link('Open Waters AIS', 'https://openwaters.io/ais/'), ...link('Data: AISHub contributors', 'https://www.aishub.net'), ...link('aisstream.io', 'https://aisstream.io')],
    [...(ais.tracks.size ? [['Hide tracks', 'hide', 'neutral']] : []), ['OK', true, 'primary']]).then((a) => { if (a === 'hide') { ais.tracks.clear(); drawAis(); } });
  }
