import Foundation

/// A mark sent to someone else in a message: a link to the planner's website that also opens in this app. The mark is
/// all in the part after "#", which browsers never send to the server. Mirrors SharedMark.kt and sharedMark* in core.js.
struct SharedMark: Equatable {
    let lat: Double
    let lon: Double
    let name: String
    let depth: String?

    static let site = "https://wufle.github.io/chompchamp/"
    static let scheme = "chompchamp"

    init(lat: Double, lon: Double, name: String, depth: String? = nil) {
        self.lat = lat
        self.lon = lon
        self.name = name
        self.depth = depth
    }

    /// The mark first, so a link cut short in a message still has the position.
    func link() -> String {
        var s = "\(Self.site)#mark=" + String(format: "%.6f,%.6f", locale: Self.posix, arguments: [lat, lon])
            + "&name=" + Self.code(Self.cleanName(name))
        if let d = Self.cleanDepth(depth) { s += "&depth=" + Self.code(d) }
        return s
    }

    /// The whole message, readable without the link.
    func message() -> String {
        var lines = [Self.cleanName(name), "\(Self.formatDdm(lat, isLat: true)) \(Self.formatDdm(lon, isLat: false))"]
        if let d = Self.cleanDepth(depth) { lines.append("Depth (est.): \(d) m") }
        lines.append(link())
        return lines.joined(separator: "\n")
    }

    /// A URL from the system: the app's own scheme, or a link to the planner site (a universal link).
    static func isLink(_ url: URL) -> Bool {
        let scheme = url.scheme?.lowercased()
        if scheme == Self.scheme { return true }
        let path = url.path
        return scheme == "https" && url.host?.lowercased() == "wufle.github.io"
            && (path == "/chompchamp" || path.hasPrefix("/chompchamp/"))
    }

    private static let posix = Locale(identifier: "en_US_POSIX")
    private static let linkPattern = try! NSRegularExpression(
        pattern: "[#?]mark=(-?\\d{1,2}(?:\\.\\d{1,12})?)(?:,|%2C)(-?\\d{1,3}(?:\\.\\d{1,12})?)((?:&[a-z]+=[^&\\s#]*)*)",
        options: [.caseInsensitive])
    private static let depthPattern = try! NSRegularExpression(
        pattern: "^>?\\d{1,5}(?:\\.\\d{1,3})?(?:–\\d{1,5}(?:\\.\\d{1,3})?)?$")

    /// From a link, or a message with one in it. Nil if there's none. Anyone can write one, so everything is checked.
    static func parse(_ text: String) -> SharedMark? {
        let ns = text as NSString
        let full = NSRange(location: 0, length: ns.length)
        guard let m = linkPattern.firstMatch(in: text, options: [], range: full),
              let lat = Double(ns.substring(with: m.range(at: 1))),
              let lon = Double(ns.substring(with: m.range(at: 2))),
              abs(lat) <= 90, abs(lon) <= 180 else { return nil }
        let rest = ns.substring(with: m.range(at: 3))
        var parts: [String: String] = [:]
        for piece in rest.split(separator: "&") {
            guard let eq = piece.firstIndex(of: "=") else { continue }
            let key = String(piece[..<eq])
            if parts[key] == nil { parts[key] = String(piece[piece.index(after: eq)...]) }
        }
        func part(_ key: String) -> String? { parts[key]?.removingPercentEncoding }
        return SharedMark(lat: lat, lon: lon, name: cleanName(part("name") ?? ""), depth: cleanDepth(part("depth")))
    }

    private static func cleanName(_ s: String) -> String {
        let spaced = s.replacingOccurrences(of: "[\\u0000-\\u001F\\u007F\\s]+", with: " ", options: .regularExpression)
        let cut = String(spaced.trimmingCharacters(in: .whitespacesAndNewlines).prefix(60))
        let name = cut.trimmingCharacters(in: .whitespacesAndNewlines)
        return name.isEmpty ? "Shared mark" : name
    }

    private static func cleanDepth(_ s: String?) -> String? {
        guard let d = s?.trimmingCharacters(in: .whitespacesAndNewlines), !d.isEmpty else { return nil }
        let ns = d as NSString
        let full = NSRange(location: 0, length: ns.length)
        guard let m = depthPattern.firstMatch(in: d, options: [], range: full), m.range == full else { return nil }
        return d
    }

    /// Percent-encodes all but letters, digits, "-" and "_": message apps end a link at things like ")" or a last ".".
    private static func code(_ s: String) -> String {
        var out = ""
        for byte in s.utf8 {
            let keep = (0x30...0x39).contains(byte) || (0x41...0x5A).contains(byte) || (0x61...0x7A).contains(byte)
                || byte == 0x2D || byte == 0x5F
            if keep { out.append(Character(UnicodeScalar(byte))) }
            else { out += String(format: "%%%02X", Int(byte)) }
        }
        return out
    }

    /// Degrees and decimal minutes, like Geo.formatDdm and fmtDdm in the planner.
    private static func formatDdm(_ value: Double, isLat: Bool) -> String {
        let hemi = isLat ? (value < 0 ? "S" : "N") : (value < 0 ? "W" : "E")
        let total = Int64((abs(value) * 60000).rounded())
        let d = String(total / 60000)
        let mm = Int(total % 60000)
        let frac = String(mm % 1000)
        let mins = String(mm / 1000) + "." + String(repeating: "0", count: 3 - frac.count) + frac
        let pad = max(0, 6 - mins.count)
        let deg = String(repeating: "0", count: max(0, (isLat ? 2 : 3) - d.count)) + d
        return "\(deg)°\(String(repeating: "0", count: pad) + mins)'\(hemi)"
    }
}
