import { readFileSync, writeFileSync, readdirSync } from 'node:fs'
import { createHash } from 'node:crypto'
import { fileURLToPath } from 'node:url'
import { join, sep } from 'node:path'

const dist = fileURLToPath(new URL('../dist/', import.meta.url))
const files = readdirSync(dist, { recursive: true, withFileTypes: true }).filter(
  (entry) => entry.isFile() && entry.name !== 'sw.js',
)
const hash = createHash('sha256')
const assets = files
  .map((entry) => {
    const path = join(entry.parentPath, entry.name)
    const relative = path.slice(dist.length).split(sep).join('/')
    hash.update(relative)
    hash.update(readFileSync(path))
    return relative === 'index.html' ? '/' : '/' + relative
  })
  .sort()
const template = readFileSync(new URL('./worker.js', import.meta.url), 'utf8')
const version = hash.update(template).digest('hex').slice(0, 15)
const source =
  'const cacheName="cool-static-' + version + '"\nconst assets=' + JSON.stringify(assets) + '\n' + template
writeFileSync(join(dist, 'sw.js'), source)
console.log('Offline shell includes ' + assets.length + ' static files.')
