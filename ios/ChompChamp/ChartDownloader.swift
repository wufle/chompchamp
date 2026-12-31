import Foundation

/// Downloads chart sections and the reef relief pack from the latest GitHub release into `ChartStore`.
/// Only the three release asset names are allowed; each download becomes a chart file via `ChartStore.importFile`.
final class ChartDownloader: NSObject, URLSessionDownloadDelegate {
    private static let assets: [String: String] = [
        "wa-south": "wa-south.pmtiles",
        "wa-north": "wa-north.pmtiles",
        "wa-relief": "wa-relief.pmtiles",
    ]

    private struct Pending {
        let asset: String
        let reply: (Any?, String?) -> Void
        var lastReported = Date.distantPast
    }

    private let store: ChartStore
    private let onProgress: (String, Int64, Int64) -> Void
    private let lock = NSLock()
    private var pending: [Int: Pending] = [:]
    private lazy var session: URLSession = {
        let queue = OperationQueue()
        queue.maxConcurrentOperationCount = 1
        return URLSession(configuration: .default, delegate: self, delegateQueue: queue)
    }()

    init(store: ChartStore, onProgress: @escaping (String, Int64, Int64) -> Void) {
        self.store = store
        self.onProgress = onProgress
    }

    /// Start downloading "wa-south", "wa-north" or "wa-relief"; [reply] is called once on the main thread.
    func start(asset: String, reply: @escaping (Any?, String?) -> Void) {
        guard let file = Self.assets[asset],
              let url = URL(string: "https://github.com/wufle/chompchamp/releases/latest/download/\(file)") else {
            reply(["ok": false, "error": "Unknown chart"], nil)
            return
        }
        let task = session.downloadTask(with: url)
        lock.lock()
        pending[task.taskIdentifier] = Pending(asset: asset, reply: reply)
        lock.unlock()
        task.resume()
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                    totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        let id = downloadTask.taskIdentifier
        lock.lock()
        guard let pending = pending[id], Date().timeIntervalSince(pending.lastReported) > 0.25 else {
            lock.unlock()
            return
        }
        self.pending[id]?.lastReported = Date()
        lock.unlock()
        onProgress(pending.asset, totalBytesWritten, totalBytesExpectedToWrite)
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let pending = takePending(downloadTask.taskIdentifier) else { return }
        if let http = downloadTask.response as? HTTPURLResponse, http.statusCode != 200 {
            finish(pending, ["ok": false, "error": "Download failed (HTTP \(http.statusCode))"])
            return
        }
        do {
            let staging = store.directory.appendingPathComponent("download-\(UUID().uuidString).tmp")
            try FileManager.default.moveItem(at: location, to: staging)
            let entry = try store.importFile(from: staging)
            finish(pending, ["ok": true, "entry": entry.dictionary])
        } catch {
            finish(pending, ["ok": false, "error": error.localizedDescription])
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error, let pending = takePending(task.taskIdentifier) else { return }
        finish(pending, ["ok": false, "error": error.localizedDescription])
    }

    private func finish(_ pending: Pending, _ result: [String: Any]) {
        DispatchQueue.main.async { pending.reply(result, nil) }
    }

    private func takePending(_ id: Int) -> Pending? {
        lock.lock()
        defer { lock.unlock() }
        return pending.removeValue(forKey: id)
    }
}
