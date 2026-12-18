import { withPwa } from '@vite-pwa/sveltekit';
import { defineConfig } from 'vitest/config';
import adapter from '@sveltejs/adapter-static';

export default defineConfig({
  plugins: [
    withPwa(
      {
        // SPA mode: GitHub Pages serves 404.html for unknown paths, which boots the app.
        adapter: adapter({ fallback: '404.html' }),
        paths: { base: (process.env.BASE_PATH ?? '') as '' | `/${string}` }
      },
      {
      registerType: 'autoUpdate',
      kit: { adapterFallback: '404.html' },
      manifest: {
        name: 'Dial — Coffee, measured',
        short_name: 'Dial',
        theme_color: '#0a0a0a',
        background_color: '#0a0a0a',
        display: 'standalone',
        icons: [{ src: 'icon.svg', sizes: 'any', type: 'image/svg+xml' }]
      },
        generateSW: { globPatterns: ['**/*.{js,css,html,svg,woff2,txt}'] }
      }
    )
  ],
  server: { fs: { allow: ['..'] } },
  test: { include: ['src/**/*.test.ts'] }
});
