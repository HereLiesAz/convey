#!/usr/bin/env node
// Writes the lexicon data blobs in and out of the Kotlin sources that ship them.
//
//   --extract <dir>                 decode ConveyVerbData.kt / ConveyNounData.kt to
//                                   <dir>/verb-data.txt and <dir>/noun-data.txt
//   --emit --verb F --noun F        write F's blobs as Kotlin over the files in the source tree
//   --check --verb F --noun F       decode the committed Kotlin and compare it with F; exit 1 and
//                                   name the first differing line when they differ
//
// Options: --src <dir> overrides the directory holding the two .kt files (defaults to
// convey/src/commonMain/kotlin/compose/conveyance/internal relative to this script).
//
// The blob format is the one the loaders in ConveyVerb.kt / ConveyNoun.kt parse, and the one the
// sibling convey-web pipeline (scripts/lexicon-pipeline.mjs there) writes. No WordNet or VerbNet
// processing happens here: this script is only the Kotlin encoding step, so it can be tested
// without either corpus. See docs/kinetic-text-verb-classification.md for what the blob holds.
//
// Escaping, which is the part an earlier generator got wrong: a Kotlin raw string treats `$`
// followed by an identifier start or `{` as a template, and has no escape for `"""`. Every `$` is
// therefore written as ${'$'} and every run of three quotes is broken up, so no gloss can change
// meaning or fail to compile. Chunks are cut on line boundaries, at most CHUNK_BYTES of UTF-8
// each, well under the JVM's 65535-byte limit for a string constant.

