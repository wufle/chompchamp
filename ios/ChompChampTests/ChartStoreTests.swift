import XCTest
@testable import ChompChamp

final class ChartStoreTests: XCTestCase {
    private var parent: URL!
    private var directory: URL!
    private var sources: URL!
    private var store: ChartStore!

    // gzip of {"name":"ChompChamp chart wa-north","description":"Test north"}
    private let northGzipB64 = "H4sIAAAAAAAA/6tWykvMTVWyUnLOyM8tcM5IzC1QSM5ILCpRKE/UzcsvKslQ0lFKSS1OLsosKMnMzwOqDEktLlGASNUCAAhmSSM/AAAA"

    override func setUpWithError() throws {
        parent = FileManager.default.temporaryDirectory.appendingPathComponent("ChartStoreTests-\(UUID().uuidString)", isDirectory: true)
        directory = parent.appendingPathComponent("Charts", isDirectory: true)
        sources = parent.appendingPathComponent("sources", isDirectory: true)
        try FileManager.default.createDirectory(at: sources, withIntermediateDirectories: true)
        store = ChartStore(directory: directory)
    }

    override func tearDownWithError() throws {
        try? FileManager.default.removeItem(at: parent)
    }

    func testImportsChartSectionReadsBytesAndListsIt() throws {
        let meta = Data(#"{"name":"ChompChamp chart wa-south"}"#.utf8)
        let source = try writePMTiles(metadata: meta, tileType: 1, compression: 1)
        let entry = try store.importFile(from: source)
        XCTAssertEqual(entry.id, "wa-south")
        XCTAssertFalse(entry.relief)
        XCTAssertEqual(entry.name, "wa-south.pmtiles")
        XCTAssertEqual(store.entries().map(\.id), ["wa-south"])

        let payloadStart = Int64(127 + meta.count)
        XCTAssertEqual(store.read(id: "wa-south", offset: payloadStart, length: 4), Data([9, 8, 7, 6]))
        XCTAssertEqual(store.read(id: "wa-south", offset: payloadStart, length: 100), Data([9, 8, 7, 6, 5, 4, 3, 2]))
        XCTAssertNil(store.read(id: "wa-north", offset: 0, length: 4))
        XCTAssertNil(store.read(id: "../wa-south", offset: 0, length: 4))
        XCTAssertNil(store.read(id: "wa-south", offset: -1, length: 4))
    }

    func testReadsGzippedMetadata() throws {
        let meta = Data(base64Encoded: northGzipB64)!
        let source = try writePMTiles(metadata: meta, tileType: 1, compression: 2)
        XCTAssertEqual(try store.importFile(from: source).id, "wa-north")
    }

    func testOldSingleChartAndRasterRelief() throws {
        let old = try writePMTiles(metadata: Data(#"{"name":"ChompChamp WA chart"}"#.utf8), tileType: 1, compression: 1)
        XCTAssertEqual(try store.importFile(from: old).id, "wa")

        let raster = try writePMTiles(metadata: Data(#"{"name":"reef relief"}"#.utf8), tileType: 2, compression: 1)
        let relief = try store.importFile(from: raster)
        XCTAssertTrue(relief.relief)
        XCTAssertEqual(relief.id, "relief")
        XCTAssertEqual(relief.name, "relief.pmtiles")
        XCTAssertEqual(Set(store.entries().map(\.id)), ["wa", "relief"])
    }

    func testRejectsNonPMTiles() throws {
        let junk = sources.appendingPathComponent("junk.pmtiles")
        try Data("not a chart".utf8).write(to: junk)
        XCTAssertThrowsError(try store.importFile(from: junk)) { error in
            XCTAssertEqual(error as? ChartStore.ChartError, .notPMTiles)
        }
        XCTAssertTrue(store.entries().isEmpty)
    }

    func testImportReplacesOverlappingSection() throws {
        let south = try writePMTiles(metadata: Data(#"{"name":"ChompChamp chart wa-south"}"#.utf8), tileType: 1, compression: 1)
        let north = try writePMTiles(metadata: Data(#"{"name":"ChompChamp chart wa-north"}"#.utf8), tileType: 1, compression: 1)
        let old = try writePMTiles(metadata: Data(#"{"name":"ChompChamp WA chart"}"#.utf8), tileType: 1, compression: 1)
        try store.importFile(from: south)
        try store.importFile(from: north)
        XCTAssertEqual(store.entries().map(\.id), ["wa-north", "wa-south"])

        try store.importFile(from: old)
        XCTAssertEqual(store.entries().map(\.id), ["wa"])
        XCTAssertEqual(store.entries().map(\.id).filter { ChartStore.clash($0, "wa") }, ["wa"])
    }

    func testDeleteRemovesFileAndEntriesIgnoreOtherFiles() throws {
        let south = try writePMTiles(metadata: Data(#"{"name":"ChompChamp chart wa-south"}"#.utf8), tileType: 1, compression: 1)
        try store.importFile(from: south)
        try Data("notes".utf8).write(to: directory.appendingPathComponent("notes.txt"))
        XCTAssertEqual(store.entries().map(\.id), ["wa-south"])
        store.delete(id: "wa-south")
        XCTAssertTrue(store.entries().isEmpty)
        store.delete(id: "../escape")
        XCTAssertFalse(FileManager.default.fileExists(atPath: directory.deletingLastPathComponent().appendingPathComponent("escape.pmtiles").path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: parent.appendingPathComponent("escape.pmtiles").path))
    }

    func testSectionNamesAndClashes() {
        XCTAssertEqual(ChartStore.sectionOf("ChompChamp chart wa-south"), "wa-south")
        XCTAssertEqual(ChartStore.sectionOf("ChompChamp chart wa2"), "wa2")
        XCTAssertEqual(ChartStore.sectionOf("ChompChamp WA chart"), "wa")
        XCTAssertEqual(ChartStore.sectionOf(""), "wa")
        XCTAssertTrue(ChartStore.clash("wa", "wa-south"))
        XCTAssertTrue(ChartStore.clash("wa-south", "wa"))
        XCTAssertFalse(ChartStore.clash("wa-south", "wa-north"))
    }

    /// Writes a minimal PMTiles v3 file: 127-byte header, metadata, then the bytes 9 8 7 6 5 4 3 2.
    private func writePMTiles(metadata: Data, tileType: UInt8, compression: UInt8) throws -> URL {
        var data = Data(count: 127)
        data.replaceSubrange(0..<7, with: Array("PMTiles".utf8))
        data[7] = 3
        setU64(&data, UInt64(127), at: 24)
        setU64(&data, UInt64(metadata.count), at: 32)
        data[97] = compression
        data[99] = tileType
        data.append(metadata)
        data.append(contentsOf: [9, 8, 7, 6, 5, 4, 3, 2])
        let url = sources.appendingPathComponent("source-\(UUID().uuidString).pmtiles")
        try data.write(to: url)
        return url
    }

    private func setU64(_ data: inout Data, _ value: UInt64, at offset: Int) {
        for i in 0..<8 { data[offset + i] = UInt8(truncatingIfNeeded: value >> (8 * UInt64(i))) }
    }
}
