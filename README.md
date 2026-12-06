# ar-justify

A small, dependency-free browser library for Arabic kashida justification. It supports ordinary prose and adaptive two-column poetry while keeping the source text unchanged.

![Arabic poetry justified into balanced columns](https://raw.githubusercontent.com/mustafa0x/ar-justify/main/assets/sample.png)

[Try the live Arabic text justifier](https://mustafa0x.github.io/ar-justify/) with prose, poetry, or any plain text.

For the background—from manuscript practice and mechanized composition through Microsoft Word, Internet Explorer, early CSS proposals, and the modern browser gap—see [A history of Arabic text justification](HISTORY.md). For a path toward browser support, see [A proposal for native Arabic justification on the Web](PROPOSAL.md).

## Install

```sh
npm install ar-justify
```

Import the JavaScript and the single stylesheet:

```js
import { justifyArabic, layoutArabicPoem } from "ar-justify";
import "ar-justify/style.css";
```

## Prose

```html
<p id="text" dir="rtl">
  قال العالم لتلميذه إن حسن الكلام ليس في كثرته، ولكن في وضوح معناه.
</p>
```

```js
const controller = justifyArabic(document.querySelector("#text"));

controller.refresh(); // after changing text, width, font, or font size
controller.destroy(); // removes generated markers and restores text-align
```

The final visual line is left natural by default. To justify a single line or the final line too:

```js
justifyArabic(element, { justifyLastLine: true });
```

Candidate placement uses the `simple` style by default. Choose a calligraphic pattern set when the typeface calls for it:

```js
justifyArabic(element, {
  style: "naskh", // "simple" | "naskh" | "nastaliq"
});
```

The analyzer is a JavaScript port of [Raqim Kashida](https://github.com/aliftype/raqim-kashida). It returns every matching insertion point and prioritizes them using Raqim's built-in patterns. `simple` follows newspaper and Microsoft-style rules, while `naskh` and `nastaliq` apply their respective calligraphic rules.

## Poetry

Represent each verse as an explicit pair of hemistichs:

```html
<div id="poem" data-ar-poem data-layout="stacked" dir="rtl">
  <div data-bayt>
    <span data-sadr>عَلَى قَدْرِ أَهْلِ العَزْمِ تَأْتِي العَزَائِمُ</span>
    <span data-ajz>وَتَأْتِي عَلَى قَدْرِ الكِرَامِ المَكَارِمُ</span>
  </div>

  <div data-bayt>
    <span data-sadr>وَتَعْظُمُ فِي عَيْنِ الصَّغِيرِ صِغَارُهَا</span>
    <span data-ajz>وَتَصْغُرُ فِي عَيْنِ العَظِيمِ العَظَائِمُ</span>
  </div>
</div>
```

```js
const controller = layoutArabicPoem(document.querySelector("#poem"));

controller.refresh();
controller.destroy();
```

The poetry adapter:

- measures the longest natural hemistich;
- uses equal-width paired columns while every hemistich still fits;
- reduces optional stretch before abandoning the paired layout;
- stacks the entire poem when two columns no longer fit;
- gives each stacked hemistich its own row, with the sadr aligned to the RTL start edge and the ajz to the opposite edge;
- observes container resizes by default.

Its small option set is:

```js
layoutArabicPoem(poem, {
  gutterEm: 2.5,
  stretchEm: 0.25,
  observe: true,
  style: "simple",
});
```

Set `observe: false` when the application owns refresh timing. The controller exposes read-only `layout` and `metrics` properties.

## Native packages

- **SwiftPM:** Add `.package(url: "https://github.com/mustafa0x/ar-justify", exact: "0.2.5")` and depend on `.product(name: "ArJustify", package: "ar-justify")`.
- **Android:** Add `maven("https://jitpack.io")` to your dependency repositories and use `implementation("com.github.mustafa0x:ar-justify:v0.2.5")`.

If your app already breaks text into lines, use `fitLine` with its drawing font (Swift) or `TextPaint` (Kotlin). Kotlin's `fitLine` also accepts a `LineMeasurer` with separate callbacks for whole-line and word advances; return `null` if a variant can't be measured. The returned `LinePlan.insertions` gives UTF-16 offsets and tatweel counts. Swift's `hardBreaks` regex matches the paragraph separators used by the library, treating CRLF as one separator.

See [Using the native ports](docs/native-ports.md) for prose and poetry layout.

## Performance

Text analysis is reused while the source is unchanged. Widths are measured in batches, cached by typography, and cleared when fonts finish loading. After marker insertion, line stability is rechecked at visual line boundaries instead of remeasuring every word. The poetry observer coalesces resizes into one animation frame and skips refitting when its effective column width did not change.

For long readers, initialize only the rendered pages and call `refresh()` only after a real text, width, or typography change.

## Scope

- Modern browsers with `Intl.Segmenter`; grapheme boundaries follow the browser's Unicode version. Older browsers load safely and skip kashida insertion.
- Pinned Unicode 17 joining data and Raqim's Arabic pattern sets
- Horizontal, non-editable elements; existing inline markup is preserved
- No dependencies, WASM, or build step
- No document scanning or global mutation observer
- No `contenteditable` support

Visible elongations are rendered by empty, `aria-hidden` marker elements. They are not inserted into `textContent`, copied text, or the canonical source string.

Known limitations:
- Text hidden by `visibility:hidden` or `content-visibility:hidden` can still consume kashida budget. Range rectangles can include unpainted text, and excluding whole subtrees can discard visible descendants or layout space.
- Overflow-clipped text can still receive markers, even inside a zero-size container. Range rectangles are unclipped, and positioned descendants can escape the clip.

## Credits

The kashida analyzer and pattern sets are ported from Khaled Hosny's [Raqim Kashida](https://github.com/aliftype/raqim-kashida). See [LICENSE](LICENSE) for attribution and license details.

## Development

```sh
npm test
npm pack
```

For the browser regression gate, install the dev dependencies and Playwright's Chromium once (`npm ci && npx playwright install chromium`; use `install --with-deps chromium` on Linux if system libraries are missing). Run both pages with:

```sh
node scripts/browser.mjs
```
