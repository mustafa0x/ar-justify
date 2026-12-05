import CoreText
import XCTest
@testable import ArJustify

final class ProseTests: XCTestCase {
    private let font = CTFontCreateWithName("GeezaPro" as CFString, 24, nil)

    func testHardBreaksKeepBlankRowsAndSourceOffsets() {
        let text = "لا\r\n\r\nلا\rلا\nلا\u{2028}لا\u{2029}"
        let paragraphs = justifyArabic(text: text, width: 70, font: font)
        XCTAssertEqual(paragraphs.map(\.sourceRange), [0..<2, 4..<4, 6..<8, 9..<11, 12..<14, 15..<17, 18..<18])
        XCTAssertEqual(paragraphs.flatMap(\.lines).map { $0.displayText(in: text).text }, ["لا", "", "لا", "لا", "لا", "لا", ""])
    }

    func testGapOnlyLinesReachMarginAndDefaultLastLineStaysNatural() {
        let text = "لا  لا لا لا لا لا"
        let lines = justifyArabic(text: text, width: 45, font: font)[0].lines
        XCTAssertEqual(lines.map(\.sourceRange), [0..<6, 7..<12, 13..<18])
        XCTAssertTrue(lines.allSatisfy { $0.insertions.isEmpty })
        XCTAssertEqual(lines[0].gaps.map(\.range), [2..<4])
        XCTAssertEqual(advance(makeLine(lines[0], in: text, font: font)), 45, accuracy: 0.001)
        XCTAssertEqual(advance(makeLine(lines[1], in: text, font: font)), 45, accuracy: 0.001)
        XCTAssertTrue(lines[2].gaps.isEmpty)
        let expanded = justifyArabic(text: text, width: 45, font: font,
                                     options: ProseOptions(justifyLastLine: true))[0].lines
        XCTAssertEqual(expanded.map(\.sourceRange), lines.map(\.sourceRange))
        XCTAssertEqual(expanded[2].gaps.map(\.range), [15..<16])
        XCTAssertEqual(advance(makeLine(expanded[2], in: text, font: font)), 45, accuracy: 0.001)
    }

    func testEqualGapExpansionReachesMarginAroundTab() throws {
        let text = "لا لا\tلا لا"
        let paragraph = justifyArabic(text: text, width: 90, font: font,
                                      options: ProseOptions(justifyLastLine: true))[0]
        XCTAssertFalse(paragraph.useNativeLayout)
        XCTAssertEqual(paragraph.lines.count, 1)
        let line = try XCTUnwrap(paragraph.lines.first)
        XCTAssertEqual(line.displayText(in: text).text, text)
        XCTAssertEqual(line.gaps.map(\.range), [2..<3, 8..<9])
        XCTAssertEqual(Set(line.gaps.map(\.extraAdvance)).count, 1)
        XCTAssertEqual(advance(makeLine(line, in: text, font: font)), 90, accuracy: 0.001)
    }

    func testGapSpacingSearchReachesMarginBeyondFirstTabStop() throws {
        let text = "لا لا\tلا لا"
        let paragraph = justifyArabic(text: text, width: 145, font: font,
                                      options: ProseOptions(justifyLastLine: true))[0]
        XCTAssertFalse(paragraph.useNativeLayout)
        XCTAssertEqual(paragraph.lines.count, 1)
        let line = try XCTUnwrap(paragraph.lines.first)
        XCTAssertEqual(line.displayText(in: text).text, text)
        XCTAssertEqual(line.gaps.map(\.range), [2..<3, 8..<9])
        XCTAssertEqual(Set(line.gaps.map(\.extraAdvance)).count, 1)
        XCTAssertEqual(advance(makeLine(line, in: text, font: font)), 145, accuracy: 0.001)
    }

