import Foundation
import XCTest
@testable import ArJustify

private struct Fixtures: Decodable {
    struct PointRecord: Decodable {
        let offset: Int
        let priority: Int
    }

    struct InsertionRecord: Decodable {
        let offset: Int
        let count: Int
    }

    struct Candidates: Decodable {
        let style: String
        let text: String
        let points: [PointRecord]
    }

    struct Allocation: Decodable {
        struct Entry: Decodable {
            let offset: Int
            let priority: Int
            let widths: [Double]
        }
        let name: String
        let natural: Double
        let target: Double
        let points: [Entry]
        let insertions: [InsertionRecord]
    }

    struct Fitting: Decodable {
        struct Line: Decodable {
            let text: String
            let display: String
            let residual: Double
            let insertions: [InsertionRecord]
        }
        let style: String
        let target: Double
        let wordAdvances: [String: Double]
        let lineAdvances: [String: Double]
        let lines: [Line]
    }

    let candidates: [Candidates]
    let allocations: [Allocation]
    let fitting: Fitting

    static func load() throws -> Fixtures {
        var base = URL(fileURLWithPath: #filePath)
        for _ in 0..<4 { base.deleteLastPathComponent() }
        let url = base.appendingPathComponent("test/fixtures/native-parity.json")
        return try JSONDecoder().decode(Fixtures.self, from: Data(contentsOf: url))
    }
}

final class ParityTests: XCTestCase {
    private let styles: [String: Style] = ["simple": .simple, "naskh": .naskh, "nastaliq": .nastaliq]

    func testSharedCandidates() throws {
        for row in try Fixtures.load().candidates {
            XCTAssertEqual(kashidaPoints(row.text, styles[row.style]!), row.points.map { Point(offset: $0.offset, priority: $0.priority) }, "\(row.style): \(row.text)")
        }
    }

    func testSharedAllocations() throws {
        for row in try Fixtures.load().allocations {
            let widths = Dictionary(uniqueKeysWithValues: row.points.map { ($0.offset, $0.widths) })
            let points = row.points.map { Point(offset: $0.offset, priority: $0.priority) }
            let result = allocate(points, natural: row.natural, target: row.target) { widths[$0.offset]![$1] }
            XCTAssertEqual(result, row.insertions.map { Insertion(offset: $0.offset, count: $0.count) }, row.name)
        }
    }

    func testSharedFittingMeasuresActualGapsAndRejectsCombinedOverflow() throws {
        let row = try Fixtures.load().fitting
        var measured: [String] = []
        var wordMeasurements: [String: Int] = [:]
        let measurer = LineMeasurer(lineAdvance: {
            measured.append($0)
            return row.lineAdvances[$0]
        }, wordAdvance: {
            wordMeasurements[$0, default: 0] += 1
            return row.wordAdvances[$0]
        })
        for line in row.lines {
            let result = fitLine(text: line.text, width: row.target, measurer: measurer, style: styles[row.style]!)
            XCTAssertEqual(result.displayText(in: line.text).text, line.display)
            XCTAssertEqual(result.insertions, line.insertions.map { Insertion(offset: $0.offset, count: $0.count) })
            XCTAssertEqual(result.residualWidth, line.residual)
        }
        XCTAssertTrue(measured.contains("بـببـط  لا"))
        XCTAssertEqual(wordMeasurements["بببط"], 1)
    }

    func testAllocateStopsEarlyOnceBudgetIsExhaustedOrNothingGrows() {
        let points = [Point(offset: 1, priority: 9), Point(offset: 3, priority: 4)]
        var calls = 0
        XCTAssertTrue(allocate(points, natural: 20, target: 20.4) { _, _ in calls += 1; return 10 }.isEmpty)
        XCTAssertEqual(calls, 0)

        var measured: [(Int, Int)] = []
        let exact = allocate(points, natural: 10, target: 12.5) { point, count in
            measured.append((point.offset, count))
            return Double(5 + count * 2)
        }
        XCTAssertEqual(exact, [Insertion(offset: 1, count: 1)])
        XCTAssertEqual(measured.count, 2) // Only point 1 (count 0 and 1); point 3 is skipped once width == target - 0.5.
    }
}
