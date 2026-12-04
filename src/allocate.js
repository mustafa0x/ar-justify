export const MAX_TATWEELS_PER_POINT = 6;

export function allocate(candidates, widths, width, widthLimit) {
  const counts = new Map();
  const ordered = [...candidates].sort(
    (left, right) => right.priority - left.priority || right.offset - left.offset,
  );

  // Prefer stronger points within each round, without filling one point first.
  for (let round = 1; round <= MAX_TATWEELS_PER_POINT; round++) {
    for (const candidate of ordered) {
      if ((counts.get(candidate.offset) ?? 0) !== round - 1) continue;
      const previousWidth = widths.get(candidate.variants[round - 1]);
      const nextWidth = widths.get(candidate.variants[round]);
      const addedWidth = nextWidth - previousWidth;
      if (addedWidth <= 0 || width + addedWidth > widthLimit - 0.5) continue;
      counts.set(candidate.offset, round);
      width += addedWidth;
    }
  }
  return counts;
}
