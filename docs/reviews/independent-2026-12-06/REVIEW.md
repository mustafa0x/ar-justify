# ar-justify: independent review of native ports and performance

**Date:** 6 December 2026  
**Reviewed baseline:** `536c27b` / version 0.2.5  
**Repository:** `/srv/apps/ar-justify` on `spare`, accessed through tester  
**Durable work directory:** `/srv/work-logs/ar-justify-review-20261206-060341/`

## Recommendation

Keep the current platform-measured layout core. Make the next milestone a real native consumer using its actual fonts, layout, drawing, copy and accessibility paths. For the web, prioritize paragraph/page activation and reliable test fixtures over another broad measurement rewrite.

This review found **one reproducible visual defect in released main**: hidden words can consume the kashida budget in the single-line fast path. It also established that the current browser regression page depends on unpinned fonts and therefore does not act as a portable pass/fail gate.

There is one modest new performance lead: **`display: contents` on marker elements** had an 18.5% lower pooled median forced-layout time in one dense synthetic Chromium run, with matching word geometry in that fixture. This is preliminary evidence for a small experiment, not an end-to-end speedup or a ready-to-merge change.

No project source, branch, release, or consumer application was changed. Probes and reports are in the work directory.

### Decisions at a glance

| Report option / question | Recommendation | Reason |
| --- | --- | --- |
| 1. Aggressive Android rewrite | Do not merge the bundle | Reported failures involve the same layout and bidi safeguards visible in main; prototypes are unavailable here for independent rerun |
| 2. Aggressive Swift rewrite | Do not merge on the present evidence | Its assumptions need independent Apple-platform verification; Android findings do not prove every Swift change wrong |
| Native fast matcher | Keep as a separate candidate, conditional on profiling | A safe local optimization can still have negligible total effect |
| 3. General poem batching with stylesheet scan | Defer; consider only a controlled rendering contract | Searching for marker-specific selectors cannot establish that halves are independent |
| 4. General Canvas measurement / breaking | Defer the public option | A second rendering contract and fallback path are expensive to support; tiny corpus divergence is not a general bound |
| 5. Viewport paragraph activation | Best next web direction | Reduces work without replacing the shaper or allocator; application-owned scheduling is often sufficient |
| 6. `maxPointsPerLine` | Worth a visual experiment; opt-in only | Changes distribution and may increase space expansion; a fixed count is not a typographic rule |
| 7. Raw tatweel text | Keep outside the normal source-preserving API | Directly changes canonical text and the library's central semantics |
| Different marker representation | No character-to-element coalescing win remains; test `display: contents` narrowly | Current code already groups all tatweels at each insertion point; wrapper-box reduction gave a promising single-run signal |
| More native performance work now | Adopt in one app first | Actual repeated work, drawing lifecycle and user-visible latency have not yet been established |

## 1. What was actually verified

The clean checkout and available refs match the report's baseline. The aggressive branches and worktrees named in the report are not present in the inspected checkout/refs. Their speed ratios and historical counterexamples remain evidence supplied by the report, not results independently rerun here.

Existing mise-managed Node, Java, Gradle and Android SDK tooling was reused. No runtime installation was needed. The supplied reference instructions in `/srv/refs/readme.md`, `bg-cmds.md`, and relevant Nuqayah workflow guidance were read.

| Check | Observed result | What it establishes |
| --- | --- | --- |
| `node --test` | 28/28 passed | Existing portable JavaScript tests |
| Native-data exporter `--check` | Passed | Generated native data matches the checked-in source |
| Kotlin host tests | 11/11 passed; zero errors/failures/skips | Rules, synthetic-width allocation and layout policy |
| Unchanged `dom-rollback.html` | Passed | Its rollback reproduction works on this browser |
| Unchanged `dom-regressions.html` | **Failed five checks** | The gate is not portable as currently written; controls below explain the failures |
| Independent web corpus | 72/72 layouts passed the checked invariants | Four demo prose samples × three installed fonts × three rule styles × two widths |
| Actual clipboard / find / AX probe | Six cases passed | Chromium copy, original-string find, live selection and accessibility-text exclusion |
| Hidden single-line probe | **Defect reproduced twice independently** | Hidden candidates change visible allocation |
| Android instrumented APK | Compilation/package completed | Build evidence only |
| Android device rendering tests | Not completed | A launch was stopped before connected instrumentation; no device-pass claim |
| Swift / Core Text rendering | Not run on this Linux host | Requires an Apple environment |
| API 24/28 rendering | Not run | Existing source/tests document the fallback, but device behavior was not newly validated |
| Native performance on a physical device | Not measured | No new native speed ratio is asserted |
| Original Mac performance benchmark | Not rerun | Linux experiments are separate, explicitly labeled workloads |

