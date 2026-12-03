import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// MENUCHI admin panel build configuration.
// The backend base URL is injected through VITE_API_BASE_URL (see .env.example);
// no other build-time customization is required.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
  },
  preview: {
    port: 4173,
  },
  build: {
    outDir: 'dist',
    sourcemap: false,
  },
});
