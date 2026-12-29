import { Resvg } from '@resvg/resvg-js'
import { readFileSync, writeFileSync } from 'node:fs'
const svg = readFileSync('public/icon.svg', 'utf8')
for (const [file, width] of [
  ['apple-touch-icon', 180],
  ['icon-192', 192],
  ['icon-512', 512],
  ['maskable', 512],
]) {
  const src = file === 'maskable' ? svg.replace('0 0 100 100', '-10 -10 120 120') : svg
  writeFileSync(
    'public/' + file + '.png',
    new Resvg(src, {
      fitTo: { mode: 'width', value: width },
      background: file === 'maskable' || file.startsWith('apple') ? '#205DE6' : 'transparent',
    })
      .render()
      .asPng(),
  )
}
