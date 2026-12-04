import CoreText
import Foundation

public struct Verse {
    public let sadr: String
    public let ajz: String

    public init(sadr: String, ajz: String) {
        self.sadr = sadr
        self.ajz = ajz
    }
}

public struct PoemOptions {
    public var style: Style
    public var gutterEm: Double
    public var stretchEm: Double

    public init(style: Style = .simple, gutterEm: Double = 2.5, stretchEm: Double = 0.25) {
        self.style = style
        self.gutterEm = gutterEm
        self.stretchEm = stretchEm
    }
}

public enum PoemMode { case paired, stacked }
public enum RTLEdge { case start, end }

public struct HalfLayout {
    public let alignment: RTLEdge
    public let paragraphs: [ParagraphPlan]
}

public struct VerseLayout {
    public let sadr: HalfLayout
    public let ajz: HalfLayout
}

public struct PoemLayout {
    public let mode: PoemMode
    public let columnWidth: Double?
    public let gutterWidth: Double?
    public let verses: [VerseLayout]
}

public func layoutArabicPoem(verses: [Verse], width: Double, font: CTFont,
                             options: PoemOptions = PoemOptions()) -> PoemLayout {
    let fontSize = Double(CTFontGetSize(font))
    let gutter = options.gutterEm * fontSize
    let availableColumn = (width - gutter) / 2
    let measurer = lineMeasurer(font: font, direction: .rtl)
    let naturalWidths = verses.flatMap { [$0.sadr, $0.ajz] }.compactMap { text -> Double? in
        let range = NSRange(location: 0, length: text.utf16.count)
        guard hardBreaks.firstMatch(in: text, range: range) == nil else { return nil }
        return measurer.lineAdvance(text)
    }
    if naturalWidths.count == verses.count * 2, let widest = naturalWidths.max(), widest <= availableColumn {
        let column = min(widest + max(0, options.stretchEm) * fontSize, availableColumn)
        var cache: [[UInt16]: Double?] = [:]
        func half(_ text: String) -> HalfLayout {
            let range = 0..<text.utf16.count
            let line = fitSlice(text, range: range, width: column, candidates: candidates(text, options.style),
                                measurer: measurer, cache: &cache, verify: measurer.wordAdvance)
            let fallback: Bool
            if line.insertions.isEmpty {
                fallback = false
            } else {
                let original = CTLineCreateWithAttributedString(
                    attributed(DisplayText(text: text, gaps: []), font: font, direction: .rtl))
                fallback = !preservesOrder(original, isolated: makeLine(line, in: text, font: font), plan: line)
            }
            return HalfLayout(alignment: .start, paragraphs: [
                ParagraphPlan(sourceRange: range, lines: fallback ? [] : [line], useNativeLayout: fallback)
            ])
        }
        return PoemLayout(mode: .paired, columnWidth: column, gutterWidth: gutter,
                          verses: verses.map { VerseLayout(sadr: half($0.sadr), ajz: half($0.ajz)) })
    }

    func stacked(_ text: String, alignment: RTLEdge) -> HalfLayout {
        HalfLayout(alignment: alignment, paragraphs: layoutParagraphs(
            text: text, width: width, font: font, options: ProseOptions(), justify: false))
    }
    return PoemLayout(mode: .stacked, columnWidth: nil, gutterWidth: nil, verses: verses.map {
        VerseLayout(sadr: stacked($0.sadr, alignment: .start), ajz: stacked($0.ajz, alignment: .end))
    })
}
