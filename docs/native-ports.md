# Using the native ports

Install by tag as shown in the [README](../README.md#native-packages), then import `ArJustify` in Swift or use `com.nuqayah.arjustify` on Android (API 24+). For local development, SwiftPM works from either the repository root or `swift/`, and the Android Gradle project is in `kotlin/`. The library targets have no UI framework or Node dependency. The repository [LICENSE](../LICENSE) covers the ports, Raqim rules, and Unicode tables.

- **Prose:** Call `justifyArabic` with the source, available width (points in Swift, pixels in Kotlin), and the drawing font or paint. `ProseOptions` defaults to RTL, the simple style, and natural final lines. Each paragraph range excludes its original separator; empty ranges preserve blank rows.
- **Already-broken lines:** Call `fitLine` with a font or paint, or provide a `LineMeasurer` with separate line and word advances. Line advances must include your actual gaps. Return nil/null for unavailable measurements. This API doesn't break lines or widen gaps; pass whole-word boundaries yourself.
- **Poetry:** Call `layoutArabicPoem` with `Verse(sadr, ajz)` values. In paired mode place the sadr in the right column and the ajz in the left, with the returned column and gutter widths. In stacked mode draw sadr above ajz at the returned RTL edges (start = right, end = left). Each half's ranges refer to that half's string, not the whole poem.

Keep source text for copying, search, and accessibility. Ranges and insertion offsets are half-open UTF-16 coordinates in that source (insertions are positions). Use `makeLine(_:in:font:direction:)` and `CTLineDraw` on Apple, or `makeLineLayout` and `StaticLayout.draw` on Android. Use the same font/paint and base direction as for layout. Position the native line within the available width; the helpers don't place rows or columns. `displayText` gives decorated text and its translated gap ranges if you supply your own renderer. It isn't a replacement for the source. On Apple, use `makeLine` even for undecorated plans: it can carry a contextual Core Text line when a native rewrap would split a grapheme.

If a paragraph says `useNativeLayout`, render the original paragraph with native wrapping and the same direction; do not draw isolated lines. Keep native justification off unless you know it preserves the breaks. Android's glyph availability check can include fallback. If a font produces disconnected tatweels, set `enableKashidas = false` in `ProseOptions` or `PoemOptions`; prose will still widen ordinary word gaps. For already-broken lines a custom measurer can decline unusable word variants.

On Android 9 and earlier (API 24–28), prose and stacked poetry use native wrapping, and paired poetry falls back to native layout for any half that would need the ICU bidi check after kashida insertion. On all Android versions, native paragraph fallback may wrap between a space and a combining mark attached to it; the original text is preserved.

## Local verification

```sh
node --test
node scripts/export-native-data.mjs --check
swift test
(cd kotlin && mise exec java@21 -- ./gradlew test)
```

For Android, set `ANDROID_HOME` or configure the SDK with `kotlin/local.properties`. On a connected Android device run `./gradlew connectedDebugAndroidTest` under `kotlin/` with the same Java. On iOS Simulator, run the Swift package's `ProseTests` and `PoetryTests` with Xcode; select one simulator and use `swift/.build/` for derived data.
