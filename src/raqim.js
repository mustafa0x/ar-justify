// Ported from Raqim Kashida 0.2.5 by Khaled Hosny.
import { joiningGroups, joiningRanges } from "./arabic-shaping.js";

const NON_JOINING = 0;
const RIGHT_JOINING = 1;
const LEFT_JOINING = 2;
const DUAL_JOINING = 3;
const JOIN_CAUSING = 4;
const TRANSPARENT = 5;
const TATWEEL = "ـ";
const segmenter =
  typeof Intl.Segmenter === "function"
    ? new Intl.Segmenter("ar", { granularity: "grapheme" })
    : null;

const SIMPLE_PATTERNS = `
3 * .
4 {@Waw @Ain @Qaf @Feh} .
5 @Beh {@Reh @Yeh @Yeh_Barree} .
6 {@Alef @Tah @Lam @Kaf @Gaf} .
7 {@Heh @Dal} .
{@Seen @Sad} 8 *
@Tatweel 9
@Lam ! @Alef
`;

const NASKH_PATTERNS = `
[:4:] @Beh 9\\6 @Tah
[:4:] @Beh 6\\3 {@Alef @Meem @Noon @Heh}
[:4:] @Beh 3\\0 {@Hah @Dal @Reh @Lam}
[:4:] @Hah 9\\6 @Tah
[:4:] @Hah 3\\0 {@Alef @Hah @Dal @Reh @Ain @Kaf @Lam @Meem @Noon @Heh @Waw}
[:4:] @Ain 9\\6 @Tah
[:4:] @Ain 3\\0 {@Alef @Hah @Dal @Reh @Ain @Lam @Meem @Noon @Heh}
[:4:] {@Seen @Sad @Tah} 6\\3 {@Alef @Beh @Reh @Seen @Sad @Tah @Kaf @Lam @Noon}
[:4:] {@Seen @Sad @Tah} 3\\0 {@Hah @Dal @Ain @Feh @Qaf @Meem @Heh @Waw}
[:4:] @Feh 9\\6 @Tah
[:4:] @Feh 6\\3 @Alef
[:4:] @Feh 3\\0 {@Hah @Dal @Reh @Ain @Lam @Meem @Waw}
[:4:] @Meem 6\\3 {@Tah @Dal @Reh}
[:4:] @Meem 3\\0 {@Alef @Hah @Ain @Kaf @Lam @Meem @Noon @Heh @Waw}
[:4:] @Heh 6\\3 @Beh
[:4:] @Heh 3\\0 {@Alef @Seen @Reh @Dal @Lam @Heh}
* 9 @Heh .
! {@Hah @Sad @Ain @Waw}
! {@Feh @Qaf @Yeh @Yeh_Barree} .
{@Kaf @Lam} !
. @Beh 2 @Beh {@Beh @Seen}
. @Beh 6 @Beh {@Noon @Reh} .
. @Beh ! @Beh @Beh {@Reh @Noon} .
`;

const NASTALIQ_PATTERNS = `
use arabic-naskh
* 6\\3 @Heh .
@Seen 9
{@Kaf @Lam} !
. @Beh !
! {@Ain @Feh @Qaf @Tah @Hah @Sad @Waw}
! @Heh *
! {@Yeh @Yeh_Barree} .
`;

const patternTexts = new Map([
  ["simple", SIMPLE_PATTERNS],
  ["naskh", NASKH_PATTERNS],
  ["nastaliq", NASTALIQ_PATTERNS],
]);
const patternSets = new Map();
const FORMS = ["isolated", "initial", "medial", "final"];
const FAST_CODE_LIMIT = 0x0900;
const fastType = new Uint8Array(FAST_CODE_LIMIT);
const fastGroup = new Uint8Array(FAST_CODE_LIMIT);
for (const [start, end, type, group] of joiningRanges) {
  if (start >= FAST_CODE_LIMIT) break;
  const limit = Math.min(end, FAST_CODE_LIMIT - 1);
  for (let codePoint = start; codePoint <= limit; codePoint++) {
    fastType[codePoint] = type;
    fastGroup[codePoint] = group;
  }
}
const GROUP_COUNT = Math.max(...joiningGroups.values()) + 1;

