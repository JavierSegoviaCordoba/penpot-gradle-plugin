// node penpot-tests.mjs <request.json>: draws samples with Compose for web and compares them with
// their pictures of Penpot, without a browser. The request has the program, the cases and where the
// pictures are, and its answer goes to the file `results`.
import fs from 'node:fs'
import { registerHooks } from 'node:module'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'
import zlib from 'node:zlib'

const request = JSON.parse(fs.readFileSync(process.argv[2], 'utf8'))
const program = path.dirname(request.program)
const results = []
const missing = new Set()

/** The pixels of a PNG as RGBA. */
function decode(file) {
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

function encode({ width, height, pixels }) {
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

/** What a color can be out of the ones of the other picture: 0.03 of each channel. */
const tolerance = 3 * (0.03 * 255) ** 2 + 1e-6

/** If `one` has, in the place of a pixel of `other` or around it, a color as the one there. */
function has(one, other, x, y) {
  const at = (y * other.width + x) * 4
  const left = Math.max(0, x - 1), right = Math.min(one.width - 1, x + 1)
  const top = Math.max(0, y - 1), bottom = Math.min(one.height - 1, y + 1)
  let sum = 0
  for (let channel = 0; channel < 3; channel++) {
    let least = 255, most = 0
    for (let row = top; row <= bottom; row++) for (let column = left; column <= right; column++) {
      const value = one.pixels[(row * one.width + column) * 4 + channel]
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
 * The part of the pixels that are different. A pixel is right if its color is between the ones that
 * the other picture has in its place and around it, for both pictures: Penpot and Compose can draw
 * the same edge a part of a pixel to a side, which only blends its two colors in another way.
 */
function compare(penpot, app) {
  const width = Math.min(penpot.width, app.width), height = Math.min(penpot.height, app.height)
  const total = Math.max(penpot.width, app.width) * Math.max(penpot.height, app.height)
  let different = total - width * height, isIdentical = different === 0
  for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) {
    const i = (y * penpot.width + x) * 4, j = (y * app.width + x) * 4
    if (penpot.pixels[i] === app.pixels[j] && penpot.pixels[i + 1] === app.pixels[j + 1] &&
      penpot.pixels[i + 2] === app.pixels[j + 2]) continue
    isIdentical = false
    if (!(has(penpot, app, x, y) && has(app, penpot, x, y))) different++
  }
  return { difference: different / total, isIdentical }
}

let skiko, broken, drawn = 0

// What the program asks for, by its names in PenpotTesting.kt
globalThis.penpotTests = {
  cases: () => request.cases.map(it => [it.kind, it.sample, it.width, it.theme ?? '', it.path].join('\t')).join('\n'),
  /** Reads a resource of the program, and gives its size. */
  open(name) {
    try {
      const files = [program, ...request.resources].map(it => path.join(it, name))
      this.bytes = fs.readFileSync(files.find(it => fs.existsSync(it)) ?? files.at(-1))
    } catch (error) {
      // Compose draws nothing in its place, which would be a picture without it
      broken ??= `the resource ${name} can't be read: ${error.message}`
      throw error
    }
    return this.bytes.length
  },
  byte(index) { return this.bytes[index] },
  /** Without a real pause nothing frees the pictures of Skia. */
  pause() {
    if (++drawn % 40 === 0) globalThis.gc?.()
    broken = undefined
    return new Promise(resolve => setImmediate(resolve))
  },
  painted(name, address, width, height) {
    if (broken) return this.failed(name, broken)
    const app = { width, height, pixels: skiko.HEAPU8.subarray(address, address + width * height * 4) }
    const result = compare(decode(path.join(request.pictures, name)), app)
    results.push({ path: name, ...result, isEqual: result.difference <= request.threshold })
    if (result.isIdentical) return
    const file = path.join(request.app, name)
    fs.mkdirSync(path.dirname(file), { recursive: true })
    fs.writeFileSync(file, encode(app))
  },
  failed(name, error) {
    const packages = missing.size && !broken ? `. The npm packages ${[...missing].join(', ')} aren't there` : ''
    results.push({ path: name, isEqual: false, error: error + packages })
  },
  done() {
    fs.writeFileSync(request.results, JSON.stringify(results))
    process.exit(0)
  },
}

// The little that Compose asks of a browser

class PageNode {
  constructor(nodeName) { this.nodeName = nodeName }
  lookupPrefix(uri) { return this.parentNode?.lookupPrefix?.(uri) ?? null }
}
class Text extends PageNode {
  constructor(data) { super('#text'); this.nodeType = 3; this.nodeValue = this.textContent = data; this.childNodes = nodes([]) }
}
class Element extends PageNode {
  constructor(nodeName, attributes, parent) {
    super(nodeName)
    Object.assign(this, { nodeType: 1, nodeValue: null, attributes, parentNode: parent, children: [] })
    const [name, prefix] = nodeName.split(':').reverse()
    this.localName = name
    this.namespaceURI = this.uri(prefix)
    this.childNodes = nodes(this.children)
  }
  uri(prefix) { return this.attributes.get(prefix ? `xmlns:${prefix}` : 'xmlns') ?? this.parentNode?.uri?.(prefix) ?? null }
  lookupPrefix(uri) {
    for (const [name, value] of this.attributes) if (value === uri && name.startsWith('xmlns:')) return name.slice(6)
    return super.lookupPrefix(uri)
  }
  getAttribute(name) { return this.attributes.get(name) ?? null }
  getAttributeNS(uri, local) {
    for (const [name, value] of this.attributes) {
      const [end, prefix] = name.split(':').reverse()
      if (end === local && (prefix ? this.uri(prefix) : null) === (uri || null)) return value
    }
    return ''
  }
  get textContent() { return this.children.map(it => it.textContent).join('') }
}
class Document extends PageNode {}
const nodes = list => ({ get length() { return list.length }, item: index => list[index] ?? null })

/** Reads the XML of the vectors: elements, attributes and texts. */
class DOMParser {
  parseFromString(xml) {
    const page = new Document('#document'), entities = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'" }
    const plain = text => text.replace(/&(#x?)?(\w+);/g, (all, number, name) =>
      number ? String.fromCodePoint(parseInt(name, number === '#x' ? 16 : 10)) : entities[name] ?? all)
    const open = []
    const parts = /<\?[\s\S]*?\?>|<!--[\s\S]*?-->|<!\[CDATA\[([\s\S]*?)\]\]>|<\/([^\s>]+)\s*>|<([^\s/>]+)((?:\s+[^\s=]+\s*=\s*(?:"[^"]*"|'[^']*'))*)\s*(\/?)>|([^<]+)/gy
    while (parts.lastIndex < xml.length) {
      const part = parts.exec(xml)
      if (!part) throw Error('A vector of the design is not valid XML')
      const [, cdata, close, name, attributes, isEmpty, text] = part, parent = open.at(-1)
      if (close && open.pop()?.nodeName !== close) throw Error(`A vector of the design has a wrong </${close}>`)
      if (cdata ?? text) parent?.children.push(new Text(cdata ?? plain(text)))
      if (!name) continue
      const all = new Map([...attributes.matchAll(/([^\s=]+)\s*=\s*(?:"([^"]*)"|'([^']*)')/g)].map(it => [it[1], plain(it[2] ?? it[3])]))
      const element = new Element(name, all, parent ?? page)
      if (parent) parent.children.push(element)
      else page.documentElement = element
      if (!isEmpty) open.push(element)
    }
    page.childNodes = nodes(page.documentElement ? [page.documentElement] : [])
    return page
  }
}
Object.assign(globalThis, {
  Node: PageNode, Text, Element, Document, DOMParser,
  window: globalThis,
  addEventListener() {}, removeEventListener() {},
  matchMedia: () => ({ matches: false, addEventListener() {}, removeEventListener() {}, addListener() {} }),
  location: { origin: 'file://', href: 'file:///', pathname: '/' },
  /** What Skia is read with. */
  XMLHttpRequest: class {
    open(_, url) { this.url = url }
    send() {
      const bytes = fs.readFileSync(fileURLToPath(this.url))
      Object.assign(this, { status: 200, response: bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.length) })
      this.onload()
    }
  },
  fetch: url => { throw Error(`A sample asks for ${url}, and the tests have no network`) },
})
// The same language in every computer
Object.defineProperty(globalThis, 'navigator', {
  value: { language: 'en-US', languages: ['en-US'], platform: 'node', userAgent: 'node' },
})
console.info = console.warn = () => {}

// A library can name a package of npm that nothing of what is drawn uses
registerHooks({
  resolve(name, context, next) {
    try {
      return next(name, context)
    } catch (error) {
      if (error.code !== 'ERR_MODULE_NOT_FOUND' || /^[./]|^\w+:/.test(name)) throw error
      missing.add(name)
      return { url: 'data:text/javascript,', shortCircuit: true }
    }
  },
})

skiko = await (await import(pathToFileURL(path.join(program, 'skiko.mjs')).href)).awaitSkiko
await import(pathToFileURL(request.program).href)