The web browser was Chromium 156.0.8078.4 using existing Playwright tooling. The installed fonts were Noto Naskh Arabic, Noto Sans Arabic and DejaVu Sans. Testing a rule style called `nastaliq` with these fonts does not amount to typographic validation with a real Nastaliq typeface.

Kotlin host tests in main use JUnit/Gson and supplied widths; they are not real Android shaping tests and do not use Robolectric. The report's reference to Robolectric concerned the separate aggressive-prototype review.

### Source, copy and accessibility results

For two Arabic texts in each of the three fonts, the root probe verified:

- original `textContent`;
- a live Range created before insertion;
- selected original text;
- actual keyboard copy followed by clipboard read;
- `window.find` of the complete original string;
- `aria-hidden=true` on every generated marker;
- the original text when concatenating non-ignored accessibility StaticText nodes, with no generated tatweel characters.

Accessibility text was divided into multiple fragments. These checks do not establish how VoiceOver, TalkBack or other screen readers pronounce those fragments.

The current implementation has more support for its semantics than an assertion about CSS alone: it explicitly hides markers from accessibility. The CSS Generated Content draft does not make generated content universally invisible to search, selection or assistive technology. Treat supported-browser behavior as a tested contract, not an automatic consequence of unchanged DOM text. [S3]

## 2. Confirmed current defect: hidden text consumes single-line allocation

**Classification:** visual correctness; useful to fix, without describing it as text corruption or overflow.

**Location:** `src/index.js:356–361`, in `detectLines`. When there is one visual line, the shortcut assigns every token to line zero. It does not check whether each token has any rendered rectangles. The multi-line path does check, so the existing hidden-token regression misses this case.

Reproduction settings:

- `font: 24px "Noto Naskh Arabic"`
- width 160 px; RTL
- `justifyLastLine: true`
- visible control: `بسم  الله`
- comparison: `بسم <span style="display:none">مستمر</span> الله`

| Result | Visible-only control | With hidden word |
| --- | ---: | ---: |
| Visible tatweel units | 12 | 9 |
| Hidden tatweel units | 0 | 9 |
| Visible text width | 128.53125 px | 113.421875 px |
| Source preserved | Yes | Yes |
| Overflow | No | No |

The extra hidden word should not change visible allocation. Instead, its candidates consume the budget computed for the visible line. At wider measures, visible sites eventually reach their caps and the visible counts can happen to match, but hidden markers are still inserted.

This affects callers that justify a single line, including poem halves with hidden inline material. The reproduction does not show a crash, altered source, bad bidi order or overflow.

**Recommended repair:** determine actual token visibility for single-line markup. A fast path can remain for a sufficiently constrained plain-text case. Avoid changing the allocator to compensate for candidates that should never have been admitted.

**Required regression:** compare to a visible-only control, assert zero markers in the hidden element, and compare visible insertion positions/counts after mapping out the hidden source range. Include the single-line branch explicitly. The current multi-line test is not enough.

No fix was applied in this review. Runnable evidence is in `web/additional-probes.mjs` and the root `representation-probe.mjs`; results are in `web/007-additional-probes.json` and `006-hidden-and-representation.json`.

## 3. Browser regression portability needs repair

The original regression page remains **FAIL** on this host. Its five failures were investigated rather than reclassified as passes.