function joiningTypeGroup(codePoint) {
  if (codePoint < FAST_CODE_LIMIT) {
    return (fastGroup[codePoint] << 3) | fastType[codePoint];
  }
  let low = 0;
  let high = joiningRanges.length - 1;

  while (low <= high) {
    const middle = (low + high) >> 1;
    const range = joiningRanges[middle];
    if (codePoint < range[0]) high = middle - 1;
    else if (codePoint > range[1]) low = middle + 1;
    else return (range[3] << 3) | range[2];
  }

  return 0;
}

function joiningInfo(character) {
  const packed = joiningTypeGroup(character.codePointAt(0));
  return { type: packed & 7, group: packed >> 3 };
}

function isJoiningType(type) {
  return type >= RIGHT_JOINING && type <= JOIN_CAUSING;
}

function splitGraphemes(text) {
  if (!segmenter) return [];
  const graphemes = [];
  for (const { segment, index } of segmenter.segment(text)) {
    const base = segment.codePointAt(0);
    const packed = joiningTypeGroup(base);
    let type = packed & 7;
    const group = packed >> 3;
    let isMarkSeat = false;
    const baseLength = base > 0xffff ? 2 : 1;

    if (segment.length > baseLength) {
      let tailMask = 0;
      for (let offset = baseLength; offset < segment.length; ) {
        const codePoint = segment.codePointAt(offset);
        tailMask |= 1 << (joiningTypeGroup(codePoint) & 7);
        offset += codePoint > 0xffff ? 2 : 1;
      }
      if (tailMask & (1 << NON_JOINING)) {
        if (type === DUAL_JOINING || type === JOIN_CAUSING) type = RIGHT_JOINING;
        else if (type === LEFT_JOINING || type === TRANSPARENT) type = NON_JOINING;
      } else if (type === DUAL_JOINING && tailMask & (1 << JOIN_CAUSING)) {
        type = JOIN_CAUSING;
      }
      isMarkSeat = base === 0x0640 && Boolean(tailMask & (1 << TRANSPARENT));
    }

    graphemes.push({
      base,
      end: index + segment.length,
      form: "isolated",
      group,
      isMarkSeat,
      key: group * 4,
      type,
    });
  }

  for (let index = 0; index < graphemes.length; index++) {
    const grapheme = graphemes[index];
    const type = grapheme.type;
    if (!isJoiningType(type)) continue;
    const prevType = index > 0 ? graphemes[index - 1].type : NON_JOINING;
    const nextType =
      index + 1 < graphemes.length ? graphemes[index + 1].type : NON_JOINING;
    const right =
      type !== LEFT_JOINING &&
      isJoiningType(prevType) &&
      prevType !== RIGHT_JOINING;
    const left =
      type !== RIGHT_JOINING &&
      isJoiningType(nextType) &&
      nextType !== LEFT_JOINING;
    const formIndex = right ? (left ? 2 : 3) : left ? 1 : 0;
    grapheme.form = FORMS[formIndex];
    grapheme.key = grapheme.group * 4 + formIndex;
  }
  return graphemes;
}

function joinsLeft(graphemes, index) {
  const current = graphemes[index];
  const next = graphemes[index + 1];
  return Boolean(
    isJoiningType(current.type) &&
      current.type !== RIGHT_JOINING &&
      next &&
      isJoiningType(next.type) &&
      next.type !== LEFT_JOINING,
  );
}

function joinsRight(graphemes, index) {
  const current = graphemes[index];
  const previous = graphemes[index - 1];
  return Boolean(
    isJoiningType(current.type) &&
      current.type !== LEFT_JOINING &&
      previous &&
      isJoiningType(previous.type) &&
      previous.type !== RIGHT_JOINING,
  );
}

function formOf(graphemes, index) {
  const right = joinsRight(graphemes, index);
  const left = joinsLeft(graphemes, index);
  if (right && left) return "medial";
  if (right) return "final";
  if (left) return "initial";
  return "isolated";
}

