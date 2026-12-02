import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import process from 'node:process'

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const PORT = parseInt(env.VITE_PORT) || 5173
  const API_URL = env.VITE_API_URL || ''
  const API_PROXY_TARGET = env.VITE_API_PROXY_TARGET || 'http://localhost:8080'

  return {
    plugins: [react()],
    // Existing pages use VITE_API_URL directly. An empty value keeps the
    // production build on the same origin as the Java server.
    define: {
      'import.meta.env.VITE_API_URL': JSON.stringify(API_URL),
    },
    server: {
      port: PORT,
      allowedHosts: ['.ngrok-free.dev', '.ngrok-free.app'],
      proxy: {
        '/api': {
          target: API_PROXY_TARGET,
          changeOrigin: true,
        },
        '/uploads': {
          target: API_PROXY_TARGET,
          changeOrigin: true,
        },
        '/socket.io': {
          target: API_PROXY_TARGET,
          changeOrigin: true,
          ws: true,
        },
      },
    },
  }
})
