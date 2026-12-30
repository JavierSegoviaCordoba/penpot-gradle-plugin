// node penpot-tests.mjs <request.json>: draws samples with Compose for web and compares them with
// their pictures of Penpot, without a browser. The request has the program, the cases and where the
// pictures are, and its answer goes to the file `results`.
import fs from 'node:fs'
import { registerHooks } from 'node:module'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { compare } from './penpot-compare.mjs'
import { decode, encode } from './penpot-png.mjs'

const request = JSON.parse(fs.readFileSync(process.argv[2], 'utf8'))
const program = path.dirname(request.program)
const results = []
const missing = new Set()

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
    // The task says which one it was if it never ends. It is written at once, also before an exit
    fs.writeSync(1, `draws ${request.cases[drawn]?.path}\n`)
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
