# Typographic review of ar-justify’s kashida placement

**Revision:** `d6da45d0e2f86a740dc6db6ffa71c56d2128f404`  
**Reviewed:** 6 December 2026  
**Durable evidence:** `/srv/work-logs/ar-justify-typography-20261206-071517/`

## Verdict

**The Naskh placement model is credible, but the current distribution policy does not consistently produce competent Naskh justification.** At comfortable measures, especially the 620 px Amiri and Noto Naskh hadith samples, much of the output is restrained and readable. The failures become conspicuous in narrow columns and short half-verses: a small word can become a long bar, several joins within one word can be opened, and every available opportunity can be used before spacing is allowed to share the deficit.

The strongest improvement would be to select and limit elongations at the **word level**, while balancing them with word spacing. Merely changing the default from `simple` to `naskh` would leave the most conspicuous narrow-column problem unresolved.

| Style | Verdict | Recommended disposition |
| --- | --- | --- |
| `simple` | A meaningful basic-joining profile, but too permissive as a universal default for classical Naskh faces. It opens the Allah construction and several relationships that the Naskh profile conserves. | Retain as an explicit choice for simple designs. Recommend `naskh` for the tested classical Naskh faces, together with the distribution changes below. |
| `naskh` | The best foundation of the three for this task. Its pair rules and suppressions make a real difference. The wrapper overuses its opportunities, including weak ones. | Keep and improve. Most high-value changes belong in allocation, with a word-aware treatment of short-word priorities. |
| `nastaliq` | A genuine tailored insertion profile, but not a complete Nastaliq justification system. The requested Noto Nastaliq Urdu builds do not provide useful adjustable growth in the tested controls. | Retain experimentally, label it **“Nastaliq insertion profile”** or `nastaliq-tatweel`, and require a compatible face. Do not promise general Nastaliq composition. |

These are visual judgments about this library and these specimens. They are not a ranking of the inherent quality of the typefaces.

## Evidence and method

I used the pinned source through Playwright 1.61.1 and **one headless Chromium 156.0.8078.4 instance**, reused for all captures and closed afterwards. Fonts were explicitly loaded before layout, from files in the work directory. No system fonts or application source were changed. The main checkout remained clean. The browser lifecycle receipts are in `render/browser-state.json` and `render/browser-closed.json`.

The main matrix contains **60 four-way PNG panels: 240 outputs**. Each panel compares plain CSS justification, `simple`, `naskh`, and `nastaliq`. The same text and font size are used within each comparison.

