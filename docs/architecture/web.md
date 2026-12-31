# Web

[Documentation index](../index.md). Paths in code spans are relative to the repository root unless scoped explicitly.

## Web (web/)

Commands, run inside `web/`:
```
npm ci
npm test          # vitest: shared vectors + data integrity
npm run check     # svelte-check (types)
npm run build     # static site in web/build (SPA fallback 404.html + service worker)
npm run preview   # serve the build
npm run dev
```

SvelteKit 3 differs from v2, and these points have caused build failures before:
- **There is no `svelte.config.js`.** Kit options (`adapter`, `paths`) are passed to `withPwa(kitOptions, pwaOptions)` in `vite.config.ts`. `withPwa` replaces the old `SvelteKitPWA()` plugin and runs `sveltekit()` internally.
- **`$lib` is gone; use `#lib/...`.** It is a Node subpath import declared in `package.json` `"imports"`. Imports need the real extension, for example `'#lib/data.ts'` or `'#lib/settings.svelte.ts'`. `allowImportingTsExtensions` is on.
- `tsconfig.json` extends `"$app/tsconfig"`.
- The PWA uses `generateSW` (the old `workbox` key is deprecated). `magicast` is a required devDependency for the service-worker build.
- `+layout.ts`: `ssr = false`, `prerender = true`. Pages are prerendered shells for precaching; content renders on the client.
  - The recipe page reads `?id=` from the URL. Do not touch `page.url.searchParams` at module scope in a prerendered route other than `recipe`.
- `BASE_PATH` env sets `paths.base`. CI sets it to `/<repo-name>` for GitHub Pages. Use `resolve()` from `$app/paths` for internal links.

Other conventions:
- State: `web/src/lib/settings.svelte.ts` holds `settings` (localStorage `cc.settings`) and `mine` (custom recipes) as `$state`.
- Own recipes and the brew session live in IndexedDB `dial` (`web/src/lib/db.ts`): one record per recipe id with a revision and a delete tombstone, and the session with a revision. Every write is a transaction that reads the stored record, so a stale tab never writes from memory. `initStorage()` (swiss.svelte.ts, called by the layout, which renders routes only after it) migrates `cc.mine` and `cc.swiss.v1.session`: one transaction copies (existing ids and session kept), a read checks every legacy id has a record (a tombstone counts) and a legacy session is stored, and only then a separate transaction writes the `migrated` marker. A damaged marker, or one whose records are missing, counts as none, so the copy runs again; the legacy keys are kept. Changes are broadcast on BroadcastChannel `dial`; tabs also re-read on focus, pageshow and visibility. A `storage` event from an older client on `cc.mine` is merged (never reviving a deleted id). No IndexedDB → temporary mode banner with an export link; a newer schema in another tab → reload banner.
- Brew signals across tabs: a lease in IndexedDB (`kv` key `clock`, `claimClock`, 3 s, renewed every second, taken at once by the tab that becomes visible, released on close/pagehide) picks the tab that ticks; no Web Locks. The tick advances `signaled` inside the session transaction, so a boundary sounds once even while two tabs briefly both own the clock; a tab that slept or just took over catches up silently.
- Commands (`web/src/lib/commands.ts`, web only) carry the session id, `expectedRevision` and `expectedStep` the tab showed and are applied inside the session transaction: another session is never touched; Next and Finish act only on the shown step (two Next taps for one step move one step); a command made on an older revision acts only on the shown step; Pause/Resume/Finish only change a state they apply to; End always ends the shown session.
- i18n: UI strings live in `web/src/lib/i18n.ts` (`tr(lang, key)`). Recipe strings come from JSON `{pl, en}`.
- Brew session: `web/src/lib/swiss.svelte.ts` keeps favourites, the last started configuration (`cc.swiss.last.v1`) and the session snapshot (IndexedDB) above the routes; favourites use IndexedDB `kv`. `cc.swiss.v1` and `cc.swiss.v1.session` are legacy migration sources; `SessionView.svelte` is the full-screen view (a shallow history entry, so Back returns to the app). Wake lock only while running and visible.
- Sound and haptics (`docs/feedback.md`): every signal goes through `feedback(event, origin, ok, key)` (`sensory.ts`), which asks the pure `decide()` (`feedback.ts`, vectors `shared/test-vectors/feedback.json`). Automatic `step`/`finish` only from the clock tab's `tick()`, keyed `sessionId:signaled|done`; manual commands confirm only in the tab that sent them and only when the stored session changed. Samples are `?url` imports from `shared/feedback/audio` (precached; `wav` is in `globPatterns`). Five switches in `settings` (`touchHaptics`, `uiSounds`, `dialClicks`, `brewSounds`, `brewVibration`); other tabs take switch changes from the `storage` event, never effects. Never close the AudioContext, never emit from rendering, loading or another tab.
- PWA: the layout injects the manifest link and registers the service worker (`virtual:pwa-info`, `virtual:pwa-register`). The navigation fallback is the precached home shell; `404.html` is not precached and made the worker fail to install before.
- Do not use `prompt()`, `alert()` or `confirm()` anywhere. They block browser automation, and the inline inputs fit the design better.
