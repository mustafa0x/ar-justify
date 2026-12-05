import CoreText
import Foundation

public enum BaseDirection { case rtl, ltr }

public struct ProseOptions {
    public var style: Style
    public var justifyLastLine: Bool
    public var direction: BaseDirection

    public init(style: Style = .simple, justifyLastLine: Bool = false, direction: BaseDirection = .rtl) {
        self.style = style
        self.justifyLastLine = justifyLastLine
        self.direction = direction
    }
}

public struct ParagraphPlan {
    public let sourceRange: Range<Int>
    public let lines: [LinePlan]
    public let useNativeLayout: Bool
}

let hardBreaks = try! NSRegularExpression(pattern: #"\r\n|[\r\n\u000B\u000C\u0085\u2028\u2029]"#)
private let wordGaps = try! NSRegularExpression(
    pattern: "(?<=\(nonWhitespace)) +(?=\(nonWhitespace))"
)

private func makeParagraphStyle(_ direction: BaseDirection) -> CTParagraphStyle {
    var base: CTWritingDirection = direction == .rtl ? .rightToLeft : .leftToRight
    return withUnsafePointer(to: &base) { pointer in
        var setting = CTParagraphStyleSetting(spec: .baseWritingDirection,
                                              valueSize: MemoryLayout<CTWritingDirection>.size, value: pointer)
        return CTParagraphStyleCreate(&setting, 1)
    }
}

private let rtlParagraphStyle = makeParagraphStyle(.rtl)
private let ltrParagraphStyle = makeParagraphStyle(.ltr)

private struct FontCacheKey: Hashable {
    let font: CTFont
    let direction: BaseDirection

    static func == (lhs: FontCacheKey, rhs: FontCacheKey) -> Bool {
        lhs.direction == rhs.direction && CFEqual(lhs.font, rhs.font)
    }

    func hash(into hasher: inout Hasher) {
        hasher.combine(direction)
        hasher.combine(CFHash(font))
    }
}

private let wordCacheLock = NSLock()
private let maxCachedFonts = 4
private let maxCachedWordsPerFont = 8192
private var wordCacheBuckets: [FontCacheKey: [[UInt16]: Double?]] = [:]
private var wordCacheOrder: [FontCacheKey] = []

func loadWordCache(font: CTFont, direction: BaseDirection) -> [[UInt16]: Double?] {
    let key = FontCacheKey(font: font, direction: direction)
    wordCacheLock.lock()
    defer { wordCacheLock.unlock() }
    return wordCacheBuckets[key] ?? [:]
}

func saveWordCache(_ cache: [[UInt16]: Double?], initialCount: Int, font: CTFont, direction: BaseDirection) {
    guard cache.count > initialCount else { return }
    let key = FontCacheKey(font: font, direction: direction)
    wordCacheLock.lock()
    defer { wordCacheLock.unlock() }
    var bucket = wordCacheBuckets[key] ?? [:]
    if bucket.isEmpty && cache.count <= maxCachedWordsPerFont {
        bucket = cache
    } else if cache.count <= maxCachedWordsPerFont && bucket.count + (cache.count - initialCount) <= maxCachedWordsPerFont {
        for (k, v) in cache where bucket[k] == nil {
            bucket.updateValue(v, forKey: k)
        }
    } else {
        // Keep the cache strictly bounded without retaining unbounded history.
        bucket.removeAll(keepingCapacity: true)
        for (k, v) in cache.prefix(maxCachedWordsPerFont) {
            bucket.updateValue(v, forKey: k)
        }
    }
    wordCacheBuckets[key] = bucket
    if let index = wordCacheOrder.firstIndex(of: key) {
        wordCacheOrder.remove(at: index)
    }
    wordCacheOrder.append(key)
    while wordCacheOrder.count > maxCachedFonts {
        let evicted = wordCacheOrder.removeFirst()
        wordCacheBuckets.removeValue(forKey: evicted)
    }
}

func baseAttributes(font: CTFont, direction: BaseDirection) -> CFDictionary {
    [
        kCTFontAttributeName: font,
        kCTParagraphStyleAttributeName: direction == .rtl ? rtlParagraphStyle : ltrParagraphStyle,
    ] as CFDictionary
}

func makePlainLine(_ text: String, base: CFDictionary) -> CTLine {
    CTLineCreateWithAttributedString(CFAttributedStringCreate(nil, text as CFString, base))
}

func hasTatweelGlyph(_ font: CTFont) -> Bool {
    var tatweel: UniChar = 0x0640
    var glyph: CGGlyph = 0
    return CTFontGetGlyphsForCharacters(font, &tatweel, &glyph, 1)
}

func attributed(_ display: DisplayText, base: CFDictionary) -> NSAttributedString {
    if display.gaps.isEmpty {
        return CFAttributedStringCreate(nil, display.text as CFString, base) as NSAttributedString
    }
    let result = NSMutableAttributedString(string: display.text, attributes: base as? [NSAttributedString.Key: Any])
    for gap in display.gaps {
        result.addAttribute(NSAttributedString.Key(kCTKernAttributeName as String), value: gap.extraAdvance,
                            range: NSRange(location: gap.range.lowerBound, length: 1))
    }
    return result
}

func attributed(_ display: DisplayText, font: CTFont, direction: BaseDirection) -> NSAttributedString {
    attributed(display, base: baseAttributes(font: font, direction: direction))
}

public func makeLine(_ plan: LinePlan, in source: String, font: CTFont, direction: BaseDirection = .rtl) -> CTLine {
    plan.contextualLine ?? CTLineCreateWithAttributedString(
        attributed(plan.displayText(in: source), font: font, direction: direction))
}

func advance(_ line: CTLine) -> Double {
    CTLineGetTypographicBounds(line, nil, nil, nil)
}

private func expandedGaps(_ plan: LinePlan, in text: String, width: Double,
                          measure: (LinePlan) -> Double) -> LinePlan? {
    guard plan.residualWidth > 0 else { return nil }
    let range = plan.sourceRange
    let gaps = wordGaps.matches(in: text, range: NSRange(location: range.lowerBound, length: range.count))
        .map { $0.range.location..<NSMaxRange($0.range) }
    if gaps.isEmpty { return nil }

    var low = 0.0
    var high = plan.residualWidth
    let cap = 2 * plan.residualWidth
    var extra = plan.residualWidth / Double(gaps.count)
    for trial in 0..<18 {
        let spaced = LinePlan(sourceRange: range, insertions: plan.insertions, residualWidth: 0,
                              gaps: gaps.map { WordGap(range: $0, extraAdvance: extra) })
        let measured = measure(spaced)
        if abs(measured - width) < 0.001 {
            return LinePlan(sourceRange: range, insertions: plan.insertions,
                            residualWidth: max(0, width - measured), gaps: spaced.gaps)
        }
        let tooNarrow = measured < width
        if tooNarrow { low = extra } else { high = extra }
        if low >= high {
            // A tab can absorb even the full nominal shortfall.
            if !tooNarrow || high >= cap { break }
            high = cap
            extra = high
        } else {
            extra = trial == 0 && tooNarrow ? high : (low + high) / 2
        }
    }
    return nil
}

func checkedLine(_ text: String, font: CTFont, fontHasTatweel: Bool, base: CFDictionary) -> (line: CTLine, advance: Double)? {
    let result = makePlainLine(text, base: base)
    guard text.unicodeScalars.contains("ـ") else { return (result, advance(result)) }

    let runs = CTLineGetGlyphRuns(result) as! [CTRun]
    if runs.count == 1 {
        let range = CTRunGetStringRange(runs[0])
        if range.location == 0 && range.length == text.utf16.count {
            let face = (CTRunGetAttributes(runs[0]) as NSDictionary)[kCTFontAttributeName]! as! CTFont
            if CFEqual(face, font) {
                return fontHasTatweel ? (result, advance(result)) : nil
            }
            return hasTatweelGlyph(face) ? (result, advance(result)) : nil
        }
    }

    var offset = 0
    let neighbors = text.unicodeScalars.compactMap { scalar -> (offset: Int, type: Int, tatweel: Bool)? in
        let start = offset
        offset += scalar.utf16.count
        let type = joiningInfo(scalar).type
        // Marks and invisible joiners do not supply the font of the joining letter.
        if type == 5 || scalar.value == 0x200D { return nil }
        return (start, type, scalar.value == 0x0640)
    }
    let fonts = runs.map { run in
        let r = CTRunGetStringRange(run)
        let font = (CTRunGetAttributes(run) as NSDictionary)[kCTFontAttributeName]! as! CTFont
        return (range: r.location..<(r.location + r.length), font: font)
    }
    func fontAt(_ offset: Int) -> CTFont? {
        fonts.first { $0.range.contains(offset) }?.font
    }
    for (i, scalar) in neighbors.enumerated() where scalar.tatweel {
        guard let face = fontAt(scalar.offset), hasTatweelGlyph(face) else { return nil }
        if i > 0, (2...4).contains(neighbors[i - 1].type),
           let before = fontAt(neighbors[i - 1].offset), !CFEqual(face, before) { return nil }
        if i + 1 < neighbors.count, [1, 3, 4].contains(neighbors[i + 1].type),
           let after = fontAt(neighbors[i + 1].offset), !CFEqual(face, after) { return nil }
    }
    return (result, advance(result))
}

func lineMeasurer(font: CTFont, direction: BaseDirection) -> LineMeasurer {
    let base = baseAttributes(font: font, direction: direction)
    let fontHasTatweel = hasTatweelGlyph(font)
    return LineMeasurer(
        lineAdvance: { advance(makePlainLine($0, base: base)) },
        wordAdvance: { checkedLine($0, font: font, fontHasTatweel: fontHasTatweel, base: base)?.advance }
    )
}

public func fitLine(text: String, width: Double, font: CTFont, style: Style = .simple) -> LinePlan {
    let measurer = lineMeasurer(font: font, direction: .rtl)
    var cache = loadWordCache(font: font, direction: .rtl)
    let initialCount = cache.count
    let plan = fitSlice(text, range: 0..<text.utf16.count, width: width, candidates: candidates(text, style),
                        measurer: measurer, cache: &cache, verify: measurer.wordAdvance)
    saveWordCache(cache, initialCount: initialCount, font: font, direction: .rtl)
    return plan
}

private func visualOrder(_ line: CTLine, offsets: [Int?], origin: Int) -> [Int] {
    (CTLineGetGlyphRuns(line) as! [CTRun]).flatMap { run -> [Int] in
        let r = CTRunGetStringRange(run)
        let range = r.location..<(r.location + r.length)
        let rtl = CTRunGetStatus(run).contains(.rightToLeft)
        return (rtl ? Array(range.reversed()) : Array(range)).compactMap { i in
            let index = i - origin
            guard offsets.indices.contains(index), let offset = offsets[index] else { return nil }
            return offset * 2 + (rtl ? 1 : 0)
        }
    }
}

func preservesOrder(_ original: CTLine, isolated: CTLine, plan: LinePlan) -> Bool {
    let range = plan.sourceRange
    var offsets: [Int?] = []
    var insertions = plan.insertions[...]
    for i in range {
        if let insertion = insertions.first, insertion.offset == i {
            offsets += Array(repeating: nil, count: insertion.count)
            insertions = insertions.dropFirst()
        }
        offsets.append(i)
    }
    return visualOrder(original, offsets: range.map(Optional.some), origin: range.lowerBound) ==
        visualOrder(isolated, offsets: offsets, origin: 0)
}

public func justifyArabic(text: String, width: Double, font: CTFont,
                          options: ProseOptions = ProseOptions()) -> [ParagraphPlan] {
    layoutParagraphs(text: text, width: width, font: font, options: options)
}

func layoutParagraphs(text: String, width: Double, font: CTFont,
                      options: ProseOptions?) -> [ParagraphPlan] {
    let source = text as NSString
    var start = 0
    var ranges: [Range<Int>] = []
    for separator in hardBreaks.matches(in: text, range: NSRange(location: 0, length: source.length)) {
        ranges.append(start..<separator.range.location)
        start = NSMaxRange(separator.range)
    }
    ranges.append(start..<source.length)
    let direction = options?.direction ?? .rtl
    let base = baseAttributes(font: font, direction: direction)
    let fontHasTatweel = hasTatweelGlyph(font)
    let measurer = LineMeasurer(
        lineAdvance: { advance(makePlainLine($0, base: base)) },
        wordAdvance: { checkedLine($0, font: font, fontHasTatweel: fontHasTatweel, base: base)?.advance }
    )
    var cache = options != nil ? loadWordCache(font: font, direction: direction) : [:]
    let initialCacheCount = cache.count
    defer {
        if options != nil {
            saveWordCache(cache, initialCount: initialCacheCount, font: font, direction: direction)
        }
    }
    return ranges.map { paragraphRange in
        let paragraph = source.slice(paragraphRange)
        let utf16 = paragraph as NSString
        let typesetter = CTTypesetterCreateWithAttributedString(
            attributed(DisplayText(text: paragraph, gaps: []), base: base))
        var frozen: [(range: Range<Int>, next: Int)] = []
        var snapped = false
        var boundaries = [0]
        for grapheme in paragraph { boundaries.append(boundaries.last! + grapheme.utf16.count) }
        var startBoundary = 0
        repeat {
            let cursor = boundaries[startBoundary]
            var count = CTTypesetterSuggestLineBreak(typesetter, cursor, max(0, width))
            if count == 0 && cursor < utf16.length {
                count = CTTypesetterSuggestClusterBreak(typesetter, cursor, max(0, width))
            }
            var nextBoundary = startBoundary
            while nextBoundary + 1 < boundaries.count && boundaries[nextBoundary + 1] <= cursor + count {
                nextBoundary += 1
            }
            if nextBoundary == startBoundary && nextBoundary + 1 < boundaries.count { nextBoundary += 1 }
            let next = boundaries[nextBoundary]
            snapped = snapped || next != cursor + count
            let nonfinal = next < utf16.length
            var endBoundary = nextBoundary
            while nonfinal && endBoundary > startBoundary {
                let last = boundaries[endBoundary - 1]
                guard boundaries[endBoundary] == last + 1 && [0x20, 0x09].contains(utf16.character(at: last)) else { break }
                endBoundary -= 1
            }
            frozen.append((cursor..<boundaries[endBoundary], next))
            startBoundary = nextBoundary
        } while startBoundary < boundaries.count - 1

        let origin = paragraphRange.lowerBound
        func contextualLine(_ range: Range<Int>) -> CTLine {
            CTTypesetterCreateLine(typesetter, CFRange(location: range.lowerBound, length: range.count))
        }
        var remaining = (options.map { candidates(paragraph, $0.style) } ?? [])[...]
        var lines: [LinePlan] = []
        for (range, next) in frozen {
            let cursor = range.lowerBound
            let end = range.upperBound
            let expand = options.map { next < utf16.length || $0.justifyLastLine } ?? false
            let points = expand ? candidatesForLine(&remaining, range) : []
            let naturalBuilt: (line: CTLine, advance: Double)? = range.isEmpty ? nil : {
                let line = makePlainLine(utf16.slice(range), base: base)
                return (line, advance(line))
            }()
            var verifiedBuilt: (line: CTLine, advance: Double)?
            var plan = fitSlice(paragraph, range: range, width: width, candidates: points,
                                measurer: measurer, cache: &cache,
                                natural: naturalBuilt?.advance ?? 0,
                                verify: { decorated in
                                    guard let built = checkedLine(decorated, font: font, fontHasTatweel: fontHasTatweel, base: base) else {
                                        return nil
                                    }
                                    verifiedBuilt = built
                                    return built.advance
                                })
            var built = plan.insertions.isEmpty ? naturalBuilt : verifiedBuilt
            if expand {
                var spacedBuilt: (line: CTLine, advance: Double)?
                if let spaced = expandedGaps(plan, in: paragraph, width: width, measure: { candidate in
                    let line = CTLineCreateWithAttributedString(attributed(candidate.displayText(in: paragraph), base: base))
                    let width = advance(line)
                    spacedBuilt = (line, width)
                    return width
                }) {
                    plan = spaced
                    built = spacedBuilt
                }
            }
            if let (isolated, isolatedAdvance) = built {
                let original = contextualLine(cursor..<next)
                let isolationOverflows = isolatedAdvance > width + 0.001 &&
                    advance(end == next ? original : contextualLine(range)) <= width + 0.001
                if isolationOverflows || !preservesOrder(original, isolated: isolated, plan: plan) {
                    if !snapped { return ParagraphPlan(sourceRange: paragraphRange, lines: [], useNativeLayout: true) }
                    // Letting a frame wrap again would lose the grapheme-safe ranges.
                    let contextual = frozen.map { slice in
                        let range = slice.range
                        let line = range.isEmpty ? nil : contextualLine(range)
                        return LinePlan(sourceRange: (origin + range.lowerBound)..<(origin + range.upperBound),
                                        insertions: [], residualWidth: max(0, width - (line.map(advance) ?? 0)),
                                        gaps: [], contextualLine: line)
                    }
                    return ParagraphPlan(sourceRange: paragraphRange, lines: contextual, useNativeLayout: false)
                }
            }
            lines.append(LinePlan(sourceRange: (origin + cursor)..<(origin + end),
                                  insertions: plan.insertions.map { Insertion(offset: origin + $0.offset, count: $0.count) },
                                  residualWidth: plan.residualWidth,
                                  gaps: plan.gaps.map { WordGap(range: (origin + $0.range.lowerBound)..<(origin + $0.range.upperBound),
                                                               extraAdvance: $0.extraAdvance) }))
        }
        return ParagraphPlan(sourceRange: paragraphRange, lines: lines, useNativeLayout: false)
    }
}
