import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { createCoolApi } from './server/cool.mjs'

export default defineConfig({
  plugins: [
    react(),
    {
      name: 'cool-local-api',
      configureServer(server) {
        const api = createCoolApi()
        server.middlewares.use((req, res, next) => {
          if (req.url?.startsWith('/api/')) return api(req, res)
          next()
        })
      },
    },
  ],
  server: { host: '0.0.0.0', port: 3000, strictPort: true },
})
