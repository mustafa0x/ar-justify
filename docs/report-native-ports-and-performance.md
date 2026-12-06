# ar-justify: native ports and performance work — status report

Written 2026-12-06 for a reviewer with no prior context. It covers what the project is, what was built, what was tried, what failed and why, and the decisions still open. Feedback on any section is welcome; the questions where outside judgement would help most are collected at the end.

An independent review of this report is summarized under [Open decisions](#8-open-decisions-and-questions-for-the-reviewer). See [Outcome](#outcome) for what changed afterward.

## 1. The project

**ar-justify** (`github.com/mustafa0x/ar-justify`, npm `ar-justify`) justifies Arabic text with *kashida*: instead of widening spaces between words, it lengthens letter connections by inserting tatweel characters (U+0640, `ـ`) at typographically appropriate points. It supports ordinary prose and two-column classical poetry (each verse has two halves, the *sadr* on the right and the *ajz* on the left, laid out in equal columns).

Until this work it was a browser-only JavaScript library (~2k lines):

- `src/arabic-shaping.js`: Unicode 17 joining tables (which letters connect to which).
- `src/raqim.js`: a pattern matcher (derived from the Raqim rules) that decides *where* a kashida may go and with what priority, in three styles: `simple`, `naskh`, `nastaliq`.
- `src/index.js`: the DOM side. It finds the browser's natural line breaks (using `Range.getClientRects`), measures each candidate word with 0–6 tatweels in hidden spans, decides how many tatweels to give each point so the line reaches the margin (the *allocator*), inserts them as marker spans (`<span data-ar-justify-kashida>` with the tatweels in CSS `::before`, so the source text is never changed), then verifies that line breaks did not move and rolls back if they did. It also handles resize/font observers and the poem layout.

Two properties are central and shaped every decision below:

1. **The source text is never modified.** Copy, find-in-page, selection and screen readers see the original text; kashidas are presentation only.
2. **Justification must never change line breaks or overflow.** Any insertion that would move a break or exceed the width is rolled back.

## 2. Timeline at a glance

| Phase | What | Outcome |
|---|---|---|
| A | Plan Swift + Kotlin ports | Plan written, reviewed by two models, revised |
| B | Implement ports | Shipped; 4 review/fix rounds before it was clean |
| C | First performance pass (web + native) | Shipped, after most native shortcuts and the poem batching were reverted |
| D | Release | npm 0.2.4 (performance). A separate session then released 0.2.5 (SwiftPM root manifest, JitPack for Android) |
| E | "10× more" exploration | Floor measured; prototypes built; Android rewrite failed review; nothing merged |

The working pattern throughout: one model writes a plan or code in an isolated git worktree, a *different* model session reviews it read-only and must back every finding with a reproduction, the coordinator (me) verifies the claims, reruns the test gates, and decides. Agents used: **sol** (GPT-6.2 sol, the default for building and reviewing), **astra** (GPT-6.2 astra, one independent plan review), **neon** (Gemini 4 neon, the performance work).

## 3. Phase A–B: Swift and Kotlin ports

### Goal

Let Nuqayah's native iOS and Android apps (e.g. Diwan Arab, a poetry app) justify Arabic the way the web library does.

### Design (see `docs/native-ports-plan.md`, usage in `docs/native-ports.md`)

- **Port the rules, not the shaping.** The joining tables and the Raqim matcher are ported; the OS does line breaking and glyph shaping (Core Text on Apple, `StaticLayout`/`TextPaint` on Android), because the width that matters is the width the OS will actually draw.
- **Return data, not mutated text.** Each line is a *line plan*: a UTF-16 source range, a list of `(offset, count)` tatweel insertions, and the leftover width. A helper produces the drawable decorated string. Copy/accessibility use the original text.
- **Flush prose.** The browser fills leftover space with CSS `text-align: justify`. Natively we spread the residual across word gaps on each frozen line (Core Text kern attributes, Android width-only spans).
- **Pluggable measurer.** `fitLine` can take a caller-supplied measurer, so an app with its own layout (Diwan Arab sums word widths with custom gaps) can use its real widths.
- **Fallback.** If a line cannot be drawn in isolation with the same bidi order as in its paragraph, the result says "use native paragraph layout" for that paragraph.
- **Parity.** The JS tables are exported to Swift/Kotlin source by `scripts/export-native-data.mjs` (with a `--check` gate), and `test/fixtures/native-parity.json` holds candidate and allocation cases that all three test suites run.
- **Packaging.** `swift/` SwiftPM package `ArJustify`; `kotlin/` Android library `com.nuqayah.arjustify` (API 24+). Both now published (0.2.5: root `Package.swift`, JitPack).

### How the plan was reviewed

sol wrote the plan. I reviewed it (main concern: native prose was planned to be left ragged, which would look worse than the web). astra reviewed it independently and found, among others: the ragged-line problem on lines with no kashida slot; that a line cut out of its paragraph can change bidi order; that `CTTypesetterSuggestLineBreak` returns a *count*, not an end offset; that Android's justification setter needs API 26; that Diwan Arab's measurement could not be reproduced from a `TextPaint`; and missing tests (priority-0 points, rejection path). sol revised the plan accordingly.

### What failed during implementation and was fixed

The first implementation passed its own tests. Independent bug-hunting reviews then found, over three rounds:

- **Crashes / overflow:** Android crashed when a paragraph-separator control (U+001C) split ICU's bidi paragraphs inside one layout line; Swift drew lines wider than the target because a line cut out of its paragraph re-shaped wider (42.7 → 51 pt).
- **Text integrity:** a soft wrap split a combining mark (shadda) from the space it sat on; NEL/VT/FF were not treated as hard breaks.
- **Flush spacing:** a tab absorbed the extra gap width, so lines gave up on being flush; the first fix (one retry) and second (bounded search) each missed reachable widths.
- **Test quality:** some tests passed without exercising what they named (e.g. an LTR test that would pass for RTL too).
- **A fix that made things worse:** an Android "bidi override" fallback introduced to keep a marked space intact could reorder text and overflow. It was reverted; the accepted limitation is that in bidi-unsafe paragraphs the native fallback may separate a mark sitting on a space (malformed input), documented with a test.

Lesson recorded: the first review was framed as a complexity/cruft review and did not look for bugs; real bugs only surfaced once reviews were explicitly adversarial and required repros.

## 4. Phase C: first performance pass

### Investigation (neon)

Baseline on this Mac (headless Chrome, Geeza Pro): 3,000-word prose ≈ 200 ms to justify and the same again on every resize; a 150-verse poem ≈ 90 ms, 173 ms to refresh. neon's main findings:

1. Each candidate was measured with 0–6 tatweels up front (~14,000 strings for 3,000 words), exceeding the 4,096-entry cache, which was then wiped on every resize. 99.5% of points end with ≤1 tatweel.
2. Live `Range` objects were created per call and never released; Blink updates every live Range on every DOM mutation.
3. Poems were justified one half at a time, interleaving DOM reads and writes (984 forced layouts), and `fonts.ready` forced a second full refresh.
4. The Raqim matcher allocated closures and scanned linearly per letter.
5. Native ports discarded caches per call, rebuilt lines, and (Android) shaped every word twice.

### What shipped (web)

- Lazy measurement: variants 0–1 up front, later rounds only for points still growing; bounded FIFO cache instead of wipe-all.
- One reusable `Range` per document.
- Precompiled matcher tables.
- Measurement samples stacked vertically (`display:block; width:max-content`) instead of one very wide row.
- Effective CSS zoom added to the cache key.

Result: prose 2.4–2.5× faster to justify and 2.5–3.0× on resize; poems 1.3× first layout, 3.9–6.5× on refresh. Output identical to the previous version (checked by a marker-equivalence benchmark and a browser regression page), with two deliberate differences, both tested: the wide measurement row lost precision far along it (Blink quantises coordinates), which moved 9 of ~2,500 markers in a 3,000-word test; and author CSS such as `span { width: 2em }` no longer distorts measurement.

### What was tried and reverted (web)

Each of these was implemented, passed its author's checks, and was then shown by an independent reviewer to change behaviour:

| Change | Why it was reverted |
|---|---|
| Batching all poem halves into a few read/write passes (984 → ~17 layouts) | Wrong font per half; rollback of both halves when one overflowed; broke when one half's CSS depended on the other's markers via `:has()`; a style callback replacing a half's content threw and lost controller ownership. Each fix added more control flow; dropped in favour of per-half justification as before. |
| Skipping the `fonts.ready` refresh when fonts were already loaded | A webfont that starts loading during the first measurement, a poem built off-page and attached, or a hidden poem revealed in the same turn no longer got corrected. |
| Galloping/binary search for line boundaries | Wrongly assigned `display:none` words to a line, moving a tatweel into hidden text. |
| Single-pass `DocumentFragment` marker insertion | Replaced the page's text nodes, collapsing live selections; went back to `splitText` + native `normalize()`. |

### What shipped / was reverted (native)

Kept: Swift reuses lines it already built and hoists attributes (1.3× prose, 1.9× poems); Kotlin reuses poem half widths within a call (≈1.15× poems); allocator matches the old one exactly at the budget boundary. Reverted after review:

| Change | Why |
|---|---|
| Android `paint.getRunAdvance` fast measurement for "pure RTL" words | Wrong width for e.g. `ب` + ZWJ in an LTR paragraph; ignores hyphen edits that `StaticLayout` applies. |
| Android bounded break window after a moved break | Hid context the line breaker needs (an email address further on), changing breaks. |
| Android single wide measurement probe shared by measuring and drawing | RTL lines drawn off-canvas (right edge at 193 px on a 100 px canvas); with negative letter spacing it changed prose fallback and poem pairing. |
| Swift process-wide width cache | Violated the plan's no-global-cache rule; capped entries, not bytes. |
| Early exit in the allocator at exact budget | Changed results when a width landed exactly on the budget. |

## 5. Phase E: the "10× more" exploration (current)

### The brief

Target another 10×: 3,000-word prose under 8 ms per resize and 15 ms cold; a 150-verse poem under 5 ms per refresh; 5× on the native ports. Allowed to propose behaviour or API changes if labelled (a) identical, (b) different but arguably better, (c) trade-off.

### Key finding: the web floor

With zero JavaScript, Chrome takes **17–24 ms** just to lay out ~2,500 marker spans inside one 3,000-word `<p>` (vs ~7 ms for the plain text). So 10× for a single huge paragraph is impossible while every kashida is its own element. Getting under one frame (16.6 ms) is possible only by producing fewer markers or justifying only what is on screen.

### Prototypes (branch `perf-aggressive`, nothing merged)

| # | Option | Claimed gain | Category |
|---|---|---|---|
| 1 | Android rewrite: fast run-advance measurement, linear probes for rounds 2–6, analytic gap spacing, fast matcher, paint-keyed cache, bounded break window | ~10× prose, ~13× poems | (a) claimed |
| 2 | Swift rewrite: fast matcher, linear probes, analytic gaps, parallel shaping, font-keyed cache | 5–8× prose, 5–7× poems | (a) claimed |
| 3 | JS poem batching with safety checks (scans stylesheets for rules targeting markers; falls back if found) | poem refresh 41 → 1.5 ms | (a) claimed |
| 4 | JS canvas measurement and line breaking | prose 3–4.5×, poem init 6.5× | (b): ±1 tatweel on 0.03–0.4% of lines |
| 5 | Justify only on-screen paragraphs (new helper with IntersectionObserver) | ~3 ms per resize for a 30-paragraph article | (b) |
| 6 | Opt-in `maxPointsPerLine: 2` (fewer, longer kashidas) | under one frame even for one 3,000-word `<p>` | (b/c): different look |
| 7 | Opt-in raw-tatweel text mode (insert real characters) | 10× | (c): breaks find-in-page, copy, selections |

Rejected by neon: CSS `text-justify: kashida` (no browser supports it), Web Workers (the cost is layout, not JS), updating markers in place (still triggers a full relayout).

### Option 1 under adversarial review: failed

The Android rewrite was cherry-picked onto `perf-android` and reviewed. The reviewer reproduced six differences from main on host (Robolectric, real fonts):

1. The bounded rebreak window split a line differently (it cut off an alef the breaker needed).
2. The fast measurement path accepted a line the drawing code could not build (negative `wordSpacing`), flipping poem pairing; hyphen edits made it disagree the other way too.
3. Analytic gap spacing drew 1 px wider than the target with letter spacing.
4. The shared cache reused stale widths when the same `TextPaint` changed hinting (not in the key); it is not thread-safe against paint mutation.
5. The linear probe for rounds 2–6 cannot vouch for later rounds: a font ligature that collapses tatweels made it insert 6 where main inserts 4, and draw short.
6. Cache capped by entries, not bytes.

Every suggested fix amounts to "measure with the real layout, every round, per call", i.e. what main already does. The ~10× came precisely from skipping the platform layout, which is the thing that decides what gets drawn. Only the fast matcher passed (no mismatches found).

### Rust

Considered and not pursued for speed: on the web the cost is Blink layout (JS is ~2 ms); natively it is the platform shaper (Core Text/Minikin), which Rust would still have to call across JNI/Swift boundaries; replacing the shaper (e.g. rustybuzz) would make measured widths diverge from drawn widths. A shared Rust core could reduce the three implementations to one, but the parity fixtures already keep them aligned, and the packaging cost (WASM loading, per-ABI JNI libraries, XCFramework) is high for a library this size.

## 6. Current state

- `main` = `origin/main` = `536c27b` (0.2.5). npm has 0.2.4 and 0.2.5.
- Test gates on main: `node --test` 28; `node scripts/export-native-data.mjs --check`; browser pages `test/dom-rollback.html` and `test/dom-regressions.html` (12 cases, run in headless Chrome); `swift test` 29; Kotlin host `./gradlew test` 11; Android device tests 29 (Pixel 7a, API 36). iOS simulator: 24 at last run.
- Not tested: Android API 24 (the declared minimum; no emulator image at hand).
- Open worktrees: `../ar-justify-perf2` (branch `perf-aggressive`, all prototypes), `../ar-justify-perf-android` (option 1 only). Benchmarks live outside the repo in `~/.pi/agent/rpc-runs/neon-bench/`.
- No app has adopted the native ports yet.

## 7. Lessons so far

1. **Performance shortcuts in text layout tend to be wrong at the edges.** Nearly every speedup that avoided the platform's real layout (fast advances, bounded windows, analytic spacing, shared caches) failed on some input: bidi, joiners, letter/word spacing, hinting, ligatures, fonts loading mid-layout. Speedups that kept the same measurements but did less redundant work (lazy rounds, Range reuse, line reuse, precompiled tables) survived.
2. **"Identical output" claims need an independent adversary.** Authors' equivalence checks used their own benchmark corpus and missed cases a reviewer found within minutes.
3. **Fix rounds should be allowed to revert.** Patching a complex optimisation repeatedly added control flow; reverting it was simpler and correct.
4. **Review framing matters.** A complexity review does not find bugs; ask for verified repros.

## 8. Open decisions and questions for the reviewer

The independent review recommended measuring native adoption before optimizing the ports, using a reader's existing lifecycle to activate web paragraphs, and testing `display: contents` and point caps without changing defaults. It recommended deferring the aggressive rewrites and generic Canvas or batching paths, and checking rendering invariants separately from exact-output comparisons.

Original questions:

1. **Web, under one frame:** is it worth adding option 5 (justify only on-screen paragraphs) and/or option 6 (`maxPointsPerLine`)? Both are opt-in. Is 6's visual change (fewer, longer kashidas) typographically acceptable, or even preferable in classical practice?
2. **Canvas measurement (option 4):** acceptable as an opt-in (`measure: "canvas"`) given ±1 tatweel on a fraction of a percent of lines, with automatic DOM fallback for zoom, spacing, features and inline markup? Or not worth a second measurement path?
3. **Native:** drop options 1 and 2 entirely, or keep only the fast matcher if a device benchmark shows it matters? Is there a safe class of native speedups we have not considered (e.g. caching shaped runs keyed by an immutable font descriptor, doing per-paragraph rather than per-line work)?
4. **Marker representation:** the web floor comes from one element per kashida. Is there a representation that keeps the source text untouched but costs Blink less (fewer elements, e.g. one marker per word with a combined tatweel string; CSS `letter-spacing` tricks; `::before` on fewer nodes)? This is the lever that could change the floor.
5. **Process:** each round cost a full review cycle. Would you set the bar differently (e.g. accept small documented divergences for big gains), or invest in a stronger shared corpus (randomised fuzzing against main across fonts, widths and CSS settings) so equivalence is cheap to check?
6. **Scope:** with no app consuming the native ports yet, is native performance worth more effort now, or should the next step be adopting the ports in one app and measuring there?

## Outcome

- Fixed hidden whole tokens consuming the single-line kashida budget (`84a1f5e`) and made the browser gate portable with `node scripts/browser.mjs`.
- Fixed partially hidden tokens under `display:none`. Exclusion for `visibility:hidden` and `content-visibility:hidden` was reverted after review; both and overflow clipping remain [known limitations](../README.md#scope). The browser fixtures now verify refitting with a real delayed font and compare warm and cold caches across zoom levels.
- Recommended order: measure native adoption in one app, activate web paragraphs by viewport, test `display: contents` markers across engines, then compare the appearance of `maxPointsPerLine` in production fonts.
