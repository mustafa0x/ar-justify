# Backlog

## Waiting on you

- GPT Pro typography review of kashida placement (prompt sent) — act on its findings.
- Confirm whether to start the Diwan Arab pilot on iOS or Android and which reading flow to measure first — [native adoption decision](report-native-ports-and-performance.md#8-open-decisions-and-questions-for-the-reviewer).

## Work in priority order

1. Adopt the native ports in Diwan Arab and measure layout, drawing preparation, and redraw separately — [integration guide](native-ports.md).
2. Activate paragraphs near the viewport in a real web reader using its existing page lifecycle — [performance report](report-native-ports-and-performance.md#outcome).
3. Test `display: contents` markers across engines, including Firefox rect filtering — [line-rect detection](../src/index.js#L321).
4. Compare `maxPointsPerLine` visually in production fonts without changing the default — [performance report](report-native-ports-and-performance.md#8-open-decisions-and-questions-for-the-reviewer).
5. Run the Android tests on an API 24 device or emulator — [native test instructions](native-ports.md#local-verification).
6. Rerun the Swift prose and poetry tests on an iOS simulator — [native test instructions](native-ports.md#local-verification).

## Ideas

- Explore balanced prose line breaking — [design notes](todo/balanced-prose-line-breaking.md).
- Revisit kashida eligibility for `visibility:hidden` and `content-visibility:hidden` without dropping layout space or visible descendants — [known limitations](../README.md#scope).
- Revisit eligibility for overflow-clipped text if there is a reliable check for escaped descendants — [known limitation](../README.md#scope).
