import {
  allocateRound,
  MAX_TATWEELS_PER_POINT,
  sortCandidates,
} from "./allocate.js";
import { builtinPatternSet, findKashidaPoints } from "./raqim.js";

const CACHE_LIMIT = 16384;
const caches = new WeakMap();
const ranges = new WeakMap();
const STYLE_PROPERTIES = [
  "direction",
  "font",
  "fontFeatureSettings",
  "fontKerning",
  "fontOpticalSizing",
  "fontVariationSettings",
  "letterSpacing",
  "textRendering",
  "wordSpacing",
];

function contentWidth(element, styles = getComputedStyle(element)) {
  return (
    element.clientWidth -
    parseFloat(styles.paddingLeft) -
    parseFloat(styles.paddingRight)
  );
}

function contentEdges(element, styles) {
  const bounds = element.getBoundingClientRect();
  const clientLeft = bounds.left + element.clientLeft;
  return {
    left: clientLeft + parseFloat(styles.paddingLeft),
    right: clientLeft + element.clientWidth - parseFloat(styles.paddingRight),
  };
}

function typographyKey(styles) {
  return STYLE_PROPERTIES.map((property) => styles[property]).join("\0");
}

function getCache(document) {
  let cache = caches.get(document);
  if (cache) return cache;

  cache = new Map();
  caches.set(document, cache);
  document.fonts?.addEventListener?.("loadingdone", () => cache.clear());
  document.fonts?.addEventListener?.("loadingerror", () => cache.clear());
  return cache;
}

function measureTexts(element, styles, texts, results = new Map()) {
  const unique = [...new Set(texts)];
  if (!unique.length) return results;

  const document = element.ownerDocument;
  const lang = element.closest("[lang]")?.lang || "";
  const prefix = `${lang}\0${typographyKey(styles)}\0`;
  const cache = getCache(document);
  const missing = [];

  for (const text of unique) {
    const cached = cache.get(prefix + text);
    if (cached === undefined) missing.push(text);
    else results.set(text, cached);
  }

  if (missing.length) {
    const tester = document.createElement("span");
    tester.lang = lang;
    Object.assign(tester.style, {
      all: "initial",
      contain: "layout style paint",
      direction: styles.direction,
      display: "block",
      font: styles.font,
      fontFeatureSettings: styles.fontFeatureSettings,
      fontKerning: styles.fontKerning,
      fontOpticalSizing: styles.fontOpticalSizing,
      fontVariationSettings: styles.fontVariationSettings,
      left: "-100000px",
      letterSpacing: styles.letterSpacing,
      position: "fixed",
      textRendering: styles.textRendering,
      visibility: "hidden",
      whiteSpace: "nowrap",
      wordSpacing: styles.wordSpacing,
    });

    const samples = missing.map((text) => {
      const sample = document.createElement("span");
      sample.textContent = text;
      sample.style.display = "block";
      sample.style.width = "max-content";
      tester.append(sample);
      return sample;
    });

    document.body.append(tester);
    missing.forEach((text, index) => {
      const width = samples[index].getBoundingClientRect().width;
      results.set(text, width);
      cache.set(prefix + text, width);
    });
    tester.remove();

    if (cache.size > CACHE_LIMIT) {
      let excess = cache.size - CACHE_LIMIT;
      for (const key of cache.keys()) {
        cache.delete(key);
        if (--excess === 0) break;
      }
    }
  }

  return results;
}

const MARKER = "data-ar-justify-kashida";
const TATWEEL = "ـ";
const TATWEELS = Array.from(
  { length: MAX_TATWEELS_PER_POINT + 1 },
  (_, count) => TATWEEL.repeat(count),
);
const controllers = new WeakMap();

function getTokens(text) {
  return [...text.matchAll(/\S+/gu)].map((match) => ({
    start: match.index,
    end: match.index + match[0].length,
  }));
}

function candidateVariant(candidate, count) {
  let variant = candidate.variants[count];
  if (variant === undefined) {
    variant = candidate.prefix + TATWEELS[count] + candidate.suffix;
    candidate.variants[count] = variant;
  }
  return variant;
}

