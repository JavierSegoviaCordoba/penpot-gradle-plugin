// How much two pictures differ, without counting how each program blends the pixels of an edge.

/** What a color can be out of the ones of the other picture: 0.03 of each channel. */
const tolerance = 3 * (0.03 * 255) ** 2 + 1e-6

/**
 * How far an edge can be from its place, in pixels. Penpot draws it where the design says, and Compose
 * in the nearest pixel, which is never farther than this. A whole pixel is a fault of the code.
 */
const slack = 0.5

/** If `one` can have the color of a pixel of `other`, with the ones up to `reach` pixels around it. */
function has(one, other, x, y, reach) {
  const { width, height, pixels } = one, at = (y * other.width + x) * 4, stay = 1 - reach
  const left = Math.max(0, x - 1), right = Math.min(width - 1, x + 1)
  const top = Math.max(0, y - 1), bottom = Math.min(height - 1, y + 1)
  let sum = 0
  for (let channel = 0; channel < 3; channel++) {
    const of = (column, row) => pixels[(row * width + column) * 4 + channel]
    let least = 255, most = 0
    for (let row = top; row <= bottom; row++) for (let column = left; column <= right; column++) {
      // The picture moved `reach` to that side: each pixel is a blend of the ones that it covers
      const value = stay * (stay * of(x, y) + reach * of(column, y)) + reach * (stay * of(x, row) + reach * of(column, row))
      if (value < least) least = value
      if (value > most) most = value
    }
    const value = other.pixels[at + channel]
    const out = value < least ? least - value : value > most ? value - most : 0
    sum += out * out
  }
  return sum <= tolerance
}

/**
 * If a pixel can be the same one. An edge in the middle of a pixel blends its two colors, and that can't
 * be undone, so it is enough that one picture, moved up to [slack], gives the color of the other one. And
 * each one has to have the color of the other one beside it, or a line that is only fainter would do.
 */
function matches(penpot, app, x, y) {
  return has(penpot, app, x, y, 1) && has(app, penpot, x, y, 1) &&
    (has(penpot, app, x, y, slack) || has(app, penpot, x, y, slack))
}

/** The part of the pixels that are different, and if none has any other color. */
export function compare(penpot, app) {
  const width = Math.min(penpot.width, app.width), height = Math.min(penpot.height, app.height)
  const total = Math.max(penpot.width, app.width) * Math.max(penpot.height, app.height)
  let different = total - width * height, isIdentical = different === 0
  for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) {
    const i = (y * penpot.width + x) * 4, j = (y * app.width + x) * 4
    if (penpot.pixels[i] === app.pixels[j] && penpot.pixels[i + 1] === app.pixels[j + 1] &&
      penpot.pixels[i + 2] === app.pixels[j + 2]) continue
    isIdentical = false
    if (!matches(penpot, app, x, y)) different++
  }
  return { difference: different / total, isIdentical }
}
