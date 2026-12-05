import CoreText
import Foundation

public struct LineMeasurer {
    public let lineAdvance: (String) -> Double?
    public let wordAdvance: (String) -> Double?

    public init(lineAdvance: @escaping (String) -> Double?, wordAdvance: @escaping (String) -> Double?) {
        self.lineAdvance = lineAdvance
        self.wordAdvance = wordAdvance
    }
}

public struct Insertion: Equatable {
    public let offset: Int
    public let count: Int
}

public struct WordGap {
    public let range: Range<Int>
    public let extraAdvance: Double
}

public struct DisplayText {
    public let text: String
    public let gaps: [WordGap]
}

public struct LinePlan {
    public let sourceRange: Range<Int>
    public let insertions: [Insertion]
    public let residualWidth: Double
    public let gaps: [WordGap]
    var contextualLine: CTLine? = nil

    public func displayText(in source: String) -> DisplayText {
        let source = source as NSString
        var parts: [String] = []
        var start = sourceRange.lowerBound
        for insertion in insertions {
            parts.append(source.slice(start..<insertion.offset))
            parts.append(String(repeating: "ـ", count: insertion.count))
            start = insertion.offset
        }
        parts.append(source.slice(start..<sourceRange.upperBound))
        func translated(_ offset: Int) -> Int {
            offset - sourceRange.lowerBound + insertions.prefix { $0.offset <= offset }.reduce(0) { $0 + $1.count }
        }
        return DisplayText(text: parts.joined(), gaps: gaps.map {
            WordGap(range: translated($0.range.lowerBound)..<translated($0.range.upperBound),
                    extraAdvance: $0.extraAdvance)
        })
    }
}

extension NSString {
    func slice(_ range: Range<Int>) -> String {
        substring(with: NSRange(location: range.lowerBound, length: range.count))
    }
}

struct Candidate {
    let point: Point
    let token: Range<Int>
}

// ECMAScript whitespace, not the platform's whitespace class.
let nonWhitespace = #"[^\u0009-\u000D\u0020\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF]"#
private let tokens = try! NSRegularExpression(pattern: nonWhitespace + "+")

func candidates(_ text: String, _ style: Style) -> [Candidate] {
    let ranges = tokens.matches(in: text, range: NSRange(location: 0, length: text.utf16.count))
        .map { $0.range.location..<NSMaxRange($0.range) }
    var i = 0
    return kashidaPoints(text, style).compactMap { point in
        while i < ranges.count && ranges[i].upperBound <= point.offset { i += 1 }
        guard i < ranges.count, ranges[i].lowerBound < point.offset else { return nil }
        return Candidate(point: point, token: ranges[i])
    }
}

func candidatesForLine(_ remaining: inout ArraySlice<Candidate>, _ range: Range<Int>) -> [Candidate] {
    let prefix = remaining.prefix { $0.point.offset < range.upperBound }
    remaining = remaining.dropFirst(prefix.count)
    return prefix.filter { $0.token.lowerBound >= range.lowerBound && $0.token.upperBound <= range.upperBound }
}

func allocate(_ points: [Point], natural: Double, target: Double,
              advance: (Point, Int) -> Double?) -> [Insertion] {
    let limit = target - 0.5
    if points.isEmpty || natural >= limit { return [] }
    var active: [(point: Point, width: Double?)] = points.sorted {
        $0.priority == $1.priority ? $0.offset > $1.offset : $0.priority > $1.priority
    }.map { ($0, nil) }
    var width = natural
    var counts: [Int: Int] = [:]
    for round in 1...6 {
        var next: [(point: Point, width: Double?)] = []
        for entry in active {
            guard let before = entry.width ?? advance(entry.point, round - 1),
                  let after = advance(entry.point, round) else { continue }
            let added = after - before
            if added > 0 && width + added <= limit {
                width += added
                counts[entry.point.offset] = round
                next.append((entry.point, after))
                if width >= limit { break }
            }
        }
        if next.isEmpty || width >= limit { break }
        active = next
    }
    return counts.keys.sorted().map { Insertion(offset: $0, count: counts[$0]!) }
}

func fitSlice(_ text: String, range: Range<Int>, width: Double, candidates: [Candidate],
              measurer: LineMeasurer, cache: inout [[UInt16]: Double?],
              natural: Double? = nil,
              verify: ((String) -> Double?)? = nil) -> LinePlan {
    let source = text as NSString
    let naturalAdvance: Double
    if let provided = natural {
        guard provided.isFinite else {
            return LinePlan(sourceRange: range, insertions: [], residualWidth: 0, gaps: [])
        }
        naturalAdvance = provided
    } else {
        guard let measured = measurer.lineAdvance(source.slice(range)), measured.isFinite else {
            return LinePlan(sourceRange: range, insertions: [], residualWidth: 0, gaps: [])
        }
        naturalAdvance = measured
    }
    let unchanged = LinePlan(sourceRange: range, insertions: [], residualWidth: max(0, width - naturalAdvance), gaps: [])
    if candidates.isEmpty || naturalAdvance >= width - 0.5 { return unchanged }

    var words: [Int: (String, String)] = [:]
    let points = candidates.map { candidate in
        let token = candidate.token
        let point = candidate.point
        words[point.offset] = (source.slice(token.lowerBound..<point.offset), source.slice(point.offset..<token.upperBound))
        return point
    }
    let insertions = allocate(points, natural: naturalAdvance, target: width) { point, count in
        let (before, after) = words[point.offset]!
        let variant = before + String(repeating: "ـ", count: count) + after
        let key = Array(variant.utf16)
        if let cached = cache[key] { return cached }
        let advance = measurer.wordAdvance(variant)
        cache.updateValue(advance, forKey: key)
        return advance
    }
    if insertions.isEmpty { return unchanged }

    let proposed = LinePlan(sourceRange: range, insertions: insertions, residualWidth: 0, gaps: [])
    guard let verified = (verify ?? measurer.lineAdvance)(proposed.displayText(in: text).text),
          verified > naturalAdvance && verified <= width else { return unchanged }
    return LinePlan(sourceRange: range, insertions: insertions, residualWidth: width - verified, gaps: [])
}

public func fitLine(text: String, width: Double, measurer: LineMeasurer, style: Style = .simple) -> LinePlan {
    var cache: [[UInt16]: Double?] = [:]
    return fitSlice(text, range: 0..<text.utf16.count, width: width, candidates: candidates(text, style),
                    measurer: measurer, cache: &cache)
}