function allocateLines(element, styles, items) {
  let activeItems = [];
  for (const item of items) {
    if (!item.candidates.length || item.width >= item.widthLimit - 0.5) continue;
    activeItems.push({
      active: sortCandidates(item.candidates),
      counts: item.counts,
      width: item.width,
      widthLimit: item.widthLimit,
    });
  }
  if (!activeItems.length) return;

  const widths = new Map();
  for (let round = 1; round <= MAX_TATWEELS_PER_POINT && activeItems.length; round++) {
    const toMeasure = [];
    for (const item of activeItems) {
      for (const candidate of item.active) {
        if (round === 1) {
          toMeasure.push(candidateVariant(candidate, 0), candidateVariant(candidate, 1));
        } else {
          toMeasure.push(candidateVariant(candidate, round));
        }
      }
    }
    measureTexts(element, styles, toMeasure, widths);

    const nextItems = [];
    for (const item of activeItems) {
      const result = allocateRound(
        item.active,
        widths,
        item.width,
        item.widthLimit,
        round,
        item.counts,
      );
      if (result.active.length && result.width < item.widthLimit - 0.5) {
        item.active = result.active;
        item.width = result.width;
        nextItems.push(item);
      }
    }
    activeItems = nextItems;
  }
}

function analyze(text, style) {
  const tokens = getTokens(text);
  const candidates = [];
  let tokenIndex = 0;

  for (const point of findKashidaPoints(text, builtinPatternSet(style))) {
    while (tokens[tokenIndex]?.end <= point.offset) tokenIndex++;
    const token = tokens[tokenIndex];
    if (!token || point.offset <= token.start || point.offset >= token.end) {
      continue;
    }

    const word = text.slice(token.start, token.end);
    const relativeOffset = point.offset - token.start;
    const prefix = word.slice(0, relativeOffset);
    const suffix = word.slice(relativeOffset);
    candidates.push({
      ...point,
      tokenIndex,
      prefix,
      suffix,
      variants: [word, prefix + TATWEELS[1] + suffix],
    });
  }

  return { candidates, tokens };
}

function textNodeSpans(element) {
  const walker = element.ownerDocument.createTreeWalker(
    element,
    NodeFilter.SHOW_TEXT,
  );
  const spans = [];
  let offset = 0;
  let node;

  while ((node = walker.nextNode())) {
    spans.push({ node, start: offset, end: offset + node.data.length });
    offset += node.data.length;
  }

  return spans;
}

function pointAt(spans, offset, startPoint) {
  let low = 0;
  let high = spans.length;

  while (low < high) {
    const middle = (low + high) >> 1;
    const end = spans[middle].end;
    if (startPoint ? end > offset : end >= offset) high = middle;
    else low = middle + 1;
  }

  const span = spans[low];
  if (
    span &&
    (startPoint
      ? span.start <= offset && offset < span.end
      : span.start < offset && offset <= span.end)
  ) {
    return [span.node, offset - span.start];
  }

  const last = spans.at(-1);
  if (!last) throw new Error("Cannot measure an element without text");
  return [last.node, last.node.data.length];
}

function groupRects(rects) {
  const lines = [];

  for (const rect of rects) {
    if (!rect.width || !rect.height) continue;
    const line = lines.at(-1);
    if (!line || Math.abs(line.top - rect.top) >= 1) {
      lines.push({
        top: rect.top,
        left: rect.left,
        right: rect.right,
        candidates: [],
      });
    } else {
      line.left = Math.min(line.left, rect.left);
      line.right = Math.max(line.right, rect.right);
    }
  }

  return lines;
}

function findLine(lines, top) {
  let low = 0;
  let high = lines.length - 1;

  while (low <= high) {
    const middle = (low + high) >> 1;
    const difference = top - lines[middle].top;
    if (Math.abs(difference) < 1) return middle;
    if (difference < 0) high = middle - 1;
    else low = middle + 1;
  }

  return -1;
}

function withRange(document, callback) {
  let range = ranges.get(document);
  if (!range) {
    range = document.createRange();
    ranges.set(document, range);
  }
  try {
    return callback(range);
  } finally {
    range.setStart(document, 0);
    range.collapse(true);
  }
}

