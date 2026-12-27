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
      // The SPA 404.html is not precached (html becomes clean URLs), so offline navigation falls back to the
      // precached home shell instead; with 404.html here the service worker failed to install (non-precached-url).
      kit: { adapterFallback: undefined },
      manifest: {
        name: 'Dial — Coffee, measured',
        short_name: 'Dial',
        theme_color: '#0a0a0a',
        background_color: '#0a0a0a',
        display: 'standalone',
        icons: [{ src: 'icon.svg', sizes: 'any', type: 'image/svg+xml' }]
      },
        // Globs run in .svelte-kit/output. With no client/ or prerendered/ pattern the plugin adds its own, and the
        // client files then match twice ("Duplicate precache manifest entries found!").
        generateSW: {
          globPatterns: ['client/**/*.{js,css,html,svg,woff2,txt,wav,ico,png,webp,webmanifest}', 'prerendered/**/*.{html,json}'],
          navigateFallback: './'
        }
      }
    )
  ],
  server: { fs: { allow: ['..'] } },
  test: { include: ['src/**/*.test.ts'] }
});