function joinedRuns(graphemes) {
  const runs = [];
  let current = [];

  for (let index = 0; index < graphemes.length; index++) {
    const grapheme = graphemes[index];
    if (grapheme.type === TRANSPARENT || grapheme.isMarkSeat) continue;
    if (!isJoiningType(grapheme.type)) {
      if (current.length) runs.push(current);
      current = [];
      continue;
    }

    const previous = graphemes[current.at(-1)];
    if (
      previous &&
      (previous.type === RIGHT_JOINING || grapheme.type === LEFT_JOINING)
    ) {
      runs.push(current);
      current = [];
    }
    current.push(index);
  }

  if (current.length) runs.push(current);
  return runs;
}

const rasmClasses = [
  [["Beh", "Noon", "African_Noon", "Nya", "Yeh", "Farsi_Yeh"], ["initial", "medial"]],
  [["Feh", "African_Feh", "Qaf", "African_Qaf"], ["initial", "medial"]],
  [["Feh", "African_Feh"], ["final", "isolated"]],
  [["Qaf", "African_Qaf"], ["final", "isolated"]],
  [["Heh", "Heh_Goal", "Teh_Marbuta", "Teh_Marbuta_Goal"], ["final", "isolated"]],
  [["Noon", "African_Noon", "Nya"], ["final", "isolated"]],
  [["Yeh", "Farsi_Yeh", "Yeh_With_Tail"], ["final", "isolated"]],
  [["Yeh_Barree", "Burushaski_Yeh_Barree"], ["final", "isolated"]],
  [["Kaf", "Gaf"], ["initial", "medial"]],
].map(([groups, forms]) => [groups.map((name) => joiningGroups.get(name)), forms]);

function rasmMatches(tokenGroup, graphemeGroup, form) {
  for (const [groups, forms] of rasmClasses) {
    if (!forms.includes(form) || !groups.includes(tokenGroup)) continue;
    return groups[0] === tokenGroup && groups.includes(graphemeGroup);
  }
  return tokenGroup === graphemeGroup;
}

function groupToken(reference) {
  const kind = reference[0] === "@" ? "group" : "exact";
  const name = reference.slice(1);
  if (name === "Tatweel") return { kind: "literal", value: TATWEEL.codePointAt(0) };
  const group = joiningGroups.get(name);
  if (!group) throw new SyntaxError(`Unknown Unicode Joining_Group name “${reference}”`);
  return { kind, group };
}

function setToken(body, negate) {
  if (!body.trim()) throw new SyntaxError("Empty group set");
  const members = [];
  for (const part of body.trim().split(/\s+/u)) {
    if (part.startsWith("@") || part.startsWith("=")) members.push(groupToken(part));
    else {
      for (const character of part) {
        if (!isJoiningType(joiningInfo(character).type)) {
          throw new SyntaxError(`Stray character ${JSON.stringify(character)}`);
        }
        members.push({ kind: "literal", value: character.codePointAt(0) });
      }
    }
  }
  return { kind: negate ? "not-set" : "set", members };
}

function parseGuard(characters, state) {
  const start = ++state.position;
  while (characters[state.position] && characters[state.position] !== "]") {
    state.position++;
  }
  if (characters[state.position] !== "]") throw new SyntaxError("Unterminated length guard");
  const body = characters.slice(start, state.position++).join("").trim();
  const bound = (value) => {
    if (!/^\d+$/u.test(value)) throw new SyntaxError(`Invalid length guard “[${body}]”`);
    return Number(value);
  };

  let guard;
  if (body.startsWith(":") && body.endsWith(":")) {
    guard = { kind: "open", value: bound(body.slice(1, -1)) };
  } else if (body.endsWith(":")) {
    guard = { kind: "min", value: bound(body.slice(0, -1)) };
  } else if (body.includes(":")) {
    const [low, high, ...extra] = body.split(":");
    if (extra.length) throw new SyntaxError(`Invalid length guard “[${body}]”`);
    guard = { kind: "range", low: bound(low), high: bound(high) };
  } else {
    guard = { kind: "exact", value: bound(body) };
  }

  const valid = guard.kind === "range"
    ? guard.low >= 2 && guard.low <= guard.high
    : guard.value >= 2;
  if (!valid) throw new SyntaxError(`Invalid length guard “[${body}]”`);
  return guard;
}