// Markers are left out: Firefox can size a marker's box differently from the
// text around it, which would read as an extra line.
function detectLineRects(element) {
  const rects = withRange(element.ownerDocument, (range) => {
    range.selectNodeContents(element);
    return range.getClientRects();
  });
  const markers = element.querySelectorAll(`[${MARKER}]`);
  if (!markers.length) return groupRects(rects);

  const byTop = new Map();
  for (const marker of markers) {
    for (const rect of marker.getClientRects()) {
      let bucket = byTop.get(rect.top);
      if (!bucket) {
        bucket = [];
        byTop.set(rect.top, bucket);
      }
      bucket.push(rect.left, rect.width, rect.height);
    }
  }

  const lines = [];
  for (const rect of rects) {
    if (!rect.width || !rect.height) continue;
    const bucket = byTop.get(rect.top);
    if (bucket) {
      let isMarker = false;
      for (let i = 0; i < bucket.length; i += 3) {
        if (
          bucket[i] === rect.left &&
          bucket[i + 1] === rect.width &&
          bucket[i + 2] === rect.height
        ) {
          isMarker = true;
          break;
        }
      }
      if (isMarker) continue;
    }
    const line = lines.at(-1);
    if (!line || Math.abs(line.top - rect.top) >= 1) {
      lines.push({
        top: rect.top,
        left: rect.left,
        right: rect.right,
        candidates: [],
      });
    } else {
      line.left = Math.min(line.left, rect.left);
      line.right = Math.max(line.right, rect.right);
    }
  }
  return lines;
}

function tokenLineAssignment(range, spans, lines, token) {
  const [startNode, startOffset] = pointAt(spans, token.start, true);
  const [endNode, endOffset] = pointAt(spans, token.end, false);
  range.setStart(startNode, startOffset);
  range.setEnd(endNode, endOffset);

  const indices = [];
  for (const rect of range.getClientRects()) {
    if (!rect.width || !rect.height) continue;
    const index = findLine(lines, rect.top);
    if (index >= 0 && indices.at(-1) !== index) indices.push(index);
  }

  return {
    assignment: indices.join(","),
    line: indices.length === 1 ? indices[0] : -1,
  };
}

function detectLines(element, tokens) {
  const document = element.ownerDocument;
  const lines = detectLineRects(element);

  if (lines.length <= 1) {
    return {
      lines,
      assignments: tokens.map(() => (lines.length ? "0" : "")),
      tokenLines: tokens.map(() => (lines.length ? 0 : -1)),
    };
  }

  const spans = textNodeSpans(element);
  const count = tokens.length;
  const assignments = new Array(count);
  const tokenLines = new Array(count);

  withRange(document, (range) => {
    const probe = (index) => {
      if (assignments[index] === undefined) {
        const result = tokenLineAssignment(range, spans, lines, tokens[index]);
        assignments[index] = result.assignment;
        tokenLines[index] = result.line;
      }
      return tokenLines[index];
    };

    const avgPerLine = Math.max(2, Math.floor(count / lines.length));
    let index = 0;

    while (index < count) {
      const line = probe(index);
      if (line < 0) {
        index++;
        continue;
      }

      // Gallop forward from the estimated line length, then binary-search the boundary.
      let low = index;
      let step = avgPerLine;
      let high = Math.min(count - 1, index + step);
      while (high < count - 1 && probe(high) === line) {
        low = high;
        step <<= 1;
        high = Math.min(count - 1, low + step);
      }

      if (probe(high) === line) {
        low = high;
      } else {
        while (low + 1 < high) {
          const middle = (low + high) >> 1;
          if (probe(middle) === line) low = middle;
          else high = middle;
        }
      }

      const assignment = assignments[index];
      for (let k = index + 1; k < low; k++) {
        assignments[k] = assignment;
        tokenLines[k] = line;
      }
      index = low + 1;
    }
  });

  return { lines, assignments, tokenLines };
}

