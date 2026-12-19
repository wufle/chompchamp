import Foundation
import WebKit
import UniformTypeIdentifiers

/// Maps a `chompchamp://app/...` request path to a file at the app bundle root: "/" is index.html.
/// Only flat names are served, so ".." and subdirectories can't reach anything else.
enum BundlePath {
    static func resolve(_ path: String, in root: URL) -> URL? {
        let trimmed = path.hasPrefix("/") ? String(path.dropFirst()) : path
        let name = trimmed.isEmpty ? "index.html" : trimmed
        guard !name.isEmpty, !name.contains("/"), name != ".", name != ".." else { return nil }
        return root.appendingPathComponent(name)
    }
}

/// One `Range: bytes=...` request against a file; `end` is inclusive.
struct ByteRange: Equatable {
    let start: Int
    let end: Int
    var length: Int { end - start + 1 }

    /// Parses a Range header for a file of `size` bytes. Nil means serve the whole file (200).
    static func parse(_ header: String?, size: Int) -> ByteRange? {
        guard let header, header.hasPrefix("bytes="), size > 0 else { return nil }
        let spec = header.dropFirst(6)
        guard !spec.contains(",") else { return nil }
        let parts = spec.split(separator: "-", omittingEmptySubsequences: false)
        guard parts.count == 2 else { return nil }
        if parts[0].isEmpty {
            guard let n = Int(parts[1]), n > 0 else { return nil }
            return ByteRange(start: max(0, size - n), end: size - 1)
        }
        guard let first = Int(parts[0]), first >= 0, first < size else { return nil }
        if parts[1].isEmpty { return ByteRange(start: first, end: size - 1) }
        guard let last = Int(parts[1]), last >= first else { return nil }
        return ByteRange(start: first, end: min(last, size - 1))
    }
}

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
        guard let url = task.request.url, url.host == Self.host, let file = BundlePath.resolve(url.path, in: root) else {
            task.didFailWithError(URLError(.badURL))
            return
        }
        let rootPath = root.standardizedFileURL.path
        let path = file.standardizedFileURL
        guard path.path.hasPrefix(rootPath + "/"), FileManager.default.fileExists(atPath: path.path),
              let size = try? path.resourceValues(forKeys: [.fileSizeKey]).fileSize, size > 0 else {
            task.didFailWithError(URLError(.fileDoesNotExist))
            return
        }

        var status = 200
        var start = 0
        var end = size - 1
        var headers = [
            "Content-Type": Self.mimeType(path.pathExtension),
            "Accept-Ranges": "bytes",
            "Cache-Control": "no-store",
        ]
        if let range = ByteRange.parse(task.request.value(forHTTPHeaderField: "Range"), size: size) {
            start = range.start
            end = range.end
            status = 206
            headers["Content-Range"] = "bytes \(start)-\(end)/\(size)"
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
            guard let handle = try? FileHandle(forReadingFrom: path), let self else {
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