function parsePattern(line) {
  const characters = [...line];
  const state = { position: 0 };
  const guard = characters[0] === "[" ? parseGuard(characters, state) : null;
  const tokens = [];
  const weights = [];
  let leadingBoundary = false;
  let trailingBoundary = false;

  const setWeight = (weight) => {
    if (weights[tokens.length]) throw new SyntaxError("Conflicting weights at one connection");
    weights[tokens.length] = weight;
  };

  while (state.position < characters.length) {
    while ([" ", "\t"].includes(characters[state.position])) state.position++;
    if (state.position >= characters.length) break;
    const character = characters[state.position];

    if (character === ".") {
      state.position++;
      if (!tokens.length) leadingBoundary = true;
      else trailingBoundary = true;
      continue;
    }
    if (trailingBoundary) throw new SyntaxError("Token after a trailing boundary");
    if (/\d/u.test(character)) {
      state.position++;
      const base = Number(character);
      let minimum = base;
      if (characters[state.position] === "\\") {
        state.position++;
        if (!/\d/u.test(characters[state.position] || "")) {
          throw new SyntaxError("Expected a digit after backslash");
        }
        minimum = Number(characters[state.position++]);
        if (minimum > base) throw new SyntaxError("Priority must not increase");
      }
      setWeight({ base, minimum });
      continue;
    }
    if (character === "!") {
      state.position++;
      setWeight({ suppress: true });
      continue;
    }
    if (character === "\\") throw new SyntaxError("Backslash must follow a priority digit");
    if (character === "*") {
      state.position++;
      tokens.push({ kind: "any" });
      continue;
    }

    let negate = false;
    if (character === "^") {
      negate = true;
      state.position++;
      if (!["{", "@", "="].includes(characters[state.position])) {
        throw new SyntaxError("Caret must be followed by a set or group");
      }
    }
    if (characters[state.position] === "{") {
      const start = ++state.position;
      while (characters[state.position] && characters[state.position] !== "}") {
        state.position++;
      }
      if (characters[state.position] !== "}") throw new SyntaxError("Unterminated group set");
      tokens.push(setToken(characters.slice(start, state.position++).join(""), negate));
      continue;
    }
    if (["@", "="].includes(characters[state.position])) {
      const start = state.position++;
      while (/[A-Za-z_]/u.test(characters[state.position] || "")) state.position++;
      if (state.position === start + 1) throw new SyntaxError("Empty group name");
      const token = groupToken(characters.slice(start, state.position).join(""));
      tokens.push(negate ? { kind: "not-set", members: [token] } : token);
      continue;
    }

    const literal = characters[state.position++];
    if (!isJoiningType(joiningInfo(literal).type)) {
      throw new SyntaxError(`Stray character ${JSON.stringify(literal)}`);
    }
    tokens.push({ kind: "literal", value: literal.codePointAt(0) });
  }

  if (!tokens.length) throw new SyntaxError("Pattern has no letters");
  if ((leadingBoundary && weights[0]) || (trailingBoundary && weights[tokens.length])) {
    throw new SyntaxError("Weight outside the run at a boundary");
  }
  weights.length = tokens.length + 1;
  const compiledTokens = tokens.map(compileToken);
  const weightEntries = [];
  for (let gap = 0; gap <= tokens.length; gap++) {
    if (weights[gap]) weightEntries.push([gap, weights[gap]]);
  }
  return {
    compiledTokens,
    floor: guardFloor(guard),
    guard,
    leadingBoundary,
    tokens,
    trailingBoundary,
    weightEntries,
    weights,
  };
}

function fillCompiledToken(token, table, literals) {
  if (token.kind === "literal") {
    literals.add(token.value);
  } else if (token.kind === "exact") {
    for (let form = 0; form < 4; form++) table[token.group * 4 + form] = 1;
  } else if (token.kind === "group") {
    for (let group = 0; group < GROUP_COUNT; group++) {
      for (let form = 0; form < 4; form++) {
        if (rasmMatches(token.group, group, FORMS[form])) {
          table[group * 4 + form] = 1;
        }
      }
    }
  } else if (token.kind === "set" || token.kind === "not-set") {
    for (const member of token.members) fillCompiledToken(member, table, literals);
  }
}

