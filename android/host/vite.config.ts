import { defineConfig } from 'vite';

export default defineConfig({
  publicDir: 'public',
  css: {
    // Keep this isolated host from inheriting the monorepo's Tailwind PostCSS config.
    postcss: { plugins: [] },
  },
  build: {
    outDir: 'dist',
    emptyOutDir: true,
    target: 'es2022',
  },
});