function removeMarkers(element) {
  const markers = element.querySelectorAll(`[${MARKER}]`);
  if (!markers.length) return;

  const parents = new Set();
  for (const marker of markers) {
    if (marker.parentNode) parents.add(marker.parentNode);
    marker.remove();
  }

  for (const parent of parents) {
    let child = parent.firstChild;
    while (child) {
      if (child.nodeType === 3) {
        let next = child.nextSibling;
        if (next && next.nodeType === 3) {
          const parts = [child.data];
          while (next && next.nodeType === 3) {
            parts.push(next.data);
            const merged = next;
            next = next.nextSibling;
            merged.remove();
          }
          child.data = parts.join("");
        }
        if (!child.data.length) {
          const empty = child;
          child = next;
          empty.remove();
        } else {
          child = next;
        }
      } else {
        child = child.nextSibling;
      }
    }
  }
}

function insertMarkers(element, counts) {
  if (!counts.size) return;

  const document = element.ownerDocument;
  const spans = textNodeSpans(element);
  const byNode = new Map();
  for (const [offset, count] of [...counts].sort(
    ([left], [right]) => left - right,
  )) {
    const [node, nodeOffset] = pointAt(spans, offset, true);
    let list = byNode.get(node);
    if (!list) {
      list = [];
      byNode.set(node, list);
    }
    list.push([nodeOffset, count]);
  }

  for (const [node, insertions] of byNode) {
    const data = node.data;
    const fragment = document.createDocumentFragment();
    let cursor = 0;
    for (const [nodeOffset, count] of insertions) {
      if (nodeOffset > cursor) {
        fragment.append(document.createTextNode(data.slice(cursor, nodeOffset)));
      }
      const marker = document.createElement("span");
      marker.setAttribute(MARKER, TATWEELS[count]);
      marker.setAttribute("aria-hidden", "true");
      fragment.append(marker);
      cursor = nodeOffset;
    }
    if (cursor < data.length) {
      fragment.append(document.createTextNode(data.slice(cursor)));
    }
    node.replaceWith(fragment);
  }
}

function lineBoundaryTokenIndexes(assignments) {
  // CSS line boxes partition inline content in logical order, so stable tokens
  // on both sides of every boundary imply stable interior token assignments.
  const indexes = new Set();
  if (assignments.length) indexes.add(0);

  for (let index = 0; index < assignments.length; index++) {
    if (assignments[index].includes(",")) indexes.add(index);
    if (index && assignments[index] !== assignments[index - 1]) {
      indexes.add(index - 1);
      indexes.add(index);
    }
  }

  if (assignments.length) indexes.add(assignments.length - 1);
  return indexes;
}

function sameLineBreaks(element, tokens, before) {
  const lines = detectLineRects(element);
  if (before.lines.length !== lines.length) return false;
  if (lines.length <= 1) return true;

  const spans = textNodeSpans(element);
  return withRange(element.ownerDocument, (range) => {
    for (const index of lineBoundaryTokenIndexes(before.assignments)) {
      const { assignment } = tokenLineAssignment(
        range,
        spans,
        lines,
        tokens[index],
      );
      if (assignment !== before.assignments[index]) return false;
    }
    return true;
  });
}

function normalizeStyle(style = "simple") {
  if (!["simple", "naskh", "nastaliq"].includes(style)) {
    throw new TypeError('style must be "simple", "naskh", or "nastaliq"');
  }
  return style;
}

function normalizeOptions(options = {}) {
  if (!options || typeof options !== "object") {
    throw new TypeError("justifyArabic options must be an object");
  }

  return {
    justifyLastLine: Boolean(options.justifyLastLine),
    style: normalizeStyle(options.style),
  };
}

