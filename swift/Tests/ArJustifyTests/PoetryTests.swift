import CoreText
import XCTest
@testable import ArJustify

final class PoetryTests: XCTestCase {
    private let font = CTFontCreateWithName("GeezaPro" as CFString, 24, nil)

    private func natural(_ text: String) -> Double {
        advance(makeLine(fitLine(text: text, width: 0, font: font), in: text, font: font))
    }

    func testPairedColumnsReduceStretchAtTheThresholdAndDoNotExpandGaps() throws {
        let verses = [Verse(sadr: "بسم لا", ajz: "لا  لا"), Verse(sadr: "بسم", ajz: "لا")]
        let widest = natural("بسم لا")
        let gutter = 60.0
        let threshold = widest * 2 + gutter
        let full = layoutArabicPoem(verses: verses, width: threshold + 20, font: font)
        let reduced = layoutArabicPoem(verses: verses, width: threshold + 2.5, font: font)
        let exact = layoutArabicPoem(verses: verses, width: threshold, font: font)
        XCTAssertEqual(full.mode, .paired)
        XCTAssertEqual(reduced.mode, .paired)
        XCTAssertEqual(exact.mode, .paired)
        XCTAssertEqual(try XCTUnwrap(full.columnWidth), widest + 6, accuracy: 0.001)
        XCTAssertEqual(try XCTUnwrap(reduced.columnWidth), widest + 1.25, accuracy: 0.001)
        XCTAssertEqual(full.gutterWidth, gutter)
        XCTAssertEqual(full.verses.count, 2)
        for (verse, layout) in zip(verses, full.verses) {
            for (text, half) in [(verse.sadr, layout.sadr), (verse.ajz, layout.ajz)] {
                let paragraph = try XCTUnwrap(half.paragraphs.first)
                XCTAssertFalse(paragraph.useNativeLayout)
                XCTAssertEqual(paragraph.lines.count, 1)
                let line = try XCTUnwrap(paragraph.lines.first)
                XCTAssertEqual(line.sourceRange, 0..<text.utf16.count)
                XCTAssertTrue(line.gaps.isEmpty)
                XCTAssertLessThanOrEqual(advance(makeLine(line, in: text, font: font)), full.columnWidth!)
            }
        }
        XCTAssertFalse(full.verses[0].sadr.paragraphs[0].lines[0].insertions.isEmpty)
        XCTAssertEqual(layoutArabicPoem(verses: verses, width: threshold - 0.01, font: font).mode, .stacked)
    }

    func testStackedHalvesWrapNaturallyAtOppositeRtlEdges() {
        let verse = Verse(sadr: "بسم الله الرحمن", ajz: "لا لا لا لا")
        let width = max(natural("الرحمن"), natural("لا لا")) + 3
        let result = layoutArabicPoem(verses: [verse], width: width, font: font)
        XCTAssertEqual(result.mode, .stacked)
        XCTAssertNil(result.columnWidth)
        XCTAssertNil(result.gutterWidth)
        let halves = result.verses[0]
        XCTAssertEqual(halves.sadr.alignment, .start)
        XCTAssertEqual(halves.ajz.alignment, .end)
        for (text, half) in [(verse.sadr, halves.sadr), (verse.ajz, halves.ajz)] {
            let lines = half.paragraphs[0].lines
            XCTAssertGreaterThan(lines.count, 1)
            XCTAssertEqual(lines.map { $0.displayText(in: text).text }.joined(separator: " "), text)
            XCTAssertTrue(lines.allSatisfy { $0.gaps.isEmpty && $0.insertions.isEmpty })
        }
    }

    func testEmptyPoemHasNoColumnsOrVerses() {
        let result = layoutArabicPoem(verses: [], width: 500, font: font)
        XCTAssertEqual(result.mode, .stacked)
        XCTAssertNil(result.columnWidth)
        XCTAssertNil(result.gutterWidth)
        XCTAssertTrue(result.verses.isEmpty)
    }

    func testNELVerticalTabAndFormFeedAreHardBreaks() {
        for separator in ["\u{0085}", "\u{000B}", "\u{000C}"] {
            let sadr = "لا\(separator)\(separator)لا"
            let result = layoutArabicPoem(verses: [Verse(sadr: sadr, ajz: "لا")], width: 250, font: font)
            XCTAssertEqual(result.mode, .stacked, "\(separator.debugDescription)")
            let paragraphs = result.verses[0].sadr.paragraphs
            XCTAssertEqual(paragraphs.map(\.sourceRange), [0..<2, 3..<3, 4..<6])
            XCTAssertEqual(paragraphs.flatMap(\.lines).map { $0.displayText(in: sadr).text }, ["لا", "", "لا"])
        }
    }

    func testHardBreakInEitherHalfStacksTheWholePoem() {
        let verses = [Verse(sadr: "لا", ajz: "لا"), Verse(sadr: "لا", ajz: "لا\r\nلا")]
        let result = layoutArabicPoem(verses: verses, width: 500, font: font)
        XCTAssertEqual(result.mode, .stacked)
        XCTAssertEqual(result.verses[1].ajz.paragraphs.map(\.sourceRange), [0..<2, 4..<6])
    }

    func testNonFiniteSecondHalfMatchesAggregatePairingCheck() {
        var scale = CGAffineTransform(scaleX: 1e308, y: 1)
        let extreme = CTFontCreateWithName("GeezaPro" as CFString, 24, &scale)
        let result = layoutArabicPoem(verses: [Verse(sadr: "", ajz: "\u{200D}")], width: 100, font: extreme)
        XCTAssertEqual(result.mode, .paired)
    }
}
