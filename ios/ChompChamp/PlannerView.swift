import SwiftUI
import WebKit

private let plannerBackground = UIColor(red: 0x10 / 255, green: 0x1C / 255, blue: 0x2B / 255, alpha: 1)

/// The planner page in a full-screen WebView. The Swift shell adds what a browser can't do.
struct PlannerView: UIViewRepresentable {
    func makeCoordinator() -> PlannerController { PlannerController() }
    func makeUIView(context: Context) -> WKWebView { context.coordinator.webView }
    func updateUIView(_ webView: WKWebView, context: Context) {}
}

final class PlannerController: NSObject, WKScriptMessageHandler {
    let webView: WKWebView
    private let scheme = PlannerSchemeHandler()
    private let location = LocationService()
    private let documents = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
    private var maxFootprintMB = 0.0

    override init() {
        let config = WKWebViewConfiguration()
        config.setURLSchemeHandler(scheme, forURLScheme: PlannerSchemeHandler.scheme)
        config.defaultWebpagePreferences.allowsContentJavaScript = true
        config.allowsInlineMediaPlayback = true
        webView = WKWebView(frame: .zero, configuration: config)
        super.init()

        webView.isOpaque = false
        webView.backgroundColor = plannerBackground
        webView.scrollView.isScrollEnabled = false
        webView.scrollView.bounces = false
        webView.scrollView.contentInsetAdjustmentBehavior = .never

        location.onFix = { [weak self] fix in
            guard let self, let data = try? JSONSerialization.data(withJSONObject: fix),
                  let json = String(data: data, encoding: .utf8) else { return }
            self.webView.evaluateJavaScript("window.chompNative && window.chompNative._fix(\(json));")
        }
        location.onError = { [weak self] code in
            self?.webView.evaluateJavaScript("window.chompNative && window.chompNative._error(\(code));")
        }
        location.onLog = { [weak self] text in self?.log(text) }

        let content = config.userContentController
        content.add(self, name: "native")
        content.add(self, name: "spike")
        content.addUserScript(WKUserScript(source: Scripts.nativeBridge, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        // Spike instrumentation: only when a chart was staged into the app bundle.
        let staged = scheme.stagedCharts
        if !staged.isEmpty {
            content.addUserScript(WKUserScript(source: Scripts.errorHook, injectionTime: .atDocumentStart, forMainFrameOnly: true))
            content.addUserScript(WKUserScript(source: Scripts.importStagedCharts(staged), injectionTime: .atDocumentEnd, forMainFrameOnly: true))
            // The pan/zoom benchmark and automatic GPS test only run in the simulator.
            #if targetEnvironment(simulator)
            content.addUserScript(WKUserScript(source: Scripts.probe, injectionTime: .atDocumentEnd, forMainFrameOnly: true))
            Timer.scheduledTimer(withTimeInterval: 2, repeats: true) { [weak self] _ in self?.sampleMemory() }
            #endif
        }

        webView.load(URLRequest(url: URL(string: "\(PlannerSchemeHandler.scheme)://\(PlannerSchemeHandler.host)/index.html")!))
        log("launched; staged charts: \(scheme.stagedCharts)")
    }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? [String: Any] else { return }
        if message.name == "native" {
            handleNative(body)
            return
        }
        let type = body["type"] as? String ?? ""
        if type == "done", var result = body["result"] as? [String: Any] {
            result["appFootprintMB"] = round(footprintMB() * 10) / 10
            result["appPeakFootprintMB"] = round(maxFootprintMB * 10) / 10
            if JSONSerialization.isValidJSONObject(result),
               let data = try? JSONSerialization.data(withJSONObject: result, options: [.prettyPrinted, .sortedKeys]) {
                try? data.write(to: documents.appendingPathComponent("spike-report.json"), options: .atomic)
                log("report written (\(data.count) bytes)")
            }
        } else {
            let text = body["text"] as? String ?? "\(body)"
            log("\(type): \(text)")
        }
    }

    private func handleNative(_ body: [String: Any]) {
        guard let cmd = body["cmd"] as? String else { return }
        switch cmd {
        case "location.start": location.start()
        case "location.stop": location.stop()
        case "location.background": location.setBackground((body["on"] as? Bool) ?? false)
        default: break
        }
    }

    private func sampleMemory() {
        maxFootprintMB = max(maxFootprintMB, footprintMB())
    }

    private func footprintMB() -> Double {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let result = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count)
            }
        }
        return result == KERN_SUCCESS ? Double(info.phys_footprint) / 1_048_576 : 0
    }

    private func log(_ text: String) {
        let line = String(format: "%.1fs %@\n", Date().timeIntervalSince1970, text)
        let url = documents.appendingPathComponent("spike-log.txt")
        if let handle = try? FileHandle(forWritingTo: url) {
            handle.seekToEndOfFile()
            handle.write(Data(line.utf8))
            try? handle.close()
        } else {
            try? Data(line.utf8).write(to: url)
        }
        NSLog("ChompChamp: %@", text)
    }
}

