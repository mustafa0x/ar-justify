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
    let base = baseAttributes(font: font, direction: .rtl)
    let fontHasTatweel = hasTatweelGlyph(font)
    let measurer = LineMeasurer(
        lineAdvance: { advance(makePlainLine($0, base: base)) },
        wordAdvance: { checkedLine($0, font: font, fontHasTatweel: fontHasTatweel, base: base)?.advance }
    )
    var naturalCache: [[UInt16]: (line: CTLine, advance: Double)] = [:]
    let naturalEntries = verses.flatMap { [$0.sadr, $0.ajz] }.compactMap { text -> (line: CTLine, advance: Double)? in
        let range = NSRange(location: 0, length: text.utf16.count)
        guard hardBreaks.firstMatch(in: text, range: range) == nil else { return nil }
        let key = Array(text.utf16)
        if let cached = naturalCache[key] { return cached }
        let line = makePlainLine(text, base: base)
        let entry = (line, advance(line))
        naturalCache[key] = entry
        return entry
    }
    if naturalEntries.count == verses.count * 2,
       let widest = naturalEntries.map(\.advance).max(),
       widest <= availableColumn {
        let column = min(widest + max(0, options.stretchEm) * fontSize, availableColumn)
        var cache: [[UInt16]: Double?] = [:]
        func half(_ text: String, _ natural: (line: CTLine, advance: Double)) -> HalfLayout {
            let range = 0..<text.utf16.count
            var verifiedLine: CTLine?
            let line = fitSlice(text, range: range, width: column, candidates: candidates(text, options.style),
                                measurer: measurer, cache: &cache, natural: natural.advance,
                                verify: { decorated in
                                    guard let built = checkedLine(decorated, font: font, fontHasTatweel: fontHasTatweel, base: base) else {
                                        return nil
                                    }
                                    verifiedLine = built.line
                                    return built.advance
                                })
            let fallback = !line.insertions.isEmpty && !preservesOrder(natural.line, isolated: verifiedLine!, plan: line)
            return HalfLayout(alignment: .start, paragraphs: [
                ParagraphPlan(sourceRange: range, lines: fallback ? [] : [line], useNativeLayout: fallback)
            ])
        }
        return PoemLayout(mode: .paired, columnWidth: column, gutterWidth: gutter,
                          verses: verses.enumerated().map { i, verse in
                              VerseLayout(sadr: half(verse.sadr, naturalEntries[i * 2]),
                                          ajz: half(verse.ajz, naturalEntries[i * 2 + 1]))
                          })
    }

    func stacked(_ text: String, alignment: RTLEdge) -> HalfLayout {
        HalfLayout(alignment: alignment, paragraphs: layoutParagraphs(
            text: text, width: width, font: font, options: nil))
    }
    return PoemLayout(mode: .stacked, columnWidth: nil, gutterWidth: nil, verses: verses.map {
        VerseLayout(sadr: stacked($0.sadr, alignment: .start), ajz: stacked($0.ajz, alignment: .end))
    })
}