export function justifyArabic(element, options) {
  if (!(element instanceof Element)) {
    throw new TypeError("justifyArabic expects an Element");
  }

  const existing = controllers.get(element);
  if (existing) {
    if (options !== undefined) existing.options = normalizeOptions(options);
    existing.controller.refresh();
    return existing.controller;
  }

  const record = { options: normalizeOptions(options), controller: null };
  const originalTextAlign = element.style.textAlign;
  const hadStyleAttribute = element.hasAttribute("style");
  let destroyed = false;
  let analyzedText;
  let analyzedStyle;
  let analysis;

  const controller = {
    refresh() {
      if (destroyed) return;
      const text = element.textContent;
      removeMarkers(element);
      element.style.textAlign = "start";

      try {
        if (!text.trim()) return;

        const { justifyLastLine, style } = record.options;
        if (text !== analyzedText || style !== analyzedStyle) {
          analyzedText = text;
          analyzedStyle = style;
          analysis = analyze(text, style);
        }

        const styles = getComputedStyle(element);
        const widthLimit = contentWidth(element, styles);
        const edges = contentEdges(element, styles);
        const natural = detectLines(element, analysis.tokens);

        if (
          natural.lines.length < (justifyLastLine ? 1 : 2) ||
          widthLimit <= 0
        ) {
          return;
        }

        for (const candidate of analysis.candidates) {
          const lineIndex = natural.tokenLines[candidate.tokenIndex];
          if (
            lineIndex < 0 ||
            (!justifyLastLine && lineIndex === natural.lines.length - 1)
          ) {
            continue;
          }

          natural.lines[lineIndex].candidates.push(candidate);
        }

        const counts = new Map();
        const isRtl = styles.direction === "rtl";
        const lineItems = natural.lines.map((line) => ({
          candidates: line.candidates,
          counts,
          width: isRtl ? edges.right - line.left : line.right - edges.left,
          widthLimit,
        }));
        allocateLines(element, styles, lineItems);

        if (!counts.size) return;

        insertMarkers(element, counts);
        element.style.textAlign = "justify";
        if (
          !sameLineBreaks(element, analysis.tokens, natural) ||
          element.scrollWidth > element.clientWidth + 1
        ) {
          removeMarkers(element);
        }
      } finally {
        element.style.textAlign = "justify";
      }
    },

    destroy() {
      if (destroyed) return;
      removeMarkers(element);
      if (originalTextAlign) element.style.textAlign = originalTextAlign;
      else element.style.removeProperty("text-align");
      if (!hadStyleAttribute && !element.getAttribute("style")) {
        element.removeAttribute("style");
      }
      controllers.delete(element);
      destroyed = true;
    },
  };

  record.controller = controller;
  controllers.set(element, record);
  try {
    controller.refresh();
  } catch (error) {
    controller.destroy();
    throw error;
  }
  return controller;
}

const poems = new WeakMap();
const SHATR = "[data-sadr], [data-ajz]";

function restoreProperty(style, name, value, priority) {
  if (value) style.setProperty(name, value, priority);
  else style.removeProperty(name);
}

function normalizePoemOptions(options = {}) {
  if (!options || typeof options !== "object") {
    throw new TypeError("layoutArabicPoem options must be an object");
  }
  const {
    gutterEm = 2.5,
    stretchEm = 0.25,
    observe = true,
    style,
  } = options;
  return { gutterEm, stretchEm, observe, style: normalizeStyle(style) };
}

