import { createServer } from 'node:http'
import { createReadStream, existsSync, statSync } from 'node:fs'
import { extname, resolve, dirname, sep } from 'node:path'
import { fileURLToPath } from 'node:url'
import { constants, createBrotliCompress } from 'node:zlib'
import { createCoolApi } from './cool.mjs'

const types = {
  '.html': 'text/html; charset=utf-8',
  '.txt': 'text/plain; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.woff2': 'font/woff2',
  '.webmanifest': 'application/manifest+json',
}
const root = resolve(dirname(fileURLToPath(import.meta.url)), '../dist')
if (!existsSync(resolve(root, 'index.html')))
  throw new Error('Build the application with npm run build first.')
const api = createCoolApi()
const server = createServer(async (req, res) => {
  res.setHeader('X-Content-Type-Options', 'nosniff')
  res.setHeader('Referrer-Policy', 'no-referrer')
  res.setHeader('Permissions-Policy', 'camera=(), microphone=(), geolocation=()')
  res.setHeader(
    'Content-Security-Policy',
    "default-src 'self'; object-src 'none'; base-uri 'none'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; worker-src 'self'; frame-src 'none'; form-action 'self'",
  )
  try {
    const url = new URL(req.url, 'http://localhost')
    const path = decodeURIComponent(url.pathname)
    if (path.startsWith('/api/')) return await api(req, res)
    if (req.method !== 'GET' && req.method !== 'HEAD') {
      res.writeHead(405)
      return res.end()
    }
    const target = path === '/' ? 'index.html' : path.slice(1)
    const file = resolve(root, target)
    const extension = extname(file)
    if (
      !file.startsWith(root + sep) ||
      !Object.hasOwn(types, extension) ||
      !existsSync(file) ||
      !statSync(file).isFile()
    ) {
      res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' })
      return res.end('Not found')
    }
    res.setHeader('Content-Type', types[extension])
    res.setHeader(
      'Cache-Control',
      target.startsWith('assets/') ? 'public, max-age=31536000, immutable' : 'no-cache',
    )
    res.setHeader('Vary', 'Accept-Encoding')
    const compress =
      /\bbr\b/.test(req.headers['accept-encoding'] || '') &&
      ['.js', '.css', '.html', '.svg'].includes(extension)
    if (compress) res.setHeader('Content-Encoding', 'br')
    if (req.method === 'HEAD') return res.end()
    const stream = createReadStream(file)
    stream.on('error', () => res.destroy())
    if (compress) {
      const encoder = createBrotliCompress({ params: { [constants.BROTLI_PARAM_QUALITY]: 4 } })
      encoder.on('error', () => res.destroy())
      stream.pipe(encoder).pipe(res)
    } else stream.pipe(res)
  } catch {
    if (!res.headersSent) res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' })
    res.end('Bad request')
  }
})
const port = Number(process.env.PORT || 3000)
const host = process.env.HOST || '0.0.0.0'
server.listen(port, host, () => console.log('NTU COOL Companion is listening on ' + host + ':' + port))