    func testGapSpacingSearchCanGrowPastResidual() throws {
        let text = "a  b\tب"
        let target = 84.0
        let options = ProseOptions(justifyLastLine: true)
        let paragraph = justifyArabic(text: text, width: target, font: font, options: options)[0]
        XCTAssertFalse(paragraph.useNativeLayout)
        XCTAssertEqual(paragraph.lines.count, 1)
        let line = try XCTUnwrap(paragraph.lines.first)
        XCTAssertEqual(line.gaps.map(\.range), [1..<3])
        XCTAssertEqual(line.displayText(in: text).text, text)
        XCTAssertEqual(advance(makeLine(line, in: text, font: font)), target, accuracy: 0.001)
    }

    func testGapSpacingKeepsNaturalWidthWhenSearchDoesNotFindFit() throws {
        let text = "a a\tx a a"
        let target = 224.668188
        let natural = try XCTUnwrap(justifyArabic(text: text, width: target, font: font)[0].lines.first)
        let expanded = try XCTUnwrap(justifyArabic(text: text, width: target, font: font,
                                                   options: ProseOptions(justifyLastLine: true))[0].lines.first)
        XCTAssertEqual(expanded.sourceRange, 0..<text.utf16.count)
        XCTAssertTrue(expanded.gaps.isEmpty)
        XCTAssertEqual(advance(makeLine(expanded, in: text, font: font)),
                       advance(makeLine(natural, in: text, font: font)), accuracy: 0.001)
    }

    func testWhitespaceAndGapCoordinatesWithInsertions() throws {
        let options = ProseOptions(justifyLastLine: true)
        let text = "  لا  لا\u{00a0}لا\u{feff}لا  "
        let line = try XCTUnwrap(justifyArabic(text: text, width: 125, font: font, options: options)[0].lines.first)
        XCTAssertEqual(line.displayText(in: text).text, text)
        XCTAssertEqual(line.gaps.map(\.range), [4..<6])

        let joined = "بسم لا  لا"
        let decorated = try XCTUnwrap(justifyArabic(text: joined, width: 100, font: font, options: options)[0].lines.first)
        let count = try XCTUnwrap(decorated.insertions.first).count
        XCTAssertEqual(decorated.displayText(in: joined).gaps.map(\.range), [(3 + count)..<(4 + count), (6 + count)..<(8 + count)])
        XCTAssertEqual(advance(makeLine(decorated, in: joined, font: font)), 100, accuracy: 0.001)
    }

    func testSplitTokenIsNeverElongatedAndSubClusterWidthStillAdvances() {
        let word = "بببببببببب"
        let options = ProseOptions(justifyLastLine: true)
        let paragraph = justifyArabic(text: word, width: 78, font: font, options: options)[0]
        XCTAssertFalse(paragraph.useNativeLayout)
        let lines = paragraph.lines
        XCTAssertGreaterThan(lines.count, 1)
        XCTAssertTrue(lines.allSatisfy { $0.insertions.isEmpty })
        let slices = lines.map { $0.displayText(in: word).text }
        XCTAssertEqual(slices.joined(), word)
        XCTAssertTrue(slices.contains { !fitLine(text: $0, width: 78, font: font).insertions.isEmpty })

        let clusters = "😺بّ"
        let tiny = justifyArabic(text: clusters, width: 0.1, font: font)[0].lines
        XCTAssertEqual(tiny.map(\.sourceRange), [0..<2, 2..<4])
        XCTAssertEqual(tiny.map { $0.displayText(in: clusters).text }, ["😺", "بّ"])
    }

    func testSoftWrapKeepsMarkedSpaceTogether() {
        let text = "ب \u{0651}ب"
        let paragraph = justifyArabic(text: text, width: 25, font: font)[0]
        XCTAssertFalse(paragraph.useNativeLayout)
        XCTAssertGreaterThan(paragraph.lines.count, 1)
        let boundaries: Set<Int> = [0, 1, 3, 4]
        for line in paragraph.lines {
            XCTAssertTrue(boundaries.contains(line.sourceRange.lowerBound))
            XCTAssertTrue(boundaries.contains(line.sourceRange.upperBound))
        }
        XCTAssertEqual(paragraph.lines.map { $0.displayText(in: text).text }.joined(), text)
    }

