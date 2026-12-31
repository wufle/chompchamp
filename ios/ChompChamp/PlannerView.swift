import SwiftUI
import UIKit
import UniformTypeIdentifiers
import WebKit

private let plannerBackground = UIColor(red: 0x10 / 255, green: 0x1C / 255, blue: 0x2B / 255, alpha: 1)

/// The planner page in a full-screen WebView. The Swift shell adds what a browser can't do.
struct PlannerView: UIViewRepresentable {
    func makeCoordinator() -> PlannerController { PlannerController() }
    func makeUIView(context: Context) -> WKWebView { context.coordinator.webView }
    func updateUIView(_ webView: WKWebView, context: Context) {}
}

extension Notification.Name {
    static let chompOpenFile = Notification.Name("au.chompchamp.openFile")
    static let chompOpenSharedMark = Notification.Name("au.chompchamp.openSharedMark")
}

/// A shared mark link that arrived during launch, before the planner controller existed to hear the notification.
@MainActor
enum PendingLink {
    static var shared: URL?
}

@MainActor
final class PlannerController: NSObject, WKScriptMessageHandlerWithReply, WKNavigationDelegate, UIDocumentPickerDelegate {
    let webView: WKWebView
    private let scheme = PlannerSchemeHandler()
    private let location = LocationService()
    private let charts = ChartStore()
    private let alarm = AnchorAlarm()
    private lazy var downloads = ChartDownloader(store: charts) { [weak self] asset, received, total in
        DispatchQueue.main.async {
            self?.webView.evaluateJavaScript("window.chompNative && window.chompNative._chartProgress && window.chompNative._chartProgress(\"\(asset)\", \(received), \(total));")
        }
    }
    private var importReply: ((Any?, String?) -> Void)?
    private var pageLoaded = false
    private var notifyChartsWhenReady = false
    private var pendingShared: String?
    private var lastShared: (hash: String, at: Date)?
    private var heartbeat: Timer?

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
        webView.navigationDelegate = self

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
        content.addScriptMessageHandler(self, contentWorld: .page, name: "native")
        content.addUserScript(WKUserScript(source: Scripts.nativeBridge, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        NotificationCenter.default.addObserver(self, selector: #selector(openIncomingFile(_:)), name: .chompOpenFile, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(incomingSharedMark(_:)), name: .chompOpenSharedMark, object: nil)

        webView.load(URLRequest(url: URL(string: "\(PlannerSchemeHandler.scheme)://\(PlannerSchemeHandler.host)/index.html")!))
        log("launched; charts: \(charts.entries().map { $0.id })")
        if let url = PendingLink.shared {
            PendingLink.shared = nil
            openSharedMark(url)
        }
    }

    // MARK: - Planner bridge

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage,
                               replyHandler: @escaping (Any?, String?) -> Void) {
        guard message.name == "native", let body = message.body as? [String: Any] else {
            replyHandler(nil, "bad message")
            return
        }
        handleNative(body, reply: replyHandler)
    }

    private func handleNative(_ body: [String: Any], reply: @escaping (Any?, String?) -> Void) {
        guard let cmd = body["cmd"] as? String else {
            reply(nil, "bad command")
            return
        }
        switch cmd {
        case "location.start":
            location.start()
            reply(nil, nil)
        case "location.stop":
            location.stop()
            reply(nil, nil)
        case "location.background":
            let on = (body["on"] as? Bool) ?? false
            location.setBackground(on)
            setHeartbeat(on)
            reply(nil, nil)
        case "alarm.prepare":
            alarm.prepare()
            reply(nil, nil)
        case "alarm.sound":
            alarm.sound(title: body["title"] as? String ?? "Anchor alarm", text: body["text"] as? String ?? "")
            reply(nil, nil)
        case "alarm.stop":
            alarm.stop()
            reply(nil, nil)
        case "charts.list":
            reply(charts.entries().map { $0.dictionary }, nil)
        case "charts.read":
            guard let id = body["id"] as? String,
                  let offset = (body["offset"] as? NSNumber)?.int64Value,
                  let length = (body["length"] as? NSNumber)?.intValue else {
                reply(nil, nil)
                return
            }
            reply(charts.read(id: id, offset: offset, length: length)?.base64EncodedString(), nil)
        case "charts.remove":
            guard let id = body["id"] as? String else {
                reply(["ok": false, "error": "Unknown chart"], nil)
                return
            }
            charts.delete(id: id)
            reply(["ok": true], nil)
        case "charts.import":
            presentImportPicker(reply: reply)
        case "charts.download":
            guard let asset = body["asset"] as? String else {
                reply(["ok": false, "error": "Unknown chart"], nil)
                return
            }
            downloads.start(asset: asset, reply: reply)
        default:
            reply(nil, "unknown command")
        }
    }

    // MARK: - Importing from Files

    private var presenter: UIViewController? {
        let window = webView.window ?? UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first
        var top = window?.rootViewController
        while let presented = top?.presentedViewController { top = presented }
        return top
    }

    private func presentImportPicker(reply: @escaping (Any?, String?) -> Void) {
        guard importReply == nil else {
            reply(["ok": false, "error": "An import is already open"], nil)
            return
        }
        guard let presenter else {
            reply(["ok": false, "error": "No window to show the picker"], nil)
            return
        }
        importReply = reply
        let picker = UIDocumentPickerViewController(forOpeningContentTypes: [.data], asCopy: true)
        picker.delegate = self
        picker.allowsMultipleSelection = false
        presenter.present(picker, animated: true)
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        guard let reply = importReply, let url = urls.first else { return }
        importReply = nil
        let charts = self.charts
        DispatchQueue.global(qos: .userInitiated).async {
            let result: [String: Any]
            do {
                let entry = try charts.importFile(from: url)
                result = ["ok": true, "entry": entry.dictionary]
            } catch {
                result = ["ok": false, "error": error.localizedDescription]
            }
            DispatchQueue.main.async { reply(result, nil) }
        }
    }

    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        guard let reply = importReply else { return }
        importReply = nil
        reply(["cancelled": true], nil)
    }

