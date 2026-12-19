import Foundation
import WebKit
import UniformTypeIdentifiers

/// Serves the planner page and the staged chart files to the WebView from the app bundle.
/// Requests look like `chompchamp://app/index.html` or `chompchamp://app/wa-south.pmtiles`.
final class PlannerSchemeHandler: NSObject, WKURLSchemeHandler {
    static let scheme = "chompchamp"
    static let host = "app"

    private let root = Bundle.main.resourceURL!
    private var stopped = Set<ObjectIdentifier>()

    /// `.pmtiles` files copied into the app bundle, e.g. for the simulator spike.
    var stagedCharts: [String] {
        (Bundle.main.urls(forResourcesWithExtension: "pmtiles", subdirectory: nil) ?? [])
            .map { $0.lastPathComponent }
            .sorted()
    }

    func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
        guard let url = task.request.url, url.host == Self.host else {
            task.didFailWithError(URLError(.badURL))
            return
        }
        var name = url.path
        if name.isEmpty || name == "/" { name = "/index.html" }
        name.removeAll(where: { $0 == "/" })
        let file = root.appendingPathComponent(name).standardizedFileURL
        let rootPath = root.standardizedFileURL.path
        guard file.path.hasPrefix(rootPath + "/"), FileManager.default.fileExists(atPath: file.path),
              let size = try? file.resourceValues(forKeys: [.fileSizeKey]).fileSize, size > 0 else {
            task.didFailWithError(URLError(.fileDoesNotExist))
            return
        }

        var status = 200
        var start = 0
        var end = size - 1
        var headers = [
            "Content-Type": Self.mimeType(file.pathExtension),
            "Accept-Ranges": "bytes",
            "Cache-Control": "no-store",
        ]
        if let range = task.request.value(forHTTPHeaderField: "Range"), range.hasPrefix("bytes=") {
            let parts = range.dropFirst(6).split(separator: "-", omittingEmptySubsequences: false)
            if let first = parts.first, let a = Int(first), a >= 0, a < size {
                start = a
                if parts.count > 1, let b = Int(parts[1]), b >= a, b < size { end = b }
                status = 206
                headers["Content-Range"] = "bytes \(start)-\(end)/\(size)"
            }
        }
        let length = end - start + 1
        headers["Content-Length"] = String(length)
        guard let response = HTTPURLResponse(url: url, statusCode: status, httpVersion: "HTTP/1.1", headerFields: headers) else {
            task.didFailWithError(URLError(.badServerResponse))
            return
        }
        task.didReceive(response)

        let taskID = ObjectIdentifier(task)
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            guard let handle = try? FileHandle(forReadingFrom: file), let self else {
                DispatchQueue.main.async { task.didFailWithError(URLError(.cannotOpenFile)) }
                return
            }
            defer { try? handle.close() }
            try? handle.seek(toOffset: UInt64(start))
            var remaining = length
            while remaining > 0 {
                let want = min(1 << 20, remaining)
                var chunk: Data?
                do { chunk = try handle.read(upToCount: want) } catch { chunk = nil }
                guard let chunk, !chunk.isEmpty else { break }
                var isStopped = false
                DispatchQueue.main.sync {
                    isStopped = self.stopped.contains(taskID)
                    if !isStopped { task.didReceive(chunk) }
                }
                if isStopped { return }
                remaining -= chunk.count
            }
            DispatchQueue.main.async {
                guard !self.stopped.contains(taskID) else { return }
                self.stopped.remove(taskID)
                task.didFinish()
            }
        }
    }

    func webView(_ webView: WKWebView, stop urlSchemeTask: WKURLSchemeTask) {
        stopped.insert(ObjectIdentifier(urlSchemeTask))
    }

    private static func mimeType(_ ext: String) -> String {
        switch ext.lowercased() {
        case "html": return "text/html; charset=utf-8"
        case "js": return "text/javascript; charset=utf-8"
        case "css": return "text/css; charset=utf-8"
        case "png": return "image/png"
        case "json", "webmanifest": return "application/json"
        case "pmtiles": return "application/vnd.pmtiles"
        default: return UTType(filenameExtension: ext)?.preferredMIMEType ?? "application/octet-stream"
        }
    }
}