    func testContextualFallbackDrawsSnappedMarkedSpaceRanges() {
        let text = "ب \u{0651}ب"
        let paragraph = justifyArabic(text: text, width: 25, font: font, options: ProseOptions(direction: .ltr))[0]
        XCTAssertFalse(paragraph.useNativeLayout)
        XCTAssertEqual(paragraph.lines.map(\.sourceRange), [0..<1, 1..<4])
        XCTAssertEqual(paragraph.lines.map { $0.displayText(in: text).text }.joined(), text)
        for plan in paragraph.lines {
            let drawnRange = CTLineGetStringRange(makeLine(plan, in: text, font: font, direction: .ltr))
            XCTAssertEqual(drawnRange.location, plan.sourceRange.lowerBound)
            XCTAssertEqual(drawnRange.length, plan.sourceRange.count)
        }
    }

    func testFallsBackWhenIsolationMakesAFittingArabicLineOverflow() {
        let text = "بببببببببب"
        let paragraph = justifyArabic(text: text, width: 44, font: font)[0]
        XCTAssertTrue(paragraph.useNativeLayout)
        XCTAssertTrue(paragraph.lines.isEmpty)
    }

    func testMixedTextUsesParagraphFallbackOnlyWhenVisualOrderChanges() {
        let mixed = "قبل abc 12! بعد"
        let safe = justifyArabic(text: mixed, width: 74, font: font)[0]
        XCTAssertFalse(safe.useNativeLayout)
        XCTAssertEqual(safe.lines.map { $0.displayText(in: mixed).text }, ["قبل abc", "12! بعد"])
        let unsafe = justifyArabic(text: "قبل abc - 123 بعد", width: 28, font: font)[0]
        XCTAssertTrue(unsafe.useNativeLayout)
        XCTAssertTrue(unsafe.lines.isEmpty)
    }

    func testLTRBaseDirectionIsUsedForMixedText() throws {
        let text = "abc قبل 12!"
        let paragraph = justifyArabic(text: text, width: 220, font: font, options: ProseOptions(direction: .ltr))[0]
        XCTAssertFalse(paragraph.useNativeLayout)
        let plan = try XCTUnwrap(paragraph.lines.first)
        XCTAssertEqual(plan.sourceRange, 0..<text.utf16.count)
        let line = makeLine(plan, in: text, font: font, direction: .ltr)
        XCTAssertLessThan(CTLineGetOffsetForStringIndex(line, 1, nil),
                          CTLineGetOffsetForStringIndex(line, text.utf16.count - 1, nil))
    }

    func testBaseDirectionChangesFallbackAtSoftWrap() {
        let text = "قبل abc - 123 بعد"
        let rtl = justifyArabic(text: text, width: 28, font: font, options: ProseOptions(direction: .rtl))[0]
        let ltr = justifyArabic(text: text, width: 28, font: font, options: ProseOptions(direction: .ltr))[0]
        XCTAssertTrue(rtl.useNativeLayout)
        XCTAssertFalse(ltr.useNativeLayout)
        XCTAssertGreaterThan(ltr.lines.count, 1)
    }

    func testTabStopOverflowRollsBackOnlyTheAffectedLine() throws {
        let smallFont = CTFontCreateWithName("GeezaPro" as CFString, 18, nil)
        let measure = lineMeasurer(font: smallFont, direction: .rtl)
        let word = "بسم"
        let suffix = "\tلا"
        let first = word + suffix
        let target = try XCTUnwrap(measure.lineAdvance("بسـم" + suffix)) - 0.25
        let wordBudget = try XCTUnwrap(measure.lineAdvance(word)) + target - XCTUnwrap(measure.lineAdvance(first))
        let proposed = fitLine(text: word, width: wordBudget, font: smallFont).displayText(in: word).text
        XCTAssertNotEqual(proposed, word)
        XCTAssertEqual(try XCTUnwrap(measure.lineAdvance(proposed + suffix)) - target, 0.25, accuracy: 0.001)

        let text = first + " " + word
        let paragraph = justifyArabic(text: text, width: target, font: smallFont,
                                      options: ProseOptions(justifyLastLine: true))[0]
        XCTAssertFalse(paragraph.useNativeLayout)
        XCTAssertEqual(paragraph.lines.map(\.sourceRange), [0..<6, 7..<10])
        XCTAssertEqual(paragraph.lines.first?.displayText(in: text).text, first)
        let neighbor = try XCTUnwrap(paragraph.lines.last)
        XCTAssertFalse(neighbor.insertions.isEmpty)
        XCTAssertLessThanOrEqual(advance(makeLine(neighbor, in: text, font: smallFont)), target)
    }