import { readFileSync, writeFileSync, mkdirSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'

export const CHUNK_BYTES = 40000

const FILES = {
  verb: {
    file: 'ConveyVerbData.kt',
    object: 'ConveyVerbData',
    lexicon: 'ConveyVerbLexicon',
    blob: 'verb-data.txt',
    doc: [
      'Source: Princeton WordNet 3.0\'s `index.verb`/`data.verb`/`verb.exc` and the VerbNet 3.3 class',
      'corpus, reduced to a newline-delimited blob (`##SYN`, `##LEM`, `##EXC`, `##REF` sections; the',
      'format is documented in `convey/docs/kinetic-text-verb-classification.md`).',
    ],
  },
  noun: {
    file: 'ConveyNounData.kt',
    object: 'ConveyNounData',
    lexicon: 'ConveyNounLexicon',
    blob: 'noun-data.txt',
    doc: [
      'Source: Princeton WordNet 3.0\'s `index.noun`/`data.noun`/`noun.exc`, reduced to a',
      'newline-delimited blob (`##SYN`, `##LEM`, `##EXC` sections).',
    ],
  },
}

/** A blob as Kotlin source text. Pure, so the tests can call it. */
export function encodeKotlin(kind, blob) {
  const spec = FILES[kind]
  const chunks = splitChunks(blob)
  const body = chunks.map((c) => `        """${escapeRaw(c)}"""`).join(',\n')
  return [
    'package compose.conveyance.internal',
    '',
    '/**',
    ` * Generated data backing [compose.conveyance.${spec.lexicon}] — DO NOT EDIT BY HAND.`,
    ' *',
    ...spec.doc.map((l) => ` * ${l}`),
    ' * Every string chunk below is one slice of that blob, chunked only to stay under the JVM\'s',
    ' * 65535-byte per-string-constant limit. Written by `convey/scripts/lexicon/emit-kotlin.mjs`.',
    ' *',
    ' * Third-party data notices: `convey/docs/THIRD_PARTY_NOTICES.md`.',
    ' */',
    `internal object ${spec.object} {`,
    '    val chunks: Array<String> = arrayOf(',
    body + ',',
    '    )',
    '}',
    '',
  ].join('\n')
}

/** The inverse of [encodeKotlin]'s chunking and escaping: Kotlin source text back to the blob. */
export function decodeKotlin(source) {
  const out = []
  const re = /"""([\s\S]*?)"""(?!")/g
  let m
  while ((m = re.exec(source)) !== null) out.push(unescapeRaw(m[1]))
  return out.join('')
}

// Replacement *functions*, not strings: in a JS replacement string "$'" means "the text after the
// match", so the literal replacement ${'$'} would silently splice the rest of the line into itself.
const DOLLAR = "${'$'}"
const QUOTES = '""${\'"\'}'

export function escapeRaw(text) {
  return text.replace(/\$/g, () => DOLLAR).replace(/"""/g, () => QUOTES)
}

export function unescapeRaw(text) {
  return text.replaceAll(DOLLAR, () => '$').replaceAll(QUOTES, () => '"""')
}

function utf8Length(s) {
  return Buffer.byteLength(s, 'utf8')
}

/** Cuts [blob] on line boundaries into chunks of at most CHUNK_BYTES of *escaped* UTF-8. */
export function splitChunks(blob) {
  const lines = blob.split('\n')
  const chunks = []
  let current = ''
  let size = 0
  lines.forEach((line, i) => {
    const piece = line + (i < lines.length - 1 ? '\n' : '')
    const pieceSize = utf8Length(escapeRaw(piece))
    if (pieceSize > CHUNK_BYTES) throw new Error(`a single record is ${pieceSize} bytes, over the chunk limit`)
    if (size + pieceSize > CHUNK_BYTES && current !== '') {
      chunks.push(current)
      current = ''
      size = 0
    }
    current += piece
    size += pieceSize
  })
  if (current !== '') chunks.push(current)
  return chunks
}

function firstDifference(a, b) {
  const al = a.split('\n')
  const bl = b.split('\n')
  const n = Math.max(al.length, bl.length)
  for (let i = 0; i < n; i++) if (al[i] !== bl[i]) return { line: i + 1, committed: al[i], candidate: bl[i] }
  return null
}

function parseArgs(argv) {
  const opts = {}
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i]
    if (a === '--emit' || a === '--check') opts.mode = a.slice(2)
    else if (a === '--extract') { opts.mode = 'extract'; opts.dir = argv[++i] }
    else if (a.startsWith('--')) opts[a.slice(2)] = argv[++i]
    else throw new Error(`unexpected argument ${a}`)
  }
  return opts
}

function main() {
  const opts = parseArgs(process.argv.slice(2))
  const src = opts.src ?? fileURLToPath(new URL('../../src/commonMain/kotlin/compose/conveyance/internal/', import.meta.url))
  if (opts.mode === 'extract') {
    mkdirSync(opts.dir, { recursive: true })
    for (const [kind, spec] of Object.entries(FILES)) {
      const blob = decodeKotlin(readFileSync(join(src, spec.file), 'utf8'))
      writeFileSync(join(opts.dir, spec.blob), blob, 'utf8')
      console.log(`${kind}: ${blob.split('\n').length} lines -> ${join(opts.dir, spec.blob)}`)
    }
    return
  }
  if (opts.mode === 'emit' || opts.mode === 'check') {
    let failed = false
    for (const kind of ['verb', 'noun']) {
      if (!opts[kind]) throw new Error(`--${kind} <blob file> is required`)
      const candidate = readFileSync(opts[kind], 'utf8')
      const spec = FILES[kind]
      if (opts.mode === 'emit') {
        writeFileSync(join(src, spec.file), encodeKotlin(kind, candidate), 'utf8')
        console.log(`${kind}: wrote ${spec.file}`)
      } else {
        const committed = decodeKotlin(readFileSync(join(src, spec.file), 'utf8'))
        const diff = firstDifference(committed, candidate)
        if (diff) {
          failed = true
          console.error(`${kind}: differs at line ${diff.line}\n  committed: ${diff.committed}\n  candidate: ${diff.candidate}`)
        } else {
          console.log(`${kind}: identical (${committed.split('\n').length} lines)`)
        }
      }
    }
    if (failed) process.exit(1)
    return
  }
  console.error('usage: emit-kotlin.mjs --extract <dir> | --emit --verb F --noun F | --check --verb F --noun F [--src <dir>]')
  process.exit(2)
}

if (process.argv[1] === fileURLToPath(import.meta.url)) main()