| Failed check | Supporting control | Assessment |
| --- | --- | --- |
| Interactive poem rollback | Equal-hemistich control has zero markers with the original Linux fallback font selection, before adversarial CSS; explicit Noto Naskh yields one per half | The fixture lacks its required initial insertion opportunity |
| Reverse sibling overflow | Same eligible-marker control | Same font-sensitive precondition |
| Sibling-dependent font change | Original fallback stays at 60 px / stacked; explicit Noto Naskh inserts the triggering marker and becomes 24 px / paired | The CSS dependency is not reached under the original fallback |
| Zoom cache key | Warm and fresh zoomed output both have three units | The metamorphic part passes; hardcoded counts fail |
| Author `span { width: 2em }` | CSS off and on, with separate cold keys, both produce [4, 3] and no overflow | The original fixed [6, 6] expectation depends on font metrics |

See `test/dom-regressions.html:344–415` for the fixed counts and `web/007-additional-probes.json` for the controls.

The smallest useful improvement is to pin a redistributable test font when asserting exact marker counts, await its actual readiness, and assert that adversarial fixtures first have a marker to act on. Where the claim is invariance under CSS or cache state, use a same-environment comparison rather than an unrelated fixed count.

This is directly relevant to the report's process question. More random cases help only after the basic gates can distinguish a broken optimization from a different local font.

## 4. Web: prioritize paragraph activation

**Yes to option 5**, preferably driven by the consuming reader's existing page/paragraph lifecycle.

The existing prose API already exposes explicit `refresh()` and `destroy()`; it has no automatic prose resize observer. The poem adapter has its own resize/font scheduling. A reader that already knows its visible pages can therefore schedule existing controllers without adding a second visibility framework to the library.

For a simpler document, a small optional helper can be reasonable. Its useful responsibilities are limited:

1. Activate caller-supplied paragraph elements before they enter view.
2. Coalesce updates and mark offscreen output stale after actual width/font/text changes.
3. Refresh stale paragraphs when needed, keeping nearby output to avoid churn at an exact viewport boundary.
4. Provide explicit cleanup and a full-layout path for printing or other operations needing the whole document.

This changes when work happens, while retaining the current layout algorithm for each paragraph. It does not solve a single giant paragraph: that element is either active or inactive as a whole. Splitting it into arbitrary blocks would change its layout/bidi context and belongs to a separate design.

The 3 ms figure in the supplied report is promising for that particular multi-paragraph prototype, but it is not a universal result. Measure the actual reader's entering-view behavior, refresh latency and memory.

## 5. Point caps: acceptable visual choice, not a universal improvement

**Option 6 is worth a controlled visual experiment. Keep the current default.**

W3C's Arabic/Persian layout guidance warns about excessive numbers of kashidas and excessively long ones, and discusses preferred joins and avoiding multiple extensions within a word. It does not prescribe two sites per line. Fewer sites can improve a page, but making the remaining extensions much longer can also worsen it. [S1]

For this allocator, a two-point limit has concrete consequences:

- With the existing six-unit limit per point, at most twelve tatweel units can be added.
- The remaining width moves to word spacing where the current layout supplies it, or can remain unfilled on an isolated/final line.
- Two highest-priority positions can occur within one word unless word distribution is considered separately.
- A tatweel count is not a fixed physical stretch length across fonts.
- Fewer active points can need more allocation rounds; reduced marker count does not by itself prove a cold-layout speedup.

Evaluate full pages and poems in the intended production fonts. Preserve candidate priorities, exact measurements and final line/overflow checks. If the visual policy needs a length limit, judge physical or em-relative extension as well as point count.

A comparison of the current result with a cap is enough to decide whether the appearance is useful. There is no need to adopt a broader claim about classical practice.

## 6. Canvas: a small difference can be acceptable, but the public API costs more

I would **defer a general `measure: "canvas"` option now**.

The objection is not that one different tatweel on a small fraction of lines is automatically unacceptable. An explicit visual mode can allow that. The issue is establishing the supported input subset and preserving the non-negotiable contracts around it.

Canvas text preparation uses a hypothetical single inline box, normalizes ASCII whitespace and applies a specified set of text settings; other CSS properties take initial values. A matching font shorthand is therefore not a proof of arbitrary DOM equivalence. [S2]

The report also groups Canvas measurement and Canvas line breaking together. Those should be separate decisions. Faster candidate-width estimates are a smaller change than substituting the browser's natural paragraph breaks.

If a real application later demonstrates a substantial benefit:

- start with controlled plain text and typography;
- use Canvas to propose allocations while retaining actual DOM natural boundaries;
- retain actual DOM validation after insertion;
- define whether a failed proposal retries the normal DOM route or accepts a lower-quality fallback;
- measure the complete path, including eligibility checks, validation and fallbacks.

The measured mismatch rate belongs to its corpus, fonts and browser. It cannot bound all supported CSS or future font changes. On a marker-heavy page, faster measurement also leaves the final rendering cost.

## 7. Native: adopt first, then remove repeated work

**Do not merge the aggressive rewrites as bundles.** The report supplies good reasons to reject the Android equivalence claim. The available main confirms that full layout, round-by-round variants and final checks carry real correctness responsibilities.

The Swift prototype was not reviewed on Apple hardware here. Similar risky assumptions deserve the same scrutiny, but Android counterexamples are not proof that every Swift change is invalid.

Keep a fast matcher patch separate if it is small and demonstrably equivalent. First measure its share of total cost: if matching occupies 5%, eliminating it entirely can improve total time by only about 1.053×. A much larger matcher-only benchmark does not imply a large reader improvement.

### Specific safe work to measure

**Retain prepared drawing objects in the consuming view.** The current drawing helpers normally rebuild a `CTLine` or `StaticLayout` from a plan. An app can call the helper once per valid plan and retain the result for redraws. That avoids repeated shaping without predicting new widths or changing the layout algorithm. Source: `swift/.../Prose.swift:74–76`, `kotlin/.../Prose.kt:69–71`.

**Avoid repeated whole layout calls.** Cache a completed plan while its effective inputs remain unchanged, coalesce width/font updates, and discard stale background results. This should be owned by the actual view/session before expanding the library's global cache surface.

**Consider immutable candidate analysis only after profiling.** Pure text/style analysis can be reused independently of measured widths, provided its grapheme/version assumptions stay valid. The data structure and lifetime must earn their complexity.

These are opportunities to measure, not new speed promises.

### Several proposed ideas already partly exist

Swift creates a typesetter per paragraph and freezes line ranges. Android creates the initial paragraph layout and bidi object once, rebuilding the remaining slice when a boundary changes. “Work per paragraph” therefore needs a more specific proposal.

Both ports already start gap adjustment with an analytic estimate and then validate measured output. Removing that validation is a different change from avoiding duplicate calculations.

### Cache and threading boundary

Current width caches are scoped to one measurement context within a synchronous call. Text-only keys are valid because that scope fixes the other inputs.

Kotlin's measurer captures the caller's mutable `TextPaint`. For background layout, use a stable caller-owned snapshot or appropriate confinement; use matching settings when drawing. An immutable font descriptor alone is not a complete key for all paragraph and paint behavior.

This is not a newly proved thread-safety bug in ordinary documented use. It is an integration condition that would need an explicit contract before introducing shared cross-call caching.

### API 24+ is a compatibility floor, not uniform feature support

On API 24–28:

- prose and stacked poetry use native paragraph fallback;
- a paired half requiring the ICU bidi check after insertion falls back as documented.

This is explicit in `docs/native-ports.md:13` and implemented at `Prose.kt:130` and `Poetry.kt:48–50`. It is an adoption caveat, not an undisclosed new defect. A consumer must handle `useNativeLayout` correctly.

The adoption trial should use the app's real font and word gaps, source-based copy/search/accessibility, and the native drawing helpers. If the app already owns line breaking, `fitLine` with its actual measurer is the natural first integration seam. Do not feed decorated display strings back into the app's canonical text model.

## 8. Marker representation: a correction and a modest lead

### Grouping by tatweel is already implemented

`src/index.js:389–401` creates one element per insertion offset and puts the entire one-to-six-unit string in its attribute. There is no six-elements-to-one-element coalescing opportunity.

Grouping by word can reduce only words with multiple distinct sites. Those sites interleave original letters; one generated prefix cannot reproduce all positions without moving extensions or replacing the visual word. A full-word presentation layer would take on source mapping, selection, find, bidi and accessibility responsibilities.

In the default-style part of the independent census:

