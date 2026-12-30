# Repository overview

This is a monorepo with two apps that share one data set:
- **web/**: a SvelteKit PWA, published through GitHub Pages on main, with an authorized secondary Hostinger VPS deploy.
- **android/**: a native Kotlin + Jetpack Compose app that uses Material 3 Expressive.

Both apps contain two calculators:
1. A brew-ratio calculator with presets from well-known recipes.
2. A DIY water calculator (four supported salts, one concentrate bottle per salt, base water and blends).

## Repository layout

```
shared/
  data/methods.json      # groups → methods → recipes (steps, temp, grind µm, source, verified)
  data/grinders.json     # grinder models, notation-only models and grind-size descriptors
  data/water.json        # molar masses, 1000 ppm concentrates, water recipes (GH/KH)
  test-vectors/*.json    # input → expected output; BOTH implementations must pass them
  schema/*.schema.json   # JSON Schema 2020-12 contracts for every shipped/read/written file (README: subset, semantics, versions)
  feedback/              # Dial-Feedback: 12 original WAV (audio/), feedback.json (events, waveforms), render.py (not built)
web/                     # SvelteKit 3 + Svelte 5 (runes), adapter-static, @vite-pwa/sveltekit
android/                 # :app (phone) + :wear (watch companion), AGP 9.5.3 (built-in Kotlin 2.5), Gradle 9.7.1, Compose BOM 2026.12 + material3 1.5
.github/workflows/ci.yml # web test/check/build + android tests, debug and release builds; on main, deploys GitHub Pages
```
