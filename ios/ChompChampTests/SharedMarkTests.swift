import XCTest
@testable import ChompChamp

/** The same cases as SharedMark.kt (SharedMarkTest) and the planner's web/test.mjs, so each opens the other's links. */
final class SharedMarkTests: XCTestCase {
    private let reef = SharedMark(lat: -32.0533, lon: 115.7491, name: "Dave's reef (2).", depth: "5–10")
    private let link = "https://wufle.github.io/chompchamp/#mark=-32.053300,115.749100&name=Dave%27s%20reef%20%282%29%2E&depth=5%E2%80%9310"

    func testLinkAndMessage() {
        XCTAssertEqual(reef.link(), link)
        XCTAssertEqual(reef.message(), "Dave's reef (2).\n32°03.198'S 115°44.946'E\nDepth (est.): 5–10 m\n\(link)")
        XCTAssertEqual(SharedMark(lat: -32.0, lon: 115.0, name: "A", depth: "land").link(),
                       "https://wufle.github.io/chompchamp/#mark=-32.000000,115.000000&name=A")
    }

    func testReadsItBack() {
        XCTAssertEqual(SharedMark.parse(reef.link()), reef)
        XCTAssertEqual(SharedMark.parse("Look:\n\(reef.message())\nsee you there"), reef)
        XCTAssertEqual(SharedMark.parse(reef.message().replacingOccurrences(of: "\n", with: "")), reef)   // pasted into a one-line box
        let custom = reef.link().replacingOccurrences(of: SharedMark.site + "#", with: "chompchamp://mark?")
        XCTAssertEqual(custom, "chompchamp://mark?mark=-32.053300,115.749100&name=Dave%27s%20reef%20%282%29%2E&depth=5%E2%80%9310")
        XCTAssertEqual(SharedMark.parse(custom), reef)
        let odd = SharedMark(lat: -32.5, lon: 115, name: "🐟 & a=b")
        XCTAssertEqual(SharedMark.parse(odd.link()), odd)
        XCTAssertEqual(SharedMark.parse("#mark=-32.5%2C115&name=%zz&depth=%3Cb%3E"), SharedMark(lat: -32.5, lon: 115, name: "Shared mark"))
    }

    func testRefusesOthers() {
        for t in ["", "-32.05, 115.7", "#mark=", "#mark=abc,1", "#mark=-95,115", "#mark=-32,190", SharedMark.site] {
            XCTAssertNil(SharedMark.parse(t), t)
        }
    }

    func testRecognisesLinks() {
        XCTAssertTrue(SharedMark.isLink(URL(string: "chompchamp://mark?mark=-32.053300,115.749100&name=reef")!))
        XCTAssertTrue(SharedMark.isLink(URL(string: "https://wufle.github.io/chompchamp/#mark=-32.053300,115.749100")!))
        XCTAssertTrue(SharedMark.isLink(URL(string: "https://wufle.github.io/chompchamp/")!))
        XCTAssertFalse(SharedMark.isLink(URL(string: "https://example.com/chompchamp/#mark=-32.053300,115.749100")!))
        XCTAssertFalse(SharedMark.isLink(URL(fileURLWithPath: "/tmp/wa-south.pmtiles")))
    }

    /** A link posted by the app reaches the planner page and shows the shared mark, ready to save. */
    @MainActor
    func testSharedLinkShowsMarkInPlanner() async throws {
        let controller = PlannerController()
        let web = controller.webView
        func js(_ script: String) async throws -> Any? {
            try await withCheckedThrowingContinuation { cont in
                web.evaluateJavaScript(script) { result, error in
                    if let error { cont.resume(throwing: error) } else { cont.resume(returning: result) }
                }
            }
        }
        func waitFor(_ script: String, _ ok: (Any?) -> Bool) async throws {
            for _ in 0..<100 {
                if ok(try? await js(script)) { return }
                try await Task.sleep(for: .milliseconds(100))
            }
            XCTFail("timed out waiting for: \(script)")
        }
        try await waitFor("typeof window.__planner === 'object' && !!window.__planner.map") { ($0 as? Bool) == true }
        let url = URL(string: "chompchamp://mark?mark=-32.053300,115.749100&name=Dave%27s%20reef%20%282%29%2E&depth=5%E2%80%9310")!
        NotificationCenter.default.post(name: .chompOpenSharedMark, object: url)
        try await waitFor("document.querySelector('dialog.dlg h2')?.textContent || ''") {
            (($0 as? String) ?? "").contains("Shared mark: Dave's reef (2).")
        }
        let body = try await js("document.querySelector('dialog.dlg .body')?.textContent || ''") as? String ?? ""
        XCTAssertTrue(body.contains("32°03.198'S  115°44.946'E"), body)
        XCTAssertTrue(body.contains("Depth (est.): 5–10 m"), body)
        _ = try await js("document.querySelector('dialog.dlg .acts .primary')?.click()")
        try await waitFor("window.__planner.state.marks.some(m => m.name === \"Dave's reef (2).\")") { ($0 as? Bool) == true }
    }
}