- 451 marker sites rendered 529 tatweel units;
- these occupied 363 decorated word instances;
- even hypothetical one-per-word grouping removes only 88/451, about 19.5%, in this corpus.

That is an illustrative corpus result, not a universal ratio or a valid implementation preserving the distinct positions.

CSS letter spacing also does not provide this library's selected insertion-site policy. CSS Text permits different cursive handling and warns that implementations are not interoperable in this area. It is not a dependable substitute for the current markers. [S4]

### New experiment: remove wrapper boxes with display: contents

The root ran a specifically labeled synthetic dense fixture:

- Chromium 156 on Linux;
- 3,000 words, Noto Naskh Arabic at 24 px;
- 2,500 marker sites created from valid matcher positions;
- fixed marker locations;
- repeated forced layout after alternating width 600/601 px;
- 28 warm timed samples per representation.

| Representation | Median forced-layout time |
| --- | ---: |
| Original inline marker wrappers | 9.75 ms |
| Marker wrappers with `display: contents` | 7.95 ms |
| Plain text, for context | 3.70 ms |

All 3,000 word rectangles matched between inline and contents within 0.02 px at the comparison width. The pooled median for contents was approximately 18.5% lower in this run. The inline batches varied materially (about 9.8 ms initially versus 8.5 ms finally), and contents had substantial outliers. Repeat confirmation is needed to establish the size and consistency of any gain.

Important limits:

- This is synthetic fixed-marker layout, not the library's full `refresh()`.
- The allocator, insertion/removal, style recalculation beyond the exercised path, paint, and real application scheduling are not benchmarked as a complete operation.
- The plain-text paragraph has different wrapping/work; its time is context, not an equivalent-output speedup.
- Cross-browser behavior, marker-rectangle handling, actual screen readers and all controller lifecycle paths remain unverified.
- The shared Linux host and font are not the supplied Mac benchmark environment.
- The first real-allocation sample produced only 230 markers; it was retained as separate evidence rather than presented as the 2,500-marker workload.

This is enough to keep one narrow experiment on the list. It is not enough to change the default CSS. The existing Firefox-specific marker-rectangle filtering in `detectLineRects` makes cross-engine validation especially relevant.

The report's 17–24 ms result is useful measured evidence for its original setup. It is not a universal lower bound for every representation or browser. Any next benchmark should count split source text nodes and generated boxes as well as element count.

## 9. Poem batching needs an explicit input contract

A stylesheet scan for marker names cannot certify generic batching.

Insertion can affect `span`, `:empty`, `:has(*)`, sibling relations, dynamic rules, inaccessible stylesheets or callbacks without a selector naming the marker attribute. The current source and regressions intentionally preserve observable sequencing between hemistichs.

A controlled renderer can have a narrower contract: independent halves, known styling and actual per-half typography. Under that contract batching can be a useful separate experiment while retaining per-half rollback and controller ownership.

Do not build a general CSS dependency analyzer to defend an identical-output claim for arbitrary existing pages. The aggressive scanner was not available to inspect here; this is a limitation of the proposed safety argument, not a reproduced defect in unseen code.

## 10. Process: preserve hard invariants, permit explicit aesthetic changes

The report's equivalence bar is appropriate for changes sold as behavior-preserving. It is too restrictive if applied to an explicitly different visual policy, and too weak if baseline output is the only oracle.

Use two independent gates:

1. **Differential behavior:** exact candidate/allocation/fallback results where equivalence is claimed.
2. **Independent invariants:** canonical text, valid source ranges, grapheme integrity, preserved line membership, bidi/fallback correctness, no new overflow, and supported copy/selection/accessibility behavior.

The new hidden-token bug demonstrates why both are needed: a change can reproduce main exactly and still preserve main's defect.

A stronger corpus should begin with known minimized counterexamples: joiners, marks, mixed scripts, punctuation and bidi controls, near-fit widths, negative spacing, font features, hidden inline material, delayed fonts, and draw/measure disagreement. Use deterministic seeds and save failing input/settings. A small supported-font matrix plus targeted cases is more useful than a large random run whose failed preconditions are invisible.

For speed reports, record cold/warm and end-to-end latency separately, medians and tail behavior, eligibility/fallback rates, allocations/memory, actual font versions, browser/OS and device. Keep focused mechanism probes as such. Never relabel a shaper microbenchmark or a forced-layout probe as application speed.

