import { readFileSync, readdirSync, mkdirSync, writeFileSync } from 'node:fs'
import { extname } from 'node:path'

const read = (path) => readFileSync('dist' + path, 'utf8')
const types = { '.svg': 'image/svg+xml', '.png': 'image/png', '.woff2': 'font/woff2' }
const inline = (path) =>
  'data:' + types[extname(path)] + ';base64,' + readFileSync('dist' + path).toString('base64')
const files = readdirSync('dist/assets')
const get = (prefix) => {
  const file = files.find((f) => f.startsWith(prefix) && f.endsWith('.js'))
  if (!file) throw new Error('Expected a built module starting with ' + prefix)
  return read('/assets/' + file)
}
const assets = Object.fromEntries(
  ['/icon.svg', '/alex.svg', ...readdirSync('dist/covers').map((f) => '/covers/' + f)].map((path) => [
    path,
    inline(path),
  ]),
)
const css = read('/assets/' + files.find((f) => f.endsWith('.css'))).replace(
  /url\(["']?(\/[^)"']+)["']?\)/g,
  (_, url) => (url === '/campus.png' ? 'none' : 'url(' + inline(url) + ')'),
)
const head = read('/index.html').split('<link rel="icon"')[0]
const banner =
  'const campusBytes=Uint8Array.from(atob("' +
  readFileSync('dist/campus.png').toString('base64') +
  '"),c=>c.charCodeAt(0));document.documentElement.style.setProperty("--campus-art","url("+URL.createObjectURL(new Blob([campusBytes],{type:"image/png"}))+")");\n'
const js =
  banner +
  'window.__coolAssets=' +
  JSON.stringify(assets) +
  ';\nwindow.__coolAssets.worker=URL.createObjectURL(new Blob([' +
  JSON.stringify(get('import.worker-')) +
  '],{type:"text/javascript"}));\n' +
  get('index-')
const notices = read('/notices.txt').replaceAll('&', '&amp;').replaceAll('<', '&lt;')
const result =
  head +
  '<title>NTU COOL Companion</title><link rel="icon" href="' +
  assets['/icon.svg'] +
  '">\n<style>' +
  css +
  '</style>\n</head>\n<body><template id="third-party-notices"><pre>' +
  notices +
  '</pre></template><div id="root"></div><noscript>Enable JavaScript to use NTU COOL Companion.</noscript>\n<script type="module">' +
  js.replace(/<\/script/gi, '<\\/script') +
  '</script>\n</body>\n</html>'
mkdirSync('release', { recursive: true })
writeFileSync('release/NTU-COOL.html', result)
console.log('Wrote release/NTU-COOL.html')