function compileToken(token) {
  if (token.kind === "any") return { any: true };
  const table = new Uint8Array(GROUP_COUNT * 4);
  const literals = new Set();
  fillCompiledToken(token, table, literals);
  return {
    any: false,
    hasLiterals: literals.size > 0,
    literals,
    negate: token.kind === "not-set",
    table,
  };
}

export function compilePatternText(text) {
  const patterns = [];
  for (const [index, raw] of text.split("\n").entries()) {
    const line = raw.replace(/#.*$/u, "").trim();
    if (!line) continue;
    if (/^use[ \t]/u.test(line)) {
      const name = line.slice(3).trim().replace(/^arabic-/u, "");
      const imported = builtinPatternSet(name);
      if (!imported) throw new SyntaxError(`line ${index + 1}: Unknown pattern set “${name}”`);
      patterns.push(...imported);
      continue;
    }
    try {
      patterns.push(parsePattern(line));
    } catch (error) {
      throw new SyntaxError(`line ${index + 1}: ${error.message}`);
    }
  }
  return patterns;
}

export function builtinPatternSet(name) {
  name = name.replace(/^arabic-/u, "");
  if (!patternTexts.has(name)) return undefined;
  if (!patternSets.has(name)) patternSets.set(name, compilePatternText(patternTexts.get(name)));
  return patternSets.get(name);
}

function guardMatches(guard, length) {
  if (!guard || guard.kind === "open") return true;
  if (guard.kind === "exact") return length === guard.value;
  if (guard.kind === "min") return length >= guard.value;
  return length >= guard.low && length <= guard.high;
}

function guardFloor(guard) {
  if (!guard) return 2;
  return guard.kind === "range" ? guard.low : guard.value;
}

function resolveRun(graphemes, run, patterns) {
  const runLength = run.length;
  if (runLength < 2) return [];
  const priorities = new Int8Array(runLength - 1).fill(-1);
  const lastType = graphemes[run[runLength - 1]].type;

  for (let p = 0; p < patterns.length; p++) {
    const pattern = patterns[p];
    const tokenCount = pattern.compiledTokens.length;
    if (tokenCount > runLength || !guardMatches(pattern.guard, runLength)) continue;
    if (pattern.trailingBoundary && lastType === JOIN_CAUSING) continue;
    const startMin = pattern.trailingBoundary ? runLength - tokenCount : 0;
    const startMax = pattern.leadingBoundary ? 0 : runLength - tokenCount;
    if (startMin > startMax) continue;

    const compiledTokens = pattern.compiledTokens;
    const weightEntries = pattern.weightEntries;
    const distance = Math.abs(runLength - pattern.floor);

    for (let start = startMin; start <= startMax; start++) {
      let matched = true;
      for (let index = 0; index < tokenCount; index++) {
        const token = compiledTokens[index];
        if (token.any) continue;
        const grapheme = graphemes[run[start + index]];
        let ok =
          token.table[grapheme.key] === 1 ||
          (token.hasLiterals && token.literals.has(grapheme.base));
        if (token.negate) ok = !ok;
        if (!ok) {
          matched = false;
          break;
        }
      }
      if (!matched) continue;

      for (let w = 0; w < weightEntries.length; w++) {
        const [gap, weight] = weightEntries[w];
        const point = start + gap - 1;
        if (point < 0 || point > runLength - 2) continue;
        priorities[point] = weight.suppress
          ? -1
          : Math.max(weight.minimum, weight.base - distance);
      }
    }
  }

  const points = [];
  for (let point = 0; point < runLength - 1; point++) {
    const priority = priorities[point];
    if (priority < 0) continue;
    let index = run[point];
    while (graphemes[index + 1]?.isMarkSeat) index++;
    points.push({ offset: graphemes[index].end, priority });
  }
  return points;
}

export function findKashidaPoints(text, patterns) {
  const graphemes = splitGraphemes(text);
  return joinedRuns(graphemes).flatMap((run) => resolveRun(graphemes, run, patterns));
}

export const patternSetNames = [...patternTexts.keys()];
export { formOf, joinedRuns, joiningInfo, rasmMatches, splitGraphemes };
