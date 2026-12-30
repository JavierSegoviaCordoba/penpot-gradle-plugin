// The pictures of the tests, from PNG to pixels and back.
import fs from 'node:fs'
import zlib from 'node:zlib'

/** The pixels of a PNG as RGBA. */
export function decode(file) {
  const png = fs.readFileSync(file)
  const width = png.readUInt32BE(16), height = png.readUInt32BE(20), type = png[25]
  const size = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 }[type]
  if (png[24] !== 8 || png[28]) throw Error(`${file} is a kind of PNG that isn't read`)
  const data = []
  let palette, alpha
  for (let at = 8; at < png.length;) {
    const length = png.readUInt32BE(at), name = png.toString('latin1', at + 4, at + 8)
    const content = png.subarray(at + 8, at + 8 + length)
    if (name === 'IDAT') data.push(content)
    if (name === 'PLTE') palette = content
    if (name === 'tRNS') alpha = content
    at += length + 12
  }
  const rows = zlib.inflateSync(Buffer.concat(data)), row = width * size
  const plain = new Uint8Array(row * height), pixels = new Uint8Array(width * height * 4)
  for (let y = 0, i = 0; y < height; y++) {
    const filter = rows[i++], start = y * row, above = start - row
    for (let x = 0; x < row; x++, i++) {
      const left = x >= size ? plain[start + x - size] : 0, up = y ? plain[above + x] : 0
      let guess = 0
      if (filter === 1) guess = left
      else if (filter === 2) guess = up
      else if (filter === 3) guess = (left + up) >> 1
      else if (filter === 4) {
        const corner = x >= size && y ? plain[above + x - size] : 0, sum = left + up - corner
        const a = Math.abs(sum - left), b = Math.abs(sum - up), c = Math.abs(sum - corner)
        guess = a <= b && a <= c ? left : b <= c ? up : corner
      }
      plain[start + x] = rows[i] + guess
    }
  }
  for (let i = 0, j = 0; i < plain.length; i += size, j += 4) {
    if (type === 3) {
      pixels.set(palette.subarray(plain[i] * 3, plain[i] * 3 + 3), j)
      pixels[j + 3] = alpha?.[plain[i]] ?? 255
    } else {
      pixels[j] = plain[i]
      pixels[j + 1] = plain[i + (size > 2 ? 1 : 0)]
      pixels[j + 2] = plain[i + (size > 2 ? 2 : 0)]
      pixels[j + 3] = size === 4 ? plain[i + 3] : 255
    }
  }
  return { width, height, pixels }
}

const crcs = Uint32Array.from({ length: 256 }, (_, n) => {
  for (let k = 0; k < 8; k++) n = n & 1 ? 0xedb88320 ^ (n >>> 1) : n >>> 1
  return n >>> 0
})

export function encode({ width, height, pixels }) {
  const rows = Buffer.alloc(height * (width * 4 + 1))
  for (let y = 0; y < height; y++) {
    rows.set(pixels.subarray(y * width * 4, (y + 1) * width * 4), y * (width * 4 + 1) + 1)
  }
  const chunk = (name, data) => {
    const out = Buffer.alloc(data.length + 12)
    out.writeUInt32BE(data.length, 0)
    out.write(name, 4, 'latin1')
    out.set(data, 8)
    let crc = ~0
    for (let i = 4; i < data.length + 8; i++) crc = crcs[(crc ^ out[i]) & 255] ^ (crc >>> 8)
    out.writeUInt32BE(~crc >>> 0, data.length + 8)
    return out
  }
  const header = Buffer.alloc(13)
  header.writeUInt32BE(width, 0)
  header.writeUInt32BE(height, 4)
  header.set([8, 6], 8)
  return Buffer.concat([
    Buffer.from('89504e470d0a1a0a', 'hex'), chunk('IHDR', header),
    chunk('IDAT', zlib.deflateSync(rows, { level: 1 })), chunk('IEND', Buffer.alloc(0)),
  ])
}
