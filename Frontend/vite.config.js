import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'
import process from 'node:process'

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  const apiBaseUrl = process.env.VITE_API_BASE_URL || env.VITE_API_BASE_URL

  if (mode === 'production' && !apiBaseUrl?.trim()) {
    throw new Error(
      'VITE_API_BASE_URL must be set when building ProcureX for production.'
    )
  }

  return {
    plugins: [react()],
  }
})