Aesthetic differences can be accepted deliberately: changed kashida distribution, residual-space balance or a small count difference within a declared mode. Source mutation, changed breaks or unsafe fallback do not become acceptable merely because a divergence rate is small.

## 11. Recommended work order

1. Fix the single-line hidden-token eligibility defect with the focused control-based regression.
2. Make the browser regression fixtures portable with a pinned font and valid setup preconditions.
3. Adopt the native package in one consumer; measure layout, drawing preparation and repeated redraw separately.
4. Add paragraph/page activation in a real web reader, using its existing lifecycle where available.
5. If web rendering still dominates, evaluate the small `display: contents` candidate with full controller and cross-engine checks.
6. Review a point-cap visual experiment in the intended fonts, retaining the default.
7. Revisit a fast matcher or controlled Canvas/batching path only when consumer profiles justify it.

No new Rust core is justified by the evidence in this review. If cross-language maintenance becomes a demonstrated burden, it can be assessed as an architecture choice independently of speed.

## 12. Evidence and reproducibility

The complete durable log is `WORK-LOG.md` in the work directory, with separate `web/`, `native/` and `standards/` logs. The supplied report is preserved as `SOURCE-REPORT.md`.

Key files:

- `web/REVIEW.md`: independent web review before the root's dense representation experiment.
- `native/REVIEW.md`: independent native review and test limitations.
- `standards/NOTES.md`: primary-source research.
- `web/006-browser-review.json`: unchanged browser gates and all 72 corpus results.
- `web/007-additional-probes.json`: hidden-token and font/CSS controls.
- `005-semantics.json`: actual Chromium copy/find/AX results.
- `006-hidden-and-representation.json`: independent hidden reproduction and the initial 230-marker experiment.
- `007-dense-representation.json`: raw timing samples and geometry comparison for the synthetic 2,500-marker fixture.
- `native/N004-kotlin-host-tests.txt`: Kotlin host gate output.
- `FINAL-STATE.txt`: final source status and immutable baseline metadata.
- `SHA256SUMS`: evidence checksums.

Runnable probes use the already-installed tooling and original checkout path. For example:

~~~sh
mise exec node@24.22.1 -- node /srv/work-logs/ar-justify-review-20261206-060341/semantics-probe.mjs
mise exec node@24.22.1 -- node /srv/work-logs/ar-justify-review-20261206-060341/representation-probe.mjs
mise exec node@24.22.1 -- node /srv/work-logs/ar-justify-review-20261206-060341/representation-dense-probe.mjs
mise exec node@24.22.1 -- node /srv/work-logs/ar-justify-review-20261206-060341/web/browser-review.mjs
mise exec node@24.22.1 -- node /srv/work-logs/ar-justify-review-20261206-060341/web/additional-probes.mjs
~~~

The small downloadable evidence bundle excludes the archived build checkout, Gradle caches and runtime dependencies. Its reports and JSON preserve the results; rerunning on a different machine requires configuring local Playwright/browser and font paths.

## Primary sources

- **[S1] W3C Arabic & Persian Layout Requirements**, §§7.2.5–7.2.7: [https://www.w3.org/TR/alreq/#h-kashida](https://www.w3.org/TR/alreq/#h-kashida).
- **[S2] WHATWG HTML, Canvas text preparation algorithm**, especially steps 2 and 8: [https://html.spec.whatwg.org/multipage/canvas.html#text-preparation-algorithm](https://html.spec.whatwg.org/multipage/canvas.html#text-preparation-algorithm).
- **[S3] W3C CSS Generated Content Level 3**, §§1.1–1.2, a working draft: [https://www.w3.org/TR/css-content-3/#accessibility](https://www.w3.org/TR/css-content-3/#accessibility).
- **[S4] W3C CSS Text Level 3**, cursive tracking and justification sections: [https://www.w3.org/TR/css-text-3/#cursive-tracking](https://www.w3.org/TR/css-text-3/#cursive-tracking).

Repository findings refer to the inspected 0.2.5 source at `536c27b`. Recommendations and interpretations are identified separately from measured results throughout.