    // MARK: - Shared marks opened from a link

    @objc private func incomingSharedMark(_ note: Notification) {
        guard let url = note.object as? URL else { return }
        PendingLink.shared = nil
        openSharedMark(url)
    }

    /// A mark someone sent, from the app's chompchamp:// scheme or a universal link to the planner site.
    private func openSharedMark(_ url: URL) {
        guard let shared = SharedMark.parse(url.absoluteString), let fragment = shared.link().split(separator: "#").last else {
            if url.scheme?.lowercased() == SharedMark.scheme { showAlert("Shared mark", "That link has no mark in it.") }
            return
        }
        let hash = "#" + fragment
        let now = Date()
        // A universal link can arrive as both a user activity and an open URL; show it once.
        if let last = lastShared, last.hash == hash, now.timeIntervalSince(last.at) < 1 { return }
        lastShared = (hash, now)
        if pageLoaded { showSharedMark(hash) } else { pendingShared = hash }
    }

    /// Sets the page's hash to the mark: the planner's hashchange handler shows it, as the website does.
    private func showSharedMark(_ hash: String) {
        guard let data = try? JSONSerialization.data(withJSONObject: hash, options: [.fragmentsAllowed]),
              let js = String(data: data, encoding: .utf8) else { return }
        webView.evaluateJavaScript("location.hash = \(js);")
    }

    // MARK: - Files opened from Files or the share sheet

