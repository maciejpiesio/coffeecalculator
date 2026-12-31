# Browser acceptance tests

From `web/`:

```sh
npm ci
npx playwright install chromium
npm run build
npm run e2e
```

The config starts its own production preview on `127.0.0.1:4173`; keep that port free. Build with the default empty `BASE_PATH`. CI builds a separate root-path PWA after the existing web job (whose build uses the GitHub Pages base path).

Each test uses a fresh Chromium context and completes onboarding through the UI. The backup test also imports into a second empty context. Only the favourites test deliberately shares storage between two tabs. Context request routes reject external URLs; no remote fixtures or community downloads are used. Share links keep their real encoded payload but use the local preview origin.

Coverage: Polish onboarding and persisted equipment/grinder selection; English smoke; V60 ring drag and typed dose; start, pause, resume, next step, active-brew reload, finish, rating and taste; journal repeat and offered recommendation; two-entry comparison; 250 → 235 → 220 g inventory; water profile and physical grinder creation; exported backup imported twice with journal, bean, water and grinder preservation; shared-recipe preview and opening; cross-tab favourites; service-worker readiness and offline reload.

Brew time advances with `page.clock`. Assertions wait for committed UI state before navigation or advancing time. There are no sleeps, retries, storage seeding, app source changes, added test IDs, or skipped flows. Optional null fields and absent fields are equivalent under the backup contract. The rated weak brew offers a ratio recommendation; its changed ratio is asserted on the recipe screen before repeating the original brew.

Failure traces and downloaded synthetic backups are written under ignored `test-results/`; CI uploads this directory on failure. Inspect a trace with `npx playwright show-trace test-results/<test>/trace.zip`.