private enum Scripts {
    /// The bridge the page sees as `window.chompNative`: location comes from CoreLocation instead of navigator.geolocation.
    static let nativeBridge = #"""
    (() => {
      const send = (body) => window.webkit.messageHandlers.native.postMessage(body);
      const location = {
        start: () => send({ cmd: 'location.start' }),
        stop: () => send({ cmd: 'location.stop' }),
        background: (on) => send({ cmd: 'location.background', on: !!on }),
        onFix: null,
        onError: null,
      };
      window.chompNative = {
        platform: 'ios',
        location,
        _fix: (fix) => { try { location.onFix && location.onFix(fix); } catch (e) {} },
        _error: (code) => { try { location.onError && location.onError({ code }); } catch (e) {} },
      };
    })();
    """#

    /// Collect page errors and console errors for the spike report.
    static let errorHook = #"""
    (() => {
      const errors = (window.__spikeErrors = []);
      const add = (s) => { errors.push(String(s)); if (errors.length > 50) errors.shift(); };
      addEventListener('error', (e) => add('error: ' + (e.message || e.error || e)));
      addEventListener('unhandledrejection', (e) => add('rejection: ' + (e.reason && (e.reason.stack || e.reason.message) || e.reason)));
      const ce = console.error.bind(console);
      console.error = (...a) => { add('console.error: ' + a.map((x) => (x && x.stack) || String(x)).join(' ')); ce(...a); };
    })();
    """#

    /// Put charts staged in the app bundle into the planner's IndexedDB, as if picked with the file chooser,
    /// then reload so the planner's normal start-up loads them.
    static func importStagedCharts(_ names: [String]) -> String {
        let json = (try? JSONSerialization.data(withJSONObject: names)) ?? Data("[]".utf8)
        let list = String(data: json, encoding: .utf8) ?? "[]"
        return #"""
        (() => {
          const charts = \#(list);
          if (!charts.length || !window.indexedDB) return;
          const send = (m) => { try { window.webkit.messageHandlers.spike.postMessage(m); } catch (e) {} };
          const open = () => new Promise((ok, no) => {
            const r = indexedDB.open('chompchamp-planner', 1);
            r.onupgradeneeded = () => r.result.createObjectStore('files');
            r.onsuccess = () => ok(r.result);
            r.onerror = () => no(r.error);
          });
          const get = (db, key) => new Promise((ok, no) => {
            const q = db.transaction('files').objectStore('files').get(key);
            q.onsuccess = () => ok(q.result); q.onerror = () => no(q.error);
          });
          const put = (db, key, value) => new Promise((ok, no) => {
            const tx = db.transaction('files', 'readwrite');
            tx.objectStore('files').put(value, key);
            tx.oncomplete = () => ok(); tx.onerror = () => no(tx.error); tx.onabort = () => no(tx.error);
          });
          (async () => {
            try {
              const db = await open();
              const missing = [];
              for (const name of charts) {
                const key = 'chart:' + name.replace(/\.pmtiles$/, '');
                if (!(await get(db, key))) missing.push([key, name]);
              }
              db.close();
              if (!missing.length) return;
              for (const [key, name] of missing) {
                send({ type: 'status', text: 'importing ' + name });
                const res = await fetch('\#(PlannerSchemeHandler.scheme)://\#(PlannerSchemeHandler.host)/' + encodeURIComponent(name));
                if (!res.ok) throw new Error('fetch ' + name + ' failed: ' + res.status);
                const blob = await res.blob();
                const db2 = await open();
                await put(db2, key, { name, blob });
                db2.close();
                send({ type: 'status', text: 'stored ' + name + ' (' + blob.size + ' bytes)' });
              }
              location.reload();
            } catch (e) {
              send({ type: 'log', text: 'staged chart import failed: ' + (e && (e.stack || e.message) || e) });
            }
          })();
        })();
        """#
    }

    /// Wait for the chart, measure frame pacing while the map moves, then post a report.
    static let probe = #"""
    (() => {
      const send = (m) => { try { window.webkit.messageHandlers.spike.postMessage(m); } catch (e) {} };
      const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
      const waitFor = async (fn, timeout) => {
        const t0 = performance.now();
        while (performance.now() - t0 < timeout) {
          let ok = false;
          try { ok = fn(); } catch (e) {}
          if (ok) return true;
          await sleep(200);
        }
        return false;
      };
      (async () => {
        const report = {
          startedAt: new Date().toISOString(),
          ua: navigator.userAgent,
          dpr: devicePixelRatio,
          screen: [screen.width, screen.height],
          inner: [innerWidth, innerHeight],
          legs: [],
        };
        try {
          const ready = await waitFor(() => globalThis.__planner && Object.keys(__planner.files.charts).length > 0 && __planner.map.loaded(), 120000);
          if (!ready) {
            report.error = 'chart or map not loaded within 120s';
            report.errors = window.__spikeErrors || [];
            send({ type: 'done', result: report });
            return;
          }
          const P = globalThis.__planner, map = P.map;
          report.charts = {};
          for (const [id, f] of Object.entries(P.files.charts)) {
            report.charts[id] = {
              name: f.name, size: f.size, minZoom: f.header.minZoom, maxZoom: f.header.maxZoom,
              bounds: [f.header.minLon, f.header.minLat, f.header.maxLon, f.header.maxLat],
            };
          }
          report.readerSize = P.reader ? P.reader.size : null;
          report.styleLayers = map.getStyle().layers.length;
          report.sources = Object.keys(map.getStyle().sources);
          report.glyphs = map.getStyle().glyphs;
          send({ type: 'status', text: 'chart ready: ' + JSON.stringify(report.charts) });

          const idleAfter = (action, timeout = 15000) => new Promise((res) => {
            const t = setTimeout(res, timeout);
            map.once('idle', () => { clearTimeout(t); res(); });
            action();
          });
          const frames = (ms) => new Promise((res) => {
            const a = []; let last = performance.now(); const t0 = last;
            const tick = (now) => { a.push(now - last); last = now; if (now - t0 < ms) requestAnimationFrame(tick); else res(a); };
            requestAnimationFrame(tick);
          });
          const stats = (a) => {
            const s = [...a].sort((x, y) => x - y);
            const n = s.length;
            const sum = a.reduce((x, y) => x + y, 0);
            return {
              frames: n, seconds: +(sum / 1000).toFixed(2), fps: +(n / (sum / 1000)).toFixed(1),
              p50_ms: +s[Math.floor(n * 0.5)].toFixed(1), p95_ms: +s[Math.floor(n * 0.95)].toFixed(1),
              max_ms: +s[n - 1].toFixed(1), over34ms: a.filter((x) => x > 34).length,
            };
          };
          const leg = async (name, setup, move, ms = 4000) => {
            await idleAfter(() => map.jumpTo(setup));
            await sleep(400);
            const measuring = frames(ms + 350);
            map.easeTo({ ...move, duration: ms, easing: (t) => t, essential: true });
            const st = stats(await measuring);
            report.legs.push({ name, ...st });
            send({ type: 'progress', text: name + ': ' + st.fps + ' fps, p95 ' + st.p95_ms + ' ms' });
          };
          await leg('overview_pan', { center: [115.55, -32.0], zoom: 8 }, { center: [115.2, -31.5], zoom: 8.6 });
          await leg('detail_zoom', { center: [115.76, -32.08], zoom: 11 }, { zoom: 13.6 });
          await leg('detail_pan', { center: [115.65, -32.05], zoom: 12.8 }, { center: [115.9, -32.15], zoom: 12.8 });

          await idleAfter(() => map.jumpTo({ center: [115.74, -32.1], zoom: 11.4 }));
          if (window.chompNative && window.chompNative.location) {
            try {
              document.getElementById('btn-locate').click();
              const posField = __planner.fields.cards.get('pos');
              const gotFix = await waitFor(() => __planner.state.gps && posField && posField.value.textContent !== 'No GPS fix', 20000);
              const pos = posField ? posField.value.textContent : null;
              let rec = false;
              if (gotFix) {
                document.getElementById('rec').click();
                await sleep(1500);
                rec = !!__planner.state.recording;
              }
              report.gps = { started: !!__planner.state.gps, fix: gotFix, pos, recording: rec };
              send({ type: 'progress', text: 'gps: ' + JSON.stringify(report.gps) });
            } catch (e) {
              report.gps = { error: String((e && (e.stack || e.message)) || e) };
            }
          }
          report.errors = window.__spikeErrors || [];
          report.finishedAt = new Date().toISOString();
          send({ type: 'done', result: report });
        } catch (e) {
          report.error = String((e && (e.stack || e.message)) || e);
          report.errors = window.__spikeErrors || [];
          send({ type: 'done', result: report });
        }
      })();
    })();
    """#
}
