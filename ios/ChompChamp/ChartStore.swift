import Foundation
import zlib

/// The chart sections and reef relief pack kept as `.pmtiles` files in the app's Application Support folder:
/// `<section>.pmtiles` (wa, wa-south, wa-north) and `relief.pmtiles`. Mirrors ChartSet.kt.
final class ChartStore {
    struct Entry {
        let id: String
        let url: URL
        let relief: Bool

        var name: String { url.lastPathComponent }
        var size: Int64 {
            Int64((try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
        }
        var dictionary: [String: Any] {
            ["id": id, "name": name, "size": size, "relief": relief]
        }
    }

    enum ChartError: LocalizedError, Equatable {
        case notPMTiles
        case saveFailed

        var errorDescription: String? {
            switch self {
            case .notPMTiles: return "That isn't a .pmtiles chart file (if it's a zip, unzip it first)."
            case .saveFailed: return "Could not save the chart file."
            }
        }
    }

    let directory: URL

    /// [directory] is for tests; the app keeps charts in Application Support/Charts, left out of iCloud backups.
    init(directory: URL? = nil) {
        if let directory {
            self.directory = directory
        } else {
            let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            self.directory = base.appendingPathComponent("Charts", isDirectory: true)
        }
        try? FileManager.default.createDirectory(at: self.directory, withIntermediateDirectories: true)
        var url = self.directory
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? url.setResourceValues(values)
    }

    /// Installed charts and relief pack, sorted by id.
    func entries() -> [Entry] {
        let urls = (try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: [.fileSizeKey], options: [.skipsHiddenFiles])) ?? []
        return urls.compactMap { url in
            guard url.pathExtension.lowercased() == "pmtiles" else { return nil }
            let id = url.deletingPathExtension().lastPathComponent
            return Entry(id: id, url: url, relief: id == "relief")
        }.sorted { $0.id < $1.id }
    }

    /// A byte range of an installed file, for the planner's PMTiles reader.
    func read(id: String, offset: Int64, length: Int) -> Data? {
        guard offset >= 0, length >= 0, length <= 16 << 20, let url = fileURL(id) else { return nil }
        guard let handle = try? FileHandle(forReadingFrom: url) else { return nil }
        defer { try? handle.close() }
        do {
            try handle.seek(toOffset: UInt64(offset))
            return try handle.read(upToCount: length) ?? Data()
        } catch {
            return nil
        }
    }

    /// Import a downloaded, picked or opened file: vector tiles become a chart section named by their metadata
    /// ("ChompChamp chart wa-south"; the old single chart is "wa"), raster tiles become the reef relief pack.
    /// Replaces the same section and any section it overlaps.
    @discardableResult
    func importFile(from source: URL) throws -> Entry {
        let info = try Self.inspect(source)
        let id = info.relief ? "relief" : info.section
        guard let target = fileURL(id) else { throw ChartError.saveFailed }
        let fm = FileManager.default
        try? fm.createDirectory(at: directory, withIntermediateDirectories: true)
        let tmp = directory.appendingPathComponent("import-\(UUID().uuidString).tmp")
        do {
            if (try? fm.moveItem(at: source, to: tmp)) == nil {
                try fm.copyItem(at: source, to: tmp)
            }
        } catch {
            throw ChartError.saveFailed
        }
        do {
            if fm.fileExists(atPath: target.path) { try fm.removeItem(at: target) }
            try fm.moveItem(at: tmp, to: target)
        } catch {
            try? fm.removeItem(at: tmp)
            throw ChartError.saveFailed
        }
        if !info.relief {
            for other in entries() where !other.relief && other.id != id && Self.clash(other.id, id) {
                try? fm.removeItem(at: other.url)
            }
        }
        return Entry(id: id, url: target, relief: info.relief)
    }

    func delete(id: String) {
        guard let url = fileURL(id) else { return }
        try? FileManager.default.removeItem(at: url)
    }

