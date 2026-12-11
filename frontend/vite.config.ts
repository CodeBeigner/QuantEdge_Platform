import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import path from 'path'

/** Dev-server proxy target (e.g. http://host.docker.internal:8080 when Vite runs in Docker). */
const localPaper = process.env.QUANTEDGE_LOCAL_PAPER === 'true'
const backendTarget = process.env.VITE_BACKEND_URL ?? 'http://localhost:8080'

export default defineConfig({
  envDir: localPaper ? false : undefined,
  plugins: [react(), tailwindcss(), {
    name: 'local-paper-optional-services',
    configurePreviewServer(server) {
      if (!localPaper) return
      server.middlewares.use((req, res, next) => {
        const path = (req.url ?? '').split('?')[0]
        const optional = /^\/(?:api\/(?:risk|budget|research|prediction|calmar|classifier|stacking|v1\/ml)|infrastructure)(?:\/|$)/
        if (!optional.test(path)) return next()
        res.statusCode = 503
        res.setHeader('Content-Type', 'application/json')
        res.end(JSON.stringify({ error: 'This optional service is offline in the local paper workspace' }))
      })
    },
  }],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src'),
    },
  },
  server: {
    port: 3000,
    proxy: {
      '/api/risk': {
        target: 'http://localhost:5002',
        changeOrigin: true,
      },
      '/api/budget': {
        target: 'http://localhost:5002',
        changeOrigin: true,
      },
      '/api/research': {
        target: 'http://localhost:5002',
        changeOrigin: true,
      },
      '/api/prediction': {
        target: 'http://localhost:5002',
        changeOrigin: true,
      },
      '/api/calmar': {
        target: 'http://localhost:5005',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api/, ''),
      },
      '/api/classifier': {
        target: 'http://localhost:5006',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api/, ''),
      },
      '/api/stacking': {
        target: 'http://localhost:5008',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api/, ''),
      },
      '/api/v1/ml': {
        target: 'http://localhost:5001',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api\/v1\/ml/, ''),
      },
      '/infrastructure': {
        target: 'http://localhost:5007',
        changeOrigin: true,
      },
      '/api': {
        target: backendTarget,
        changeOrigin: true,
      },
      '/ws': {
        target: backendTarget,
        ws: true,
      },
      '/actuator': {
        target: backendTarget,
        changeOrigin: true,
      },
      ...(process.env.VITE_ENABLE_LIVE_EXECUTION === 'true' ? {
      '/delta-testnet': {
        target: 'https://cdn-ind.testnet.deltaex.org',
        changeOrigin: true,
        rewrite: (path: string) => path.replace(/^\/delta-testnet/, ''),
        secure: true,
      },
      '/delta-prod': {
        target: 'https://api.india.delta.exchange',
        changeOrigin: true,
        rewrite: (path: string) => path.replace(/^\/delta-prod/, ''),
        secure: true,
      },
      } : {}),
    },
  },
})
