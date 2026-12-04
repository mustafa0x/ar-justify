public enum Style: Int {
    case simple, naskh, nastaliq
}

struct Point: Equatable, Decodable {
    let offset: Int
    let priority: Int
}

struct Rule {
    let minLength: Int
    let maxLength: Int
    let floor: Int
    let edges: Int
    let tokens: [[Int]]
    let weights: [Int]

    init(_ minLength: Int, _ maxLength: Int, _ floor: Int, _ edges: Int, _ tokens: [[Int]], _ weights: [Int]) {
        self.minLength = minLength
        self.maxLength = maxLength
        self.floor = floor
        self.edges = edges
        self.tokens = tokens
        self.weights = weights
    }
}

private struct Grapheme {
    let base: Int
    let end: Int
    let group: Int
    let markSeat: Bool
    let type: Int
    var form = 0
    var joins: Bool { (1...4).contains(type) }
}

private func joiningInfo(_ scalar: Unicode.Scalar) -> (type: Int, group: Int) {
    let code = Int(scalar.value)
    var low = 0
    var high = joiningRanges.count / 4
    while low < high {
        let mid = (low + high) / 2
        let i = mid * 4
        if code < joiningRanges[i] { high = mid }
        else if code > joiningRanges[i + 1] { low = mid + 1 }
        else { return (joiningRanges[i + 2], joiningRanges[i + 3]) }
    }
    return (0, 0)
}

func kashidaPoints(_ text: String, _ style: Style) -> [Point] {
    var end = 0
    var graphemes = text.map { character -> Grapheme in
        end += character.utf16.count
        let scalars = character.unicodeScalars
        let base = scalars.first!
        let info = joiningInfo(base)
        let tail = scalars.dropFirst().map { joiningInfo($0).type }
        var type = info.type
        if tail.contains(0) {
            if type == 3 || type == 4 { type = 1 }
            else if type == 2 || type == 5 { type = 0 }
        } else if type == 3 && tail.contains(4) {
            type = 4
        }
        return Grapheme(base: Int(base.value), end: end, group: info.group,
                        markSeat: base.value == 0x640 && tail.contains(5), type: type)
    }

    for i in graphemes.indices where graphemes[i].joins {
        let type = graphemes[i].type
        let right = i > 0 && type != 2 && graphemes[i - 1].joins && graphemes[i - 1].type != 1
        let left = i + 1 < graphemes.count && type != 1 && graphemes[i + 1].joins && graphemes[i + 1].type != 2
        graphemes[i].form = right ? (left ? 2 : 3) : (left ? 1 : 0)
    }

    var points: [Point] = []
    var run: [Int] = []
    func flush() {
        if run.count >= 2 {
            points += resolveRun(graphemes, run, builtins[style.rawValue])
        }
        run.removeAll(keepingCapacity: true)
    }
    for (i, grapheme) in graphemes.enumerated() {
        if grapheme.type == 5 || grapheme.markSeat { continue }
        if !grapheme.joins {
            flush()
        } else {
            if let previous = run.last, graphemes[previous].type == 1 || grapheme.type == 2 { flush() }
            run.append(i)
        }
    }
    flush()
    return points
}

private func resolveRun(_ graphemes: [Grapheme], _ run: [Int], _ rules: [Rule]) -> [Point] {
    var priorities = [Int](repeating: -1, count: run.count - 1)
    for rule in rules where (rule.minLength...rule.maxLength).contains(run.count) {
        let lastStart = run.count - rule.tokens.count
        if lastStart < 0 { continue }
        for start in 0...lastStart {
            if rule.edges & 1 != 0 && start != 0 { continue }
            if rule.edges & 2 != 0 && (start != lastStart || graphemes[run.last!].type == 4) { continue }
            let matches = rule.tokens.enumerated().allSatisfy { i, token in
                let g = graphemes[run[start + i]]
                return token.isEmpty || token.contains(-g.base) || token.contains(g.group * 4 + g.form)
            }
            if !matches { continue }
            for i in stride(from: 0, to: rule.weights.count, by: 3) {
                let point = start + rule.weights[i] - 1
                if priorities.indices.contains(point) {
                    priorities[point] = max(rule.weights[i + 2], rule.weights[i + 1] - abs(run.count - rule.floor))
                }
            }
        }
    }
    return priorities.enumerated().compactMap { point, priority in
        guard priority >= 0 else { return nil }
        var i = run[point]
        while i + 1 < graphemes.count && graphemes[i + 1].markSeat { i += 1 }
        return Point(offset: graphemes[i].end, priority: priority)
    }
}
