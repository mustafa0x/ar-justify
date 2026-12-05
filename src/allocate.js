export const MAX_TATWEELS_PER_POINT = 6;

export function sortCandidates(candidates) {
  return [...candidates].sort(
    (left, right) => right.priority - left.priority || right.offset - left.offset,
  );
}

export function allocateRound(ordered, widths, width, widthLimit, round, counts) {
  const next = [];
  for (const candidate of ordered) {
    if ((counts.get(candidate.offset) ?? 0) !== round - 1) continue;
    const previousWidth = widths.get(candidate.variants[round - 1]);
    const nextWidth = widths.get(candidate.variants[round]);
    const addedWidth = nextWidth - previousWidth;
    if (addedWidth <= 0 || width + addedWidth > widthLimit - 0.5) continue;
    counts.set(candidate.offset, round);
    width += addedWidth;
    next.push(candidate);
  }
  return { active: next, width };
}

export function allocate(candidates, widths, width, widthLimit) {
  const counts = new Map();
  let active = sortCandidates(candidates);

  // Prefer stronger points within each round, without filling one point first.
  for (let round = 1; round <= MAX_TATWEELS_PER_POINT && active.length; round++) {
    ({ active, width } = allocateRound(
      active,
      widths,
      width,
      widthLimit,
      round,
      counts,
    ));
  }
  return counts;
}