| Material | Source | Measures |
| --- | --- | --- |
| Fully marked Quranic text | Quran 2:255, Arabic sequence from [Quran.com](https://quran.com/2/255); existing authored tatweel mark seats retained | 260, 420, 620 px |
| Classical prose | Arabic matn of the Gabriel hadith, [Sahih Muslim 8a](https://sunnah.com/muslim:8a), 207 whitespace-delimited tokens | 260, 420, 620 px |
| Modern unvocalised prose | The repository’s mixed Arabic/English technical demo, with short vowel marks removed; English and numerals retained | 260, 420, 620 px |
| Classical poetry | Three Mutanabbi bayts from `/srv/apps/ar-justify/index.html`, beginning عَجِبتُ لِمَن لَهُ قَدٌّ وَحَدٌّ | 560, 900, 1200 px outer containers |

The five main font files are **Noto Naskh Arabic 2.021, Amiri 1.002, Scheherazade New 4.500, Noto Sans Arabic 2.012, and Noto Nastaliq Urdu 3.009**, pinned to Google Fonts commit `4662aa00aa3cbe69de11428b65ead922c2ab9683`. I also checked direct word controls in the official upstream **Noto Nastaliq Urdu 4.000** release. File hashes, sources and licenses are in `fonts/manifest.json` and the font notes.

Paragraph and poetry specimens are 32 px, regular weight, with default font features. Line height is 1.9 for the upright faces and 2.6 for Nastaliq. These are equal CSS sizes, not optically normalised x-heights. Default natural final prose lines were retained. Poetry CSS controls use the same column measure as the library, with last-line word-spacing justification enabled explicitly for comparison.

There are **77 original PNG captures** in total. The additional captures include full hadith pages, 48 px isolated-word stress controls, direct 0/1/3/6-tatweel controls, and two illustrative distribution alternatives. Stress controls force `justifyLastLine:true` into a 214 px box; they expose possible choices and maximum amounts and are clearly labelled. They are not presented as typical prose. The main matrix lays out the full passage, while its overview PNGs show the first six lines. The full-page hadith captures supply later-line evidence.

**Evidence notation:** `│` identifies the insertion join and is not part of the Arabic text. Counts are inserted U+0640 characters at that join. Widths are shaped DOM word bounds, not optical ink-contour measurements. Every original image has matching insertion metadata under `render/results/`. Crops preserve original pixels; labels are added outside them. Coordinate manifests are included.

## How the sources are used

**Documented guidance:** W3C Arabic & Persian Layout Requirements §7.2.5–7 warns about excessive, very long or clustered kashidas, records a preference against multiple kashidas within one word, and recommends combining available justification mechanisms. It distinguishes fixed-width tatweel from more general kashida. This is layout guidance, not a universal pair-by-pair calligraphic law. [S1]

**A named practitioner’s convention:** Mamoun Sakkal’s 2010 presentation gives Naskh placement restrictions, a one-site-per-word approach and priority rules. Some details are internally qualified: its final-Yeh prohibition is followed by a fallback list that includes final Yeh. I therefore do not treat every restriction as a universally binding rule. [S2]

**Implementation precedent:** Microsoft documents high-priority Seen opportunities and low/medium/high justification; Adobe documents selectable kashida lengths. Adobe’s developer guide explicitly says its Arabic and Naskh algorithms insert both kashidas and spaces. These establish configurable, mixed behaviour; they do not prove an exact optimal spacing ratio or justify copying every product decision. [S3–S6]

**This review’s aesthetic judgment:** the particular words that look overextended, the ranking below, and the proposed quality limits are my assessment of the saved specimens. They are labelled as such rather than attributed to W3C or a historical authority.

## Ranked problems and concrete changes

### 1. Short words can absorb a disproportionate amount of the line deficit

**Observed:** in the ordinary 260 px Quran paragraph set in Noto Naskh Arabic, the line containing **وَلَا نَوۡمٞۚ لَّهُۥ مَا فِي** expands **مَا** at **مَ│ا**, Meem–Alef. `naskh` gives this priority-1 opportunity six tatweels. The word grows from **22.70 px to 63.03 px**, or **2.78 times** its natural width. `simple` adds three units here, reaching 42.88 px. The Amiri counterpart also reaches six units: approximately 19.80 px becomes 55.42 px.

![Actual Quran paragraph: the short word ma receives disproportionate stretch](figures/03-short-word.png)

*Figure 1. Noto Naskh Arabic, 32 px, 260 px paragraph. This is a nonfinal line under normal paragraph settings. Source: `matrix-noto-naskh-quran-260`; word starts at source offset 99.*

**Judgment:** the small function word becomes a conspicuous horizontal feature. Plain CSS is loose in this line too; moderate extension plus some spacing is preferable to making this one word carry nearly everything. This is not evidence that Meem–Alef is inherently a bad join. Sakkal’s short-segment rules expressly have Alef/Dal exceptions. [S2]

**Change:** put an expansion penalty and a measured limit on the whole lexical word. Weak priority must mean “use reluctantly,” rather than “use up to six if room remains.” The relevant Naskh opportunity comes from the Meem pair rule at **line 41 of `/srv/apps/ar-justify/src/raqim.js`**. Keep that opportunity; change the policy in **`/srv/apps/ar-justify/src/allocate.js`**, especially the round allocation and six-count cap.

A related priority issue is **بِهِ**, Beh–Heh. The Naskh matrix initially assigns a lower score, but **`* 9 @Heh .` at line 44** promotes **بِ│هِ** to priority 9. In the word control, this very short word is eligible for the maximum extension. Downweight this when the *whole word* is short. Simply guarding line 44 by joined-run length also penalises the useful final **بِ│هِ** segment in **كِتَابِهِ**; the guard sees joined segments, not lexical words. The existing `tokenIndex` in `/srv/apps/ar-justify/src/index.js` supplies the necessary word identity.

### 2. The allocator uses several legal joins within one word

**Observed:** in the actual 260 px Amiri hadith paragraph, **مُحَمَّدًا** is expanded at **مُحَ│مَّدًا** (Hah–Meem, three units) and **مُحَمَّ│دًا** (Meem–Dal, four units). Its width becomes **97.78 px**, from **45.39 px**. This is seven inserted characters in one word despite the nominal cap of six, because the cap applies separately to each point.

![Amiri hadith showing two active extensions in Muhammad](figures/01-multiple-sites.png)

*Figure 2. Actual hadith line, Amiri 32 px, 260 px. Source: `full-amiri-hadith-260`, word offset 517. The compact natural word is visibly opened at two places.*

There is a second ordinary-paragraph example in **كُرۡسِيُّهُ**, Scheherazade New at 420 px:

| Profile | Exact active joins | Added units |
| --- | --- | --- |
| `simple` | كُ│رۡسِيُّهُ; كُرۡسِ│يُّهُ; كُرۡسِيُّ│هُ | 4 + 5 + 4 |
| `naskh` | كُرۡسِ│يُّهُ; كُرۡسِيُّ│هُ | 4 + 5 |

![Several active sites within kursiyyuhu in a real Quran line](figures/01b-three-sites.png)

*Figure 3. Scheherazade New, Quran 420 px, sixth line. Natural word width 68.48 px; simple 105.25 px; Naskh 93.94 px. The full source and counts are in `matrix-scheherazade-quran-420.json`.*

**Judgment:** opening several parts of a word breaks its compact rhythm and gives the line a repetitive, assembled appearance. Not every two-site word looks equally bad, and both opportunities may be sensible individually. The problem is selecting them together without a word-level cost.

**Change:** select one preferred site per lexical word initially. Let a selected, strong site grow moderately before activating a weak second site elsewhere; treat a second site in the same word as an exceptional fallback. In **مُحَمَّدًا**, the current ranking already prefers Meem–Dal, priority 6, to Hah–Meem, priority 3. In **كُرۡسِيُّهُ**, the final-Heh site has priority 9 versus the post-Seen site’s 5. The selector can respect those distinctions.

This is principally a change to `/srv/apps/ar-justify/src/index.js`, where candidates receive `tokenIndex`, and `/srv/apps/ar-justify/src/allocate.js`. Do not solve it by globally deleting either otherwise usable pair from `raqim.js`.

The following illustration removes all but the highest-priority selected site in each word, leaves that site’s existing count unchanged, and lets CSS spacing absorb the difference. It is a manually pruned reference, not a patched or optimised implementation.

![Illustrative one-site-per-word reference beside current Naskh](images/reference-scheherazade-quran-420.png)

*Figure 4. The right panel demonstrates a direction for improvement. It is intentionally conservative: it does not add a word-length limit or choose new line breaks.*

### 3. The default simple profile opens protected or weak relationships in classical Naskh

**Observed:** in Scheherazade New’s ordinary 420 px Quran paragraph, `simple` inserts five units at **ٱللَّ│هُ**, the second Lam–Heh connection in the Allah form. The word grows from **30.55 px to 50.16 px**. Naskh leaves it intact.

![Simple expands the compact Allah form; Naskh preserves it](figures/02-allah-ligature.png)

*Figure 5. First line of `matrix-scheherazade-quran-420`. The difference is visible in ordinary layout, independently of the severe single-word controls.*

**Judgment:** this loses the familiar compact silhouette and makes the divine-name construction look assembled from ordinary letters. The extension remains physically connected. The criticism concerns the chosen typographic relationship, not a claim that text meaning or grapheme data changed. Amiri’s official documentation explicitly describes the special construction and its contextual conditions. [S9]

**Change:** protect the Allah construction, including supported prefixes and marks, in a classical profile. At minimum, avoid opening this Lam–Heh relationship. The responsible simple rule is **`7 {@Heh @Dal} .` at line 21**, with the generic final fallback **`3 * .` at line 17**. Naskh already avoids it through **`{@Kaf @Lam} !` at line 47**. A wholesale post-Lam ban belongs to a conservative Naskh policy; the upstream commentary acknowledges disagreement among calligraphic authorities, so it should not be sold as a universal law. [S7]

The same profile distinction exposes other weak choices and unused alternatives:

| Word | `simple` opportunity | Naskh alternative | Assessment |
| --- | --- | --- | --- |
| الْمُلْكُ | الْمُلْ│كُ, Lam–final Kaf | الْمُ│لْكُ, Meem–Lam | Prefer preserving the Lam–Kaf relationship in these classical faces. |
| خُلُقٌ | خُلُ│قٌ, Lam–final Qaf | خُ│لُقٌ, Khah–Lam | Simple’s final promotion overlooks the earlier opportunity; the conservative Naskh profile suppresses final Qaf. |
| محمود | محم│ود, Meem–Waw | مح│مود, Hah–Meem | A useful interior opportunity is never offered by simple in this word. |
| الْعِلْمُ | الْعِلْ│مُ, Lam–Meem | الْعِ│لْمُ, Ain–Lam | Different internal structure, not merely a different numerical weight. |

![Targeted Amiri controls expose different final and interior choices](figures/02c-alternative-joins.png)

*Figure 6. Explicit stress controls, 48 px and 214 px target. Use these to inspect location, not to claim that six-unit expansion is appropriate.*

The relevant simple rules are **lines 17–21**: a generic final opportunity and final-form promotions, notably **`4 {@Waw @Ain @Qaf @Feh} .`** and **`6 {@Alef @Tah @Lam @Kaf @Gaf} .`**. The Naskh pair matrix offers interior alternatives; **lines 45–47** supply exclusions. The practical recommendation is to use that profile for these faces rather than gradually recreate all of it inside `simple`.

A particularly clean comparison is **صلى** in Noto Naskh’s 260 px hadith. Simple uses **ص│لى ×2** and **صل│ى ×1**, while Naskh uses **ص│لى ×3**. The resulting widths are almost identical, 75.19 and 75.16 px. Naskh preserves the Lam–final-Ya relationship while concentrating stretch after Sad. This demonstrates a meaningful placement difference; it does not require asserting that every extension before final Ya is universally forbidden.

### 4. Six tatweels is a computational limit, not a typographic length limit

**Observed:** direct controls at **مِ│نْ**, 48 px, give the following *actual shaped* increments after six additions:

| Font | Added width | Added em |
| --- | ---: | ---: |
| Noto Naskh Arabic 2.021 | 60.48 px | 1.260 |
| Amiri 1.002 | 53.44 px | 1.113 |
| Scheherazade New 4.500 | 25.45 px | 0.530 |
| Noto Sans Arabic 2.012 | 77.77 px | 1.620 |

![Natural versus six tatweels in four fonts](figures/04-count-is-not-length.png)

*Figure 7. Exact-pixel crops from the direct controls. Counts are identical; physical length is not. Full measurements are in `render/results/direct-*.json`.*

Contextual reshaping also matters. In Amiri’s **مُحَ│مَّدٌ** control, the first insertion changes the word from **57.67 px to 82.78 px**, a **25.11 px jump**. The font coherently unfolds a compact contextual shape. Subsequent increments are smaller. The current allocator already measures candidates; the missing element is a typographic cost for the result it measures.

**Judgment:** a six-count limit can permit an oversized bar in one face while leaving a large deficit in another. “Six” alone is insufficient evidence that a particular word is overextended, but it is also insufficient protection against that outcome.

**Change:** retain a count ceiling as a resource bound if useful, but govern appearance by measured added width in em, whole-word expansion relative to its natural shape, and the change caused by the next insertion. Put that policy beside **`MAX_TATWEELS_PER_POINT` in `/srv/apps/ar-justify/src/allocate.js`**. Do not raise the universal cap merely to make the shorter-advance fonts reach the edge.

### 5. Kashida-only fitting is too restrictive for unequal half-verses

**Observed:** in Amiri’s second ajz, **فَلا يَذَرُ المَطِيَّ بِلا سَنامِ**, Naskh activates six sites across five words. **سَنامِ** is stretched twice: **سَ│نامِ ×2** and **سَن│امِ ×2**. Simple also opens final Ya in **المَطِ│يَّ**. The `nastaliq` profile on Amiri reduces the number of sites but puts three units into **فَ│لا** and three into each of the two sites in **سَنامِ**.

![Actual half-verse comparison](figures/05-poetry-half.png)

*Figure 8. The same 289 px Amiri half-verse measure. Fewer sites alone do not produce a better result; the amount and the word receiving it still matter. The insertion in فَ│لا is before Lam–Alef, not inside it.*

Scheherazade illustrates the opposite failure. Its first sadr, **عَجِبتُ لِمَن لَهُ قَدٌّ وَحَدٌّ**, hits six units at each of **لِمَ│ن**, **قَ│دٌّ**, and **وَحَ│دٌّ**, yet spans only **307.61 px inside a 333 px column**. Other halves come much closer to the edge. This approximately 25 px deficit is visible despite equal CSS column boxes.

![Equal poem boxes with unequal fitted spans](figures/05b-poetry-underfill.png)

*Figure 9. Scheherazade New first sadr. This measures word bounds rather than optical edges.*

**Judgment:** equal paired columns are a sensible presentation option, but kashida-only fitting produces unevenly altered words and sometimes conspicuous residual rags. The first sadr’s repeated extensions in short words are monotonous even where the individual joins are acceptable.

**Change:** retain the paired geometry and gutter, while allowing a mixed fitting policy with limited spacing, measured elongation and a quality-based fallback. The relevant code is **`layoutArabicPoem` in `/srv/apps/ar-justify/src/index.js`**, particularly its column calculation and `justifyLastLine:true` half-verse calls. No additional letter-pair rule alone resolves this.

The library is already restrained about the outer measure: at a 900 px container, actual columns are only **289 px Amiri, 326 px Noto Naskh, 333 px Scheherazade, 361 px Noto Sans, and 303 px Noto Nastaliq**. These are approximately the longest natural half plus 8–9 px, not half of every available page. The difficulty is the intrinsic difference between short and long halves.

![Illustrative mixed fitting of poetry](images/reference-amiri-poetry-900.png)

*Figure 10. An illustrative one-site-per-word reference with spacing enabled. The remaining short-word expansions still need the separate length policy; this is not a finished compositor.*

### 6. The Nastaliq label currently promises more than the tested font path delivers

**Observed:** all three profiles insert zero sites in the Noto Nastaliq Urdu 3.009 modern and poetry captures. The poetry halves consequently retain unequal natural lengths. Direct controls remove allocation from the comparison: at **مِ│نْ, سُ│نَّةٌ, مُحَ│مَّدٌ, الْمُ│لْكُ, and بِ│هِ**, both 3.009 and 4.000 have unchanged shapes and widths at 0, 1, 3 and 6 inserted tatweels.

![Noto Nastaliq direct controls show no adjustable growth](figures/06-nastaliq-no-growth.png)

*Figure 11. The first three direct controls in 3.009. The complete six-row controls and upstream 4.000 comparison are included.*

The exception in the tested 3.009 controls is **اللَّ│هُ**: width changes from 54.34 px to 60.41 px on the first addition as the compact form changes, then stays at 60.41 px for three and six. Version 4.000 remains at 58.67 px throughout. This is a poor foundation for adjustable line fitting, even though it is not a disconnected-bar defect.

**Change:** keep the pattern profile as an experimental, font-dependent option, with a clearer label and compatibility warning. Its **lines 53–62 in `/srv/apps/ar-justify/src/raqim.js`** make meaningful changes: final-Heh priority changes, Seen is promoted, initial Beh is suppressed, and additional thin-stroke relationships are excluded. Inheriting Naskh does not invalidate it. The upstream author explicitly demonstrates tailored Nastaliq insertion with another font; that is evidence that this technique can work in suitable designs. [S7]

The missing capability is broader than pair selection: shape alternatives, curved extension and sometimes isolated-letter elongation are outside this wrapper’s control. I would not remove the profile outright, nor advertise the tested Noto Nastaliq builds as a supported end-to-end justification solution.

## Distribution policy I recommend

Prefer **a small number of well-chosen, moderate elongations**. Neither “one unit everywhere” nor “one very long bar” is a sound general objective. The current round order gives even a weak eligible point one unit before revisiting the best point. Priority therefore determines turn order more than genuine reluctance to use a poor opportunity.

A useful policy would proceed as follows:

1. Protect sensitive constructions and identify compatible opportunities for the selected face/profile.
2. Select one preferred site per lexical word, preserving alternative sites for exceptional fallback.
3. Compare moderate growth at selected sites with modest word-space adjustment. Evaluate actual shaped-word change, not nominal tatweel advance.
4. Penalise excessive whole-word growth, activation of a weak site, a second site in one word, and repeated bars in adjacent lines.
5. Stop when the next change worsens the composition. Offer a small residual rag or a natural setting when acceptable bounds cannot achieve a flush edge.

The global descending logical-offset tie-break should not stand in for visual balance. A near-end tie-break within a word has published precedent, but repeatedly favouring later words across a line is not a paragraph texture policy. Paragraph-level staggering would be a later improvement after the word-level problems are fixed.

There should be **no mandatory fixed percentage split** between kashida and spaces. A font with fine increments, a font that unfolds a ligature on the first insertion, a dense Quran line and an unvocalised news paragraph have different costs. For a first proofing experiment, compare soft extension bounds such as 0.25, 0.5 and 0.75 em with a separate word-expansion penalty. These are proposed tuning probes, not sourced rules or recommended universal defaults.

A fully flush line is desirable only while word forms and spacing remain credible. W3C’s concern with even texture and mixed mechanisms supports evaluating both effects; it does not prescribe a mandatory rag tolerance. [S1] My aesthetic preference is a small controlled rag over another visibly damaging extension. Preserve the current natural last prose line by default.

## Poetry: convention and concentration of stretch

Equal paired half-verse columns are credible and useful. **Kashida-only fitting is not a universal requirement of classical poetry.** Titus Nemeth’s historical discussion of *Kitāb Majmaʿ al-Baḥrayn*, especially Figure 11, documents a two-column verse setting using alternates and curved kashidas, with freer word spacing and occasional flexibility of alignment or column width. That is a concrete historical specimen, not a rule for every period and genre. [S8]

Keep the common measure as a layout target. Concentrate modest extension at the face’s best join in selected words, generally one per word; preserve compact constructions and avoid making every short grammatical word visibly long. Do not force every rhyme word, every last word, or every final tail to carry the stretch merely because it is near the end. If the short half cannot reach the target gracefully, use limited spacing or allow visible slack; stacking at narrow widths remains a sensible option.

The library’s narrow 560 px cases and paired 900/1200 px cases are all saved. The paired layout may have the same internal column width at 900 and 1200 px because it is based on the poem’s natural longest half. That is intentional and typographically preferable to stretching indefinitely with the container.

## Font recommendations

“Safe” below means **sound inserted joins in the tested contexts**, with conservative placement and length. It is not approval of every location selected by the current default.

| Font | Recommendation for inserted U+0640 | Evidence and qualification |
| --- | --- | --- |
| **Noto Naskh Arabic 2.021** | Recommended with `naskh` and word-level restraint | Continuous extenders and coherent marked forms in the inspected prose, Quran, poetry and direct controls. The conspicuous مَا example is excessive allocation. |
| **Amiri 1.002** | Recommended with `naskh` and conservative distribution | Contextual shapes and extenders remain coherent. It supports curved kashida by default; `ss07` disables that feature. Compact shapes can unfold substantially on the first insertion. [S9] |
| **Scheherazade New 4.500** | Recommended with `naskh`, measured length and a mixed fitting fallback | Continuous marked joins; small increments make six units physically modest. The official history documents specialised handling for marks on tatweel. [S10] |
| **Noto Sans Arabic 2.012** | Supported; most appropriate here for modern text, with tighter physical limits | No disconnected or wrong-height extender found. Its relatively long monoline strokes become conspicuous at large counts. |
| **Noto Nastaliq Urdu 3.009 and 4.000** | Do not list as supported adjustable tatweel extenders for this setup | Representative joins absorb repeated additions without growth. Version 3.009 can disturb the Allah form once without providing subsequent elongation. |

I found **no substantiated disconnected or wrong-height tatweel in the four upright fonts**. An unsafe list should not invent such defects merely to fill a category. For Nastaliq, the observed incompatibility is ineffective extension; use an appropriate shaping/justification approach or keep the natural forms.

There is a separate repertoire problem: the Noto Nastaliq 3.009 Quran screenshot contains missing-glyph boxes already in the plain CSS panel, including after **ٱلۡقَيُّومُۚ** and **تَأۡخُذُهُۥ**. Font inspection finds U+06D6, U+06D7, U+06DA, U+06E5 and U+06E6 absent from both tested Nastaliq builds. They are therefore unsuitable as the sole fonts for this fully marked sample without coverage-aware fallback. This should not be attributed to inserted kashida. The coverage script and results are included.

**Detection/warnings:** document tested versions and encourage an explicit font/profile choice. A small contextual probe at 0/1/3 units can identify ineffective growth or large discontinuous shape changes. Glyph presence and nominal advance alone are insufficient: Nastaliq has a U+0640 glyph, yet the shaped response is generally zero here. Runtime measurement cannot reliably certify an attractive join, so keep a visual specimen for new faces. Warn when a known unsupported face or a failed probe is used; avoid claiming a font-family name guarantees all versions, sizes, axes or languages.

## Placement concerns that the evidence does not support

**Lam–Alef:** the tested marked and unmarked لا forms are protected. Simple has an explicit **`@Lam ! @Alef` at line 24**; the other profiles suppress post-Lam insertion more broadly. A point before the Lam in **فَ│لا** or **بِ│لا** is not inside the Lam–Alef construction. I found no basis for a Lam–Alef defect report.

**Vowels and shadda:** the source emits points after complete preceding graphemes, and the marked specimens do not establish a general base/mark split. The shadda-bearing Nun in **سُنَّةٌ** can retain its marks while the word is overextended at two sites. That calls for better distribution, not a blanket prohibition on stretching beside shadda. The severe diagnostic sheets sometimes place high mark stacks near their English labels; those are fixture-label collisions, not paragraph-shaping evidence.

**Quranic mark seats:** preserve authored tatweel used as a mark seat and assess these contexts separately. Amiri’s documentation explicitly describes Quranic small-letter/mark constructions involving tatweel. A rule that rejects every marked tatweel would be inappropriate. [S9]

**Missing opportunities:** simple genuinely misses useful interior choices such as Hah–Meem in **محمود**. The Naskh model already provides many of those alternatives. I did not find evidence strong enough to recommend a blanket relaxation of Naskh’s Lam/Kaf restrictions; disputed or face-specific alternatives should be explicit profiles. Isolated-letter elongation and swash alternatives require capabilities beyond inserting a join character.

## Recommended order of work

First add a lexical-word expansion policy and one-site-per-word selection. Then blend controlled word spacing into allocation, replace the six-count-only appearance limit, and protect sensitive constructions in the classical/default experience. Apply the same quality policy to poetry. Finally clarify the profile names and publish the tested font compatibility table.

The browser evidence supports these changes without rewriting the Naskh rule set wholesale. The original application source was left unchanged for this review.

## Evidence index

- `contact-sheet.html`: small, filterable index of all 60 matrix panels and the focused controls; open from the extracted evidence folder.
- `images/`: 77 original Playwright PNGs, including two full hadith pages.
- `figures/`: 11 selected, labelled crops used in this review, plus coordinate manifest.
- `render/results/`: exact word joins, priorities, inserted counts, word rectangles, generated markup and job receipts.
- `render/corpus.json`: exact source strings and measure list.
- `render/render.html`, `render/render.mjs`, `render/browser-worker.mjs`: the rendering harness. It expects the pinned source archive under `source/`; the evidence README explains recreation. The original repository files are not duplicated into the downloadable bundle.
- `patterns/`: static rule traces, exact source references, independent visual notes and crop manifest.
- `fonts/`: pinned font assets, licenses, hashes, font coverage and visual notes.
- `sources/`: source notes and independent poetry assessment.
- `WORK-LOG.md` and the component logs: durable step-by-step record.

## Sources

**S1.** W3C, [Arabic & Persian Layout Requirements, §7.2](https://www.w3.org/TR/alreq/#h_text_alignment), especially §7.2.5 Kashida, §7.2.6 Tatweel and §7.2.7 Combination of the Mechanisms. Informative layout guidance.

**S2.** Mamoun Sakkal, [Issues in Arabic Typography: Kashidas & Diacritics](https://www.sakkal.com/type/sakkal_on_justification_2010.pdf), presentation at Adobe Systems, 5 November 2010, especially printed pages 19–23. Practitioner-specific restrictions and priority system.

**S3.** Microsoft, [SCRIPT_JUSTIFY enumeration](https://learn.microsoft.com/en-us/windows/win32/api/usp10/ne-usp10-script_justify). Glyph-oriented opportunities and Seen priority.

**S4.** Microsoft, [Text justification](https://learn.microsoft.com/en-us/globalization/fonts-layout/text-justification). Word’s low/medium/high controls and different extension widths.

**S5.** Adobe, [Middle Eastern Scripting Guide](https://developer.adobe.com/indesign/uxp/resources/recipes/rtl/), Kashidas section. Explicit statement that Arabic and Naskh justification algorithms insert both kashidas and spaces.

**S6.** Adobe, [Justify Arabic text with automatic Kashida insertion](https://helpx.adobe.com/indesign/desktop/language-and-proofing/arabic-and-hebrew/justify-arabic-text.html), updated 2 June 2026. None/Short/Medium/Long/Stylistic controls. Its introductory simplification should not be read as overriding the developer guide’s explicit mixed behaviour.

**S7.** Khaled Hosny, [The Kashida question](https://aliftype.com/blog/introducing-raqim-kashida/english), 20 August 2026, and the official annotated [Raqim Kashida patterns](https://github.com/aliftype/raqim-kashida/tree/main/data). Provenance of simple/Naskh/Nastaliq profiles; font-dependent and disputed choices.

**S8.** Titus Nemeth, [On Arabic Justification](https://doi.org/10.3998/3336451.0023.104), *Journal of Electronic Publishing* 23(1), 2020, especially Figures 9–11. Historical mixed-method typography and two-column verse. The original article text was retrieved through the indexed primary DOI page when direct retrieval was unavailable.

**S9.** Alif Type, [Amiri documentation](https://aliftype.com/fonts/amiri/documentation). Allah construction, curved kashida/ss07, and Quranic mark-seat conventions. Its warning about Microsoft Office is product-specific; this review’s compatibility verdict comes from the Chromium captures.

**S10.** SIL, [Scheherazade New version history](https://software.sil.org/scheherazade/history/). Marked-kashida improvements in 3.300 and dagger-alef-on-tatweel support in 4.300; tested file 4.500.

**S11.** Noto, [Noto Nastaliq Urdu releases](https://github.com/notofonts/nastaliq/releases). Exact upstream versions; 4.000 is a major re-engineering. Compatibility findings here are from the saved direct controls, not inferred from release notes.