    func testRejectsTatweelNextToAFallbackJoiningLetterOutsideBasicArabic() throws {
        let text = "س\u{0870}"
        let proposed = CTLineCreateWithAttributedString(attributed(
            DisplayText(text: "سـ\u{0870}", gaps: []), font: font, direction: .rtl))
        let fonts = (CTLineGetGlyphRuns(proposed) as! [CTRun]).map { run in
            let face = (CTRunGetAttributes(run) as NSDictionary)[kCTFontAttributeName]! as! CTFont
            return CTFontCopyPostScriptName(face) as String
        }
        try XCTSkipUnless(Set(fonts).count > 1, "The installed Arabic font covers both joining letters")
        XCTAssertEqual(fitLine(text: text, width: 180, font: font).displayText(in: text).text, text)
    }

    func testKashidaLineStaysWithinBudgetAndDraws() throws {
        let text = "بسم"
        let plan = fitLine(text: text, width: 60, font: font)
        XCTAssertFalse(plan.insertions.isEmpty)
        let line = makeLine(plan, in: text, font: font)
        XCTAssertGreaterThan(advance(line), advance(makeLine(fitLine(text: text, width: 0, font: font), in: text, font: font)))
        XCTAssertLessThanOrEqual(advance(line), 60)
        let context = try XCTUnwrap(CGContext(data: nil, width: 100, height: 64, bitsPerComponent: 8,
                                              bytesPerRow: 100, space: CGColorSpaceCreateDeviceGray(),
                                              bitmapInfo: CGImageAlphaInfo.none.rawValue))
        context.setFillColor(gray: 1, alpha: 1)
        context.fill(CGRect(x: 0, y: 0, width: 100, height: 64))
        context.setFillColor(gray: 0, alpha: 1)
        context.textPosition = CGPoint(x: 5, y: 24)
        CTLineDraw(line, context)
        let pixels = UnsafeBufferPointer(start: context.data!.assumingMemoryBound(to: UInt8.self), count: 6400)
        XCTAssertGreaterThan(pixels.filter { $0 < 128 }.count, 10)
    }

    func testWordCacheSeparatesFontsAndDirections() throws {
        let text = "بسم"
        let small = CTFontCreateWithName("GeezaPro" as CFString, 18, nil)
        let large = CTFontCreateWithName("GeezaPro" as CFString, 36, nil)
        var wideMatrix = CGAffineTransform(scaleX: 1.5, y: 1.0)
        let wide = CTFontCreateWithName("GeezaPro" as CFString, 18, &wideMatrix)

        let smallPlan = fitLine(text: text, width: 60, font: small)
        let largePlan = fitLine(text: text, width: 60, font: large)
        let widePlan = fitLine(text: text, width: 60, font: wide)

        let smallCount = smallPlan.insertions.reduce(0) { $0 + $1.count }
        let largeCount = largePlan.insertions.reduce(0) { $0 + $1.count }
        let wideCount = widePlan.insertions.reduce(0) { $0 + $1.count }
        XCTAssertGreaterThan(smallCount, largeCount)
        XCTAssertGreaterThan(smallCount, wideCount)
        XCTAssertLessThanOrEqual(advance(makeLine(largePlan, in: text, font: large)), 60)
        XCTAssertLessThanOrEqual(advance(makeLine(widePlan, in: text, font: wide)), 60)
    }
}