    private func fileURL(_ id: String) -> URL? {
        guard !id.isEmpty, id != ".", id != "..",
              id.utf8.allSatisfy({ (48...57).contains($0) || (97...122).contains($0) || $0 == 45 }) else { return nil }
        return directory.appendingPathComponent("\(id).pmtiles")
    }

    /// Reads the PMTiles v3 header (and the JSON metadata for vector files) to tell chart, section and relief apart.
    static func inspect(_ url: URL) throws -> (relief: Bool, section: String) {
        guard let handle = try? FileHandle(forReadingFrom: url) else { throw ChartError.notPMTiles }
        defer { try? handle.close() }
        guard let header = try? handle.read(upToCount: 127), header.count == 127,
              String(data: header.subdata(in: 0..<7), encoding: .ascii) == "PMTiles", header[7] == 3 else {
            throw ChartError.notPMTiles
        }
        // Header byte 99 = tile type: 1 MVT (vector chart), 2 PNG, 3 JPEG, 4 WebP (reef relief).
        if header[99] != 1 { return (true, "relief") }
        var name = ""
        let offset = u64(header, 24), length = u64(header, 32)
        if offset > 0, length > 0, length < 16_000_000 {
            try? handle.seek(toOffset: offset)
            if let raw = try? handle.read(upToCount: Int(length)) {
                // Header byte 97 = internal compression: 1 none, 2 gzip.
                let json = header[97] == 2 ? gunzip(raw) : raw
                if let json, let meta = try? JSONSerialization.jsonObject(with: json) as? [String: Any] {
                    name = meta["name"] as? String ?? ""
                }
            }
        }
        return (false, sectionOf(name))
    }

    /// The section a chart covers, from its metadata name "ChompChamp chart <id>"; the old single chart is "wa".
    /// Same as chartSection in the planner.
    static func sectionOf(_ name: String) -> String {
        let prefix = "ChompChamp chart "
        guard name.hasPrefix(prefix) else { return "wa" }
        let id = String(name.dropFirst(prefix.count))
        guard !id.isEmpty, id.utf8.allSatisfy({ (48...57).contains($0) || (97...122).contains($0) || $0 == 45 }) else { return "wa" }
        return id
    }

    /// Two sections that can't be shown together: one is part of the other ("wa" and "wa-south").
    static func clash(_ a: String, _ b: String) -> Bool {
        a == b || a.hasPrefix("\(b)-") || b.hasPrefix("\(a)-")
    }

    private static func u64(_ data: Data, _ at: Int) -> UInt64 {
        var value: UInt64 = 0
        for i in (0..<8).reversed() { value = (value << 8) | UInt64(data[at + i]) }
        return value
    }

    /// Gzip decompression for the PMTiles metadata block.
    static func gunzip(_ data: Data) -> Data? {
        guard !data.isEmpty else { return nil }
        var stream = z_stream()
        guard inflateInit2_(&stream, 15 + 32, ZLIB_VERSION, Int32(MemoryLayout<z_stream>.size)) == Z_OK else { return nil }
        defer { inflateEnd(&stream) }
        var out = Data()
        let chunk = 64 * 1024
        var buffer = [UInt8](repeating: 0, count: chunk)
        let status: Int32 = data.withUnsafeBytes { input in
            guard let base = input.bindMemory(to: Bytef.self).baseAddress else { return Z_DATA_ERROR }
            stream.next_in = UnsafeMutablePointer(mutating: base)
            stream.avail_in = uInt(data.count)
            var result: Int32 = Z_OK
            while result == Z_OK {
                let produced: Int = buffer.withUnsafeMutableBytes { outPtr in
                    stream.next_out = outPtr.bindMemory(to: Bytef.self).baseAddress
                    stream.avail_out = uInt(chunk)
                    result = inflate(&stream, Z_NO_FLUSH)
                    return chunk - Int(stream.avail_out)
                }
                if produced > 0 { out.append(contentsOf: buffer[0..<produced]) }
                if result == Z_BUF_ERROR && produced == 0 { break }
            }
            return result
        }
        return status == Z_STREAM_END ? out : nil
    }
}
