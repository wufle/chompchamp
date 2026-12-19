import XCTest
@testable import ChompChamp

final class PlannerSchemeHandlerTests: XCTestCase {
    private let root = URL(fileURLWithPath: "/tmp/ChompChamp.app", isDirectory: true)

    func testResolvesPageAtRootAndFlatFiles() {
        XCTAssertEqual(BundlePath.resolve("/", in: root)?.path, "/tmp/ChompChamp.app/index.html")
        XCTAssertEqual(BundlePath.resolve("", in: root)?.path, "/tmp/ChompChamp.app/index.html")
        XCTAssertEqual(BundlePath.resolve("/index.html", in: root)?.path, "/tmp/ChompChamp.app/index.html")
        XCTAssertEqual(BundlePath.resolve("/wa-south.pmtiles", in: root)?.path, "/tmp/ChompChamp.app/wa-south.pmtiles")
    }

    func testRejectsTraversalAndSubdirectories() {
        XCTAssertNil(BundlePath.resolve("/..", in: root))
        XCTAssertNil(BundlePath.resolve("/../secret", in: root))
        XCTAssertNil(BundlePath.resolve("/sub/file", in: root))
        XCTAssertNil(BundlePath.resolve("/.", in: root))
    }

    func testParsesByteRanges() {
        XCTAssertEqual(ByteRange.parse("bytes=0-99", size: 1000), ByteRange(start: 0, end: 99))
        XCTAssertEqual(ByteRange.parse("bytes=0-99", size: 1000)?.length, 100)
        XCTAssertEqual(ByteRange.parse("bytes=900-", size: 1000), ByteRange(start: 900, end: 999))
        XCTAssertEqual(ByteRange.parse("bytes=-100", size: 1000), ByteRange(start: 900, end: 999))
        XCTAssertEqual(ByteRange.parse("bytes=990-5000", size: 1000), ByteRange(start: 990, end: 999))
        XCTAssertEqual(ByteRange.parse("bytes=999-999", size: 1000), ByteRange(start: 999, end: 999))
    }

    func testIgnoresInvalidOrMultipleByteRanges() {
        XCTAssertNil(ByteRange.parse("bytes=1000-", size: 1000))
        XCTAssertNil(ByteRange.parse("bytes=500-100", size: 1000))
        XCTAssertNil(ByteRange.parse("bytes=0-0,5-10", size: 1000))
        XCTAssertNil(ByteRange.parse("bytes=-0", size: 1000))
        XCTAssertNil(ByteRange.parse("items=0-5", size: 1000))
        XCTAssertNil(ByteRange.parse(nil, size: 1000))
        XCTAssertNil(ByteRange.parse("bytes=0-1", size: 0))
    }
}