    @objc private func openIncomingFile(_ note: Notification) {
        guard let url = note.object as? URL, let presenter else { return }
        let alert = UIAlertController(title: "Import this file into ChompChamp?",
            message: "It replaces the same chart section or relief pack if you have it. Only continue if you trust where it came from.",
            preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "Cancel", style: .cancel))
        alert.addAction(UIAlertAction(title: "Import", style: .default) { [weak self] _ in self?.importIncoming(url) })
        presenter.present(alert, animated: true)
    }

    private func importIncoming(_ url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        let charts = self.charts
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            do {
                try charts.importFile(from: url)
                DispatchQueue.main.async { self?.chartFilesChanged() }
            } catch {
                let message = error.localizedDescription
                DispatchQueue.main.async { self?.showAlert("Import failed", message) }
            }
        }
    }

    private func showAlert(_ title: String, _ message: String) {
        guard let presenter else { return }
        let alert = UIAlertController(title: title, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "OK", style: .default))
        presenter.present(alert, animated: true)
    }

    /// Tell the planner the chart files changed outside its own import or download calls.
    private func chartFilesChanged() {
        guard pageLoaded else {
            notifyChartsWhenReady = true
            return
        }
        webView.evaluateJavaScript("window.chompNative && window.chompNative._chartsChanged && window.chompNative._chartsChanged();")
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        pageLoaded = true
        if let hash = pendingShared {
            pendingShared = nil
            showSharedMark(hash)
        }
        if notifyChartsWhenReady {
            notifyChartsWhenReady = false
            chartFilesChanged()
        }
    }

    private func log(_ text: String) {
        NSLog("ChompChamp: %@", text)
    }

    /// While the app has background location updates on, nudge the page once a second: its own timers may pause with the
    /// screen locked, and the anchor alarm has to notice when no fixes come.
    private func setHeartbeat(_ on: Bool) {
        heartbeat?.invalidate()
        heartbeat = nil
        guard on else { return }
        let t = Timer(timeInterval: 1, target: self, selector: #selector(heartbeatTick), userInfo: nil, repeats: true)
        RunLoop.main.add(t, forMode: .common)
        heartbeat = t
    }

    @objc private func heartbeatTick() {
        webView.evaluateJavaScript("window.chompNative && window.chompNative._tick && window.chompNative._tick();")
    }
}

private enum Scripts {
    /// The bridge the page sees as `window.chompNative`: location from CoreLocation, charts from the app's files, the
    /// anchor alarm's sound and notification.
    static let nativeBridge = #"""
    (() => {
      const send = (body) => window.webkit.messageHandlers.native.postMessage(body);
      const fire = (body) => { try { const p = send(body); if (p && p.catch) p.catch(() => {}); } catch (e) {} };
      const location = {
        start: () => fire({ cmd: 'location.start' }),
        stop: () => fire({ cmd: 'location.stop' }),
        background: (on) => fire({ cmd: 'location.background', on: !!on }),
        onFix: null,
        onError: null,
        onTick: null,
      };
      const charts = {
        list: () => send({ cmd: 'charts.list' }),
        read: (id, offset, length) => send({ cmd: 'charts.read', id, offset, length }),
        remove: (id) => send({ cmd: 'charts.remove', id }),
        importFile: () => send({ cmd: 'charts.import' }),
        download: (asset) => send({ cmd: 'charts.download', asset }),
        onProgress: null,
        onChange: null,
      };
      const alarm = {
        prepare: () => fire({ cmd: 'alarm.prepare' }),
        sound: (title, text) => fire({ cmd: 'alarm.sound', title, text }),
        stop: () => fire({ cmd: 'alarm.stop' }),
      };
      window.chompNative = {
        platform: 'ios',
        location,
        charts,
        alarm,
        _fix: (fix) => { try { location.onFix && location.onFix(fix); } catch (e) {} },
        _error: (code) => { try { location.onError && location.onError({ code }); } catch (e) {} },
        _tick: () => { try { location.onTick && location.onTick(); } catch (e) {} },
        _chartProgress: (asset, received, total) => { try { charts.onProgress && charts.onProgress(asset, received, total); } catch (e) {} },
        _chartsChanged: () => { try { charts.onChange && charts.onChange(); } catch (e) {} },
      };
    })();
    """#
}
