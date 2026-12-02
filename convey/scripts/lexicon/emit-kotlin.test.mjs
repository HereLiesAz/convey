// node --test convey/scripts/lexicon/
import test from 'node:test'
import assert from 'node:assert/strict'
import { CHUNK_BYTES, decodeKotlin, encodeKotlin, escapeRaw, splitChunks, unescapeRaw } from './emit-kotlin.mjs'

const nasty = [
  '##SYN',
  "1740\t0\tprice rose to $2.90; costs $15,000,000; a $variable and ${braces}",
  '1741\t0\tsays """triple""" quotes and "" pairs and a "',
  '1742\t0\tnon-ascii: café ’ and a backslash \\ and a stray \\$ literal',
  '##LEM',
  'dog\t1740,1741',
  '',
].join('\n')

test('every dollar sign and triple quote is escaped', () => {
  const escaped = escapeRaw(nasty)
  const withoutTemplates = escaped.replaceAll("${'$'}", '').replaceAll("${'\"'}", '')
  assert.ok(!withoutTemplates.includes('$'), 'a bare $ survived')
  assert.ok(!escaped.includes('"""'), 'a raw triple quote survived')
})

test('escaping round-trips exactly', () => {
  assert.equal(unescapeRaw(escapeRaw(nasty)), nasty)
})

test('a blob survives encode then decode, for both kinds', () => {
  for (const kind of ['verb', 'noun']) {
    assert.equal(decodeKotlin(encodeKotlin(kind, nasty)), nasty)
  }
})

test('chunks are cut on line boundaries and stay under the byte limit', () => {
  const lines = []
  for (let i = 0; i < 6000; i++) lines.push(`${i}\t0\tgloss number ${i} with $5 and café`)
  const blob = lines.join('\n') + '\n'
  const chunks = splitChunks(blob)
  assert.ok(chunks.length > 1)
  for (const c of chunks) {
    assert.ok(Buffer.byteLength(escapeRaw(c), 'utf8') <= CHUNK_BYTES)
    assert.ok(c.endsWith('\n'), 'a chunk ended mid-record')
  }
  assert.equal(chunks.join(''), blob)
})

test('an oversized single record is refused instead of emitting an uncompilable constant', () => {
  assert.throws(() => splitChunks('x'.repeat(CHUNK_BYTES + 10)), /over the chunk limit/)
})

test('the emitted file has the shape the loaders expect', () => {
  const out = encodeKotlin('verb', nasty)
  assert.match(out, /^package compose\.conveyance\.internal\n/)
  assert.match(out, /internal object ConveyVerbData \{\n {4}val chunks: Array<String> = arrayOf\(/)
})