export function layoutArabicPoem(poem, options) {
  if (!(poem instanceof Element)) {
    throw new TypeError("layoutArabicPoem expects an Element");
  }
  const existing = poems.get(poem);
  if (existing) {
    if (options !== undefined) {
      existing.options = normalizePoemOptions(options);
      existing.syncObserver();
    }
    existing.controller.refresh();
    return existing.controller;
  }

  const record = {
    options: normalizePoemOptions(options),
    controller: null,
    syncObserver: null,
  };
  const original = {
    layout: poem.getAttribute("data-layout"),
    columnWidth: poem.style.getPropertyValue("--ar-poem-column-width"),
    columnWidthPriority: poem.style.getPropertyPriority("--ar-poem-column-width"),
    gutter: poem.style.getPropertyValue("--ar-poem-gutter"),
    gutterPriority: poem.style.getPropertyPriority("--ar-poem-gutter"),
  };
  let hemistichStates = [];
  let destroyed = false;
  let frame;
  let observer;
  let observedWidth;
  let pendingForce = false;
  let renderKey;
  const resizeTarget = poem.parentElement || poem;
  let metrics = {
    layout: "stacked",
    availableWidth: 0,
    requiredWidth: 0,
    columnWidth: 0,
    gutterWidth: 0,
    markers: 0,
  };

  function clearHemistichs() {
    for (const state of hemistichStates) {
      const { element, originalTextAlign, hadStyleAttribute } = state;
      removeMarkers(element);
      if (originalTextAlign) element.style.textAlign = originalTextAlign;
      else element.style.removeProperty("text-align");
      if (!hadStyleAttribute && !element.getAttribute("style")) {
        element.removeAttribute("style");
      }
    }
    hemistichStates = [];
    renderKey = undefined;
  }

  function setStacked() {
    clearHemistichs();
    poem.dataset.layout = "stacked";
  }

  function justifyHemistichs(hemistichs, texts, styles, style) {
    // Phase 1 (write): clear old markers and reset alignment before reading geometry.
    const sameElements =
      hemistichStates.length === hemistichs.length &&
      hemistichStates.every((state, index) => state.element === hemistichs[index]);
    if (!sameElements) {
      clearHemistichs();
      hemistichStates = hemistichs.map((element) => ({
        element,
        originalTextAlign: element.style.textAlign,
        hadStyleAttribute: element.hasAttribute("style"),
        analyzedText: undefined,
        analyzedStyle: undefined,
        analysis: undefined,
      }));
    }

    for (const state of hemistichStates) {
      removeMarkers(state.element);
      state.element.style.textAlign = "start";
    }

    // Phase 2 (read): measure all hemistichs in one layout pass and gather line items.
    const lineItems = [];
    const prepared = [];

    for (let index = 0; index < hemistichStates.length; index++) {
      const state = hemistichStates[index];
      const element = state.element;
      const text = texts[index];
      if (!text.trim()) continue;

      if (text !== state.analyzedText || style !== state.analyzedStyle) {
        state.analyzedText = text;
        state.analyzedStyle = style;
        state.analysis = analyze(text, style);
      }

      const elStyles = getComputedStyle(element);
      const widthLimit = contentWidth(element, elStyles);
      const edges = contentEdges(element, elStyles);
      const natural = detectLines(element, state.analysis.tokens);
      if (natural.lines.length < 1 || widthLimit <= 0) continue;

      for (const candidate of state.analysis.candidates) {
        const lineIndex = natural.tokenLines[candidate.tokenIndex];
        if (lineIndex < 0) continue;
        natural.lines[lineIndex].candidates.push(candidate);
      }

      const counts = new Map();
      const elIsRtl = elStyles.direction === "rtl";
      for (const line of natural.lines) {
        if (!line.candidates.length) continue;
        lineItems.push({
          candidates: line.candidates,
          counts,
          width: elIsRtl ? edges.right - line.left : line.right - edges.left,
          widthLimit,
        });
      }
      prepared.push({ element, analysis: state.analysis, natural, counts });
    }

    // Phase 3 (batched measure + write): allocate across all hemistichs, then insert markers.
    allocateLines(hemistichs[0], styles, lineItems);
    const inserted = [];
    for (const item of prepared) {
      if (item.counts.size) {
        insertMarkers(item.element, item.counts);
        inserted.push(item);
      }
    }
    for (const state of hemistichStates) {
      state.element.style.textAlign = "justify";
    }

    // Phase 4 (read, then rollback any failures): verify line breaks & overflow in one layout.
    if (inserted.length) {
      const failed = [];
      for (const item of inserted) {
        if (
          !sameLineBreaks(item.element, item.analysis.tokens, item.natural) ||
          item.element.scrollWidth > item.element.clientWidth + 1
        ) {
          failed.push(item.element);
        }
      }
      for (const element of failed) removeMarkers(element);
    }
  }

  function refresh(force) {
    if (destroyed) return;

    const { gutterEm, stretchEm, style } = record.options;
    const hemistichs = [...poem.querySelectorAll(SHATR)];
    if (!hemistichs.length) {
      setStacked();
      return;
    }

    const styles = getComputedStyle(hemistichs[0]);
    const texts = hemistichs.map((element) => element.textContent);
    const widths = measureTexts(hemistichs[0], styles, texts);
    const naturalColumnWidth = Math.max(...texts.map((text) => widths.get(text)));
    const fontSize = parseFloat(styles.fontSize);
    const preferredStretchWidth = stretchEm * fontSize;
    const gutterWidth = gutterEm * fontSize;

    // Measure the full layout box, not the narrower stacked presentation.
    poem.dataset.layout = "paired";
    const availableWidth = contentWidth(poem);
    const requiredWidth = naturalColumnWidth * 2 + gutterWidth;
    const paired = requiredWidth <= availableWidth + 0.5;
    const availableColumnWidth = (availableWidth - gutterWidth) / 2;
    const columnWidth = paired
      ? Math.min(
          Math.ceil(naturalColumnWidth + preferredStretchWidth),
          availableColumnWidth,
        )
      : Math.ceil(naturalColumnWidth);
    const stretchWidth = Math.max(0, columnWidth - naturalColumnWidth);
    const columnValue = `${columnWidth}px`;
    const gutterValue = `${gutterWidth}px`;

    if (poem.style.getPropertyValue("--ar-poem-column-width") !== columnValue) {
      poem.style.setProperty("--ar-poem-column-width", columnValue);
    }
    if (poem.style.getPropertyValue("--ar-poem-gutter") !== gutterValue) {
      poem.style.setProperty("--ar-poem-gutter", gutterValue);
    }
    poem.dataset.layout = paired ? "paired" : "stacked";

    if (paired) {
      const sameElements =
        hemistichStates.length === hemistichs.length &&
        hemistichStates.every((state, index) => state.element === hemistichs[index]);
      const nextRenderKey = `${style}\0${columnWidth}\0${typographyKey(styles)}\0${texts.join("\0")}`;

      if (!sameElements) clearHemistichs();
      if (force || !sameElements || renderKey !== nextRenderKey) {
        justifyHemistichs(hemistichs, texts, styles, style);
        renderKey = nextRenderKey;
      }

      if (hemistichs.some((element) => element.scrollWidth > element.clientWidth + 1)) {
        setStacked();
      }
    } else {
      setStacked();
    }

    metrics = {
      layout: poem.dataset.layout,
      availableWidth,
      requiredWidth,
      columnWidth,
      naturalColumnWidth,
      stretchWidth,
      preferredStretchWidth,
      gutterWidth,
      markers: poem.querySelectorAll("[data-ar-justify-kashida]").length,
    };
    poem.dispatchEvent(
      new CustomEvent("ar-poem-layout", { detail: { ...metrics } }),
    );
  }

  const controller = {
    refresh() {
      refresh(true);
    },

    destroy() {
      if (destroyed) return;
      destroyed = true;
      if (frame) cancelAnimationFrame(frame);
      observer?.disconnect();
      clearHemistichs();

      if (original.layout === null) poem.removeAttribute("data-layout");
      else poem.setAttribute("data-layout", original.layout);
      restoreProperty(
        poem.style,
        "--ar-poem-column-width",
        original.columnWidth,
        original.columnWidthPriority,
      );
      restoreProperty(
        poem.style,
        "--ar-poem-gutter",
        original.gutter,
        original.gutterPriority,
      );
      poems.delete(poem);
    },

    get layout() {
      return metrics.layout;
    },

    get metrics() {
      return { ...metrics };
    },
  };

  function scheduleRefresh(force = false) {
    if (destroyed) return;
    pendingForce ||= force;
    if (frame) return;

    frame = requestAnimationFrame(() => {
      frame = undefined;
      const force = pendingForce;
      pendingForce = false;
      refresh(force);
    });
  }

  record.controller = controller;
  record.syncObserver = () => {
    if (!record.options.observe || !("ResizeObserver" in window)) {
      observer?.disconnect();
      observer = undefined;
      observedWidth = undefined;
      return;
    }
    if (observer) return;

    observer = new ResizeObserver(([entry]) => {
      const width = entry.contentRect.width;
      if (observedWidth !== undefined && Math.abs(width - observedWidth) < 0.5) {
        return;
      }
      observedWidth = width;
      scheduleRefresh();
    });
    observedWidth = resizeTarget.getBoundingClientRect().width;
    observer.observe(resizeTarget);
  };
  poems.set(poem, record);
  record.syncObserver();
  const fonts = poem.ownerDocument.fonts;
  if (fonts && fonts.status !== "loaded") {
    fonts.ready.then(() => scheduleRefresh(true));
  }
  refresh(true);
  return controller;
}
