import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import { allocate } from '../src/allocate.js'
import { builtinPatternSet, findKashidaPoints } from '../src/raqim.js'

const fixtures = JSON.parse(readFileSync(new URL('./fixtures/native-parity.json', import.meta.url)))

for (const { text, style, points } of fixtures.candidates) {
  test(`shared points: ${style} ${text}`, () => {
    assert.deepEqual(findKashidaPoints(text, builtinPatternSet(style)), points)
  })
}
for (const { name, points, natural, target, insertions } of fixtures.allocations) {
  test(`shared allocation: ${name}`, () => {
    const widths = new Map()
    const candidates = points.map(({ offset, priority, widths: advances }) => ({
      offset, priority,
      variants: advances.map((width, count) => {
        const key = `${offset}:${count}`
        widths.set(key, width)
        return key
      }),
    }))
    assert.deepEqual(
      [...allocate(candidates, widths, natural, target)].sort(([a], [b]) => a - b)
        .map(([offset, count]) => ({ offset, count })),
      insertions,
    )
  })
}
