import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// Dev:   `npm run dev` serves the UI on :5173 and proxies /api to the Spring Boot app on :8080.
// Build: `npm run build` writes into Spring Boot's static folder, so the jar serves the UI at "/".
export default defineConfig({
  plugins: [react()],
  server: { proxy: { '/api': 'http://localhost:8080' } },
  build: { outDir: '../src/main/resources/static', emptyOutDir: true },
});
