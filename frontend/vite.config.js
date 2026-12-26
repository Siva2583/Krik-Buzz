import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const here = path.dirname(fileURLToPath(import.meta.url));

export default defineConfig({
  plugins: [react()],
  // Explicit inline PostCSS config prevents Vite from walking up to unrelated
  // machine-level configs (for example C:\\postcss.config.mjs).
  css: {
    postcss: {
      plugins: []
    }
  },
  server: {
    host: '0.0.0.0',
    proxy: {
      '/api': { target: 'http://localhost:8080', changeOrigin: true },
      '/ws': { target: 'ws://localhost:8080', ws: true }
    }
  },
  build: {
    outDir: path.resolve(here, '../backend/src/main/resources/static'),
    emptyOutDir: true
  }
});
