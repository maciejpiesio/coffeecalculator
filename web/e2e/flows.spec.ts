import { readFile } from 'node:fs/promises';
import { test, expect, type Page, type BrowserContext } from '@playwright/test';

// Reject accidental requests outside the local preview server in every context.
async function localOnly(context: BrowserContext) {
  await context.route('**/*', route => {
    if (new URL(route.request().url()).origin === 'http://127.0.0.1:4173') return route.continue();
    throw new Error(`Non-local request: ${route.request().url()}`);
  });
}

test.beforeEach(async ({ context }) => { await localOnly(context); });

async function onboard(page: Page, english = false) {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Czym parzysz?' })).toBeVisible();
  await page.getByRole('checkbox', { name: 'Hario V60', exact: true }).check();
  await page.getByRole('checkbox', { name: 'Chemex', exact: true }).uncheck();
  await page.getByRole('button', { name: 'Dalej', exact: true }).click();
  await page.getByRole('checkbox', { name: /KINGrinder K6/ }).check();
  await page.getByRole('button', { name: 'Dalej', exact: true }).click();
  if (english) await page.getByRole('button', { name: 'English', exact: true }).click();
  await page.getByRole('button', { name: english ? 'Finish' : 'Zakończ', exact: true }).click();
  await page.getByRole('button', { name: english ? 'Go to the app' : 'Przejdź do aplikacji', exact: true }).click();
}

async function recipe(page: Page) {
  await page.goto('/recipe?id=v60-hoffmann-1cup');
  await expect(page.getByRole('button', { name: 'Zacznij parzenie', exact: true })).toBeVisible();
}

async function dose(page: Page, grams: string) {
  await page.getByRole('button', { name: /^Wpisz wartość: Kawa/ }).click();
  await page.getByRole('textbox', { name: 'Kawa g', exact: true }).fill(grams);
  await page.getByRole('textbox', { name: 'Kawa g', exact: true }).press('Enter');
  await expect(page.getByRole('slider', { name: 'Kawa', exact: true })).toHaveValue(grams);
}

async function addBean(page: Page) {
  await page.goto('/journal');
  await page.getByRole('button', { name: 'Dodaj kawę', exact: true }).click();
  await page.getByRole('textbox', { name: 'Nazwa kawy', exact: true }).fill('E2E Ethiopia');
  await page.getByText('Śledź, ile zostało', { exact: true }).click();
  await page.getByLabel('Waga w opakowaniu (g)', { exact: true }).fill('250');
  await page.getByRole('button', { name: 'Zapisz kawę', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'E2E Ethiopia', exact: true })).toBeVisible();
}

async function start(page: Page) {
  await page.getByRole('button', { name: 'Zacznij parzenie', exact: true }).click();
  await page.getByRole('button', { name: 'Start', exact: true }).click();
  await page.clock.fastForward(4000);
  await expect(page.getByRole('button', { name: 'Pauza', exact: true })).toBeVisible();
}

async function finish(page: Page, rating = 3, taste = 'zbyt kwaśny') {
  await page.clock.fastForward(180_000);
  await page.getByRole('button', { name: 'Woda przeszła', exact: true }).click();
  await page.getByRole('button', { name: `Ocena ${rating}/5`, exact: true }).click();
  await page.getByRole('button', { name: taste, exact: true }).click();
  await page.getByRole('button', { name: 'Zapisz i zakończ', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Zapisano w dzienniku.' })).toBeVisible();
  await page.getByRole('button', { name: 'Gotowe', exact: true }).click();
}

test('Polish onboarding chooses equipment and grinder and persists across reload', async ({ page }) => {
  await onboard(page);
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Czym parzysz?' })).toHaveCount(0);
  await page.goto('/settings?s=methods');
  await expect(page.getByRole('checkbox', { name: 'Hario V60', exact: true })).toBeChecked();
  await expect(page.getByRole('checkbox', { name: 'Chemex', exact: true })).not.toBeChecked();
  await page.goto('/settings?s=grinders');
  await expect(page.getByRole('checkbox', { name: /KINGrinder K6/ })).toBeChecked();
});

test('English smoke', async ({ page }) => {
  await onboard(page, true);
  await page.goto('/recipe?id=v60-hoffmann-1cup');
  await expect(page.getByRole('button', { name: 'Start brewing', exact: true })).toBeVisible();
  await expect(page.getByRole('slider', { name: 'Coffee', exact: true })).toBeVisible();
});

test('dose ring drag and typing; pause, resume, next, restore and finish a brew', async ({ page }) => {
  await onboard(page);
  await recipe(page);
  const slider = page.getByRole('slider', { name: 'Kawa', exact: true });
  const before = await slider.inputValue();
  // The ring is intentionally aria-hidden; its visible dial-value button locates the gesture surface.
  const ring = page.getByRole('button', { name: /^Wpisz wartość: Kawa/ }).locator('../..').locator(':scope > svg');
  const box = (await ring.boundingBox())!;
  await page.mouse.move(box.x + box.width / 2, box.y + 12);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width - 12, box.y + box.height / 2, { steps: 12 });
  await page.mouse.up();
  await expect(slider).not.toHaveValue(before);
  await dose(page, '15');
  await page.clock.install();
  await start(page);
  await page.getByRole('button', { name: 'Pauza', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Wznów', exact: true })).toBeVisible();
  const paused = await page.getByRole('progressbar').getAttribute('aria-valuenow');
  await page.clock.fastForward(30_000);
  await expect(page.getByRole('progressbar')).toHaveAttribute('aria-valuenow', paused!);
  await page.getByRole('button', { name: 'Wznów', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Pauza', exact: true })).toBeVisible();
  const activeStep = page.getByRole('list', { name: 'Kroki', exact: true }).locator('[aria-current=step]');
  const firstStep = await activeStep.innerText();
  await page.getByRole('button', { name: 'Następny krok', exact: true }).click();
  await expect(activeStep).not.toHaveText(firstStep);
  // The one red rule glides to the new current row and settles on it.
  const marker = page.locator('.steps .marker');
  await expect.poll(async () => { const [m, r] = [await marker.boundingBox(), await activeStep.boundingBox()]; return m && r ? Math.round(Math.abs(m.y - r.y) + Math.abs(m.height - r.height)) : -1; }).toBe(0);
  const stepBeforeReload = await activeStep.innerText();
  await page.reload();
  await expect(page.getByRole('button', { name: 'Wróć do parzenia', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Wróć do parzenia', exact: true }).click();
  await expect(activeStep).toHaveText(stepBeforeReload);
  await finish(page);
  await page.goto('/journal');
  await expect(page.getByRole('button', { name: /3\/5/ })).toHaveCount(1);
});

test('250 g bag, two 15 g brews, journal repeat, recommendation and comparison', async ({ page }) => {
  await onboard(page);
  await addBean(page);
  await recipe(page);
  await dose(page, '15');
  await page.getByRole('combobox', { name: 'Ziarno', exact: true }).selectOption({ label: 'E2E Ethiopia' });
  const originalRatio = await page.getByRole('textbox', { name: 'Proporcja 1:', exact: true }).inputValue();
  await page.clock.install();
  await start(page);
  await finish(page, 3, 'zbyt słaby');
  await page.goto('/journal');
  await expect(page.getByRole('button', { name: /E2E Ethiopia.*235/ })).toBeVisible();
  await page.getByRole('button', { name: /3\/5/ }).click();
  const recommendation = page.getByRole('button', { name: 'Powtórz z tą zmianą', exact: true });
  await expect(recommendation).toBeVisible();
  await recommendation.click();
  await expect(page).toHaveURL(/change=1/);
  await expect(page.getByRole('textbox', { name: 'Proporcja 1:', exact: true })).not.toHaveValue(originalRatio);
  await expect(page.getByRole('button', { name: 'Zacznij parzenie', exact: true })).toBeEnabled();
  await page.goto('/journal');
  await page.getByRole('button', { name: /3\/5/ }).click();
  await page.getByRole('button', { name: 'Powtórz bez zmian', exact: true }).click();
  await expect(page.getByRole('slider', { name: 'Kawa', exact: true })).toHaveValue('15');
  await start(page);
  await finish(page, 4, 'zbyt słaby');
  await page.goto('/journal');
  await expect(page.getByRole('button', { name: /E2E Ethiopia.*220/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /[34]\/5/ })).toHaveCount(2);
  await page.getByRole('button', { name: /4\/5/ }).click();
  await expect(page.getByText('zbyt słaby', { exact: true })).toBeVisible();
  await page.goto('/journal');
  await page.getByRole('button', { name: 'Porównaj', exact: true }).click();
  await page.getByRole('button', { name: /3\/5/ }).click();
  await page.getByRole('button', { name: /4\/5/ }).click();
  await expect(page.getByText('Ocena', { exact: true })).toBeVisible();
});

test('water profile and physical grinder survive backup export, fresh import and duplicate import', async ({ page, browser }, testInfo) => {
  await onboard(page);
  await page.goto('/water');
  await page.getByRole('button', { name: 'Duplikuj', exact: true }).click();
  await page.getByRole('textbox', { name: 'Nazwa', exact: true }).fill('E2E Water');
  await page.getByRole('button', { name: 'Zapisz profil', exact: true }).click();
  await expect(page.getByRole('button', { name: /E2E Water/ })).toBeVisible();
  await page.goto('/settings?s=grinders&g=new');
  await page.getByRole('textbox', { name: 'Nazwa', exact: true }).fill('E2E C40');
  await page.getByRole('button', { name: 'Dodaj młynek', exact: true }).click();
  // #g-name exists only on the saved grinder's form: leaving earlier can drop the unfinished save (T-132).
  await expect(page.locator('#g-name')).toHaveValue('E2E C40');
  await addBean(page);
  await recipe(page);
  await page.getByRole('combobox', { name: 'Ziarno', exact: true }).selectOption({ label: 'E2E Ethiopia' });
  await page.getByRole('button', { name: 'Dodaj do dziennika', exact: true }).click();
  await page.getByRole('button', { name: 'Ocena 3/5', exact: true }).click();
  await page.getByRole('button', { name: 'zbyt kwaśny', exact: true }).click();
  await page.getByRole('button', { name: 'Zapisz w dzienniku', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Zapisano w dzienniku.' })).toBeVisible();
  await page.goto('/mine');
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Eksport JSON', exact: true }).click();
  const backup = testInfo.outputPath('backup.json');
  await (await download).saveAs(backup);
  const fresh = await browser.newContext({ locale: 'pl-PL', reducedMotion: 'reduce', baseURL: 'http://127.0.0.1:4173' });
  try {
    await localOnly(fresh);
    const imported = await fresh.newPage();
    await onboard(imported);
    await imported.goto('/mine');
    await imported.getByLabel('Import JSON', { exact: true }).setInputFiles(backup);
    await expect(imported.getByRole('status')).toContainText('Dodane wpisy w dzienniku: 1');
    await imported.getByLabel('Import JSON', { exact: true }).setInputFiles(backup);
    await expect(imported.getByRole('status')).toContainText('Dodane wpisy w dzienniku: 0');
    const exported = imported.waitForEvent('download');
    await imported.getByRole('button', { name: 'Eksport JSON', exact: true }).click();
    const roundtrip = testInfo.outputPath('roundtrip.json');
    await (await exported).saveAs(roundtrip);
    // The backup contract treats absent optional fields and null as equivalent.
    const original = JSON.parse(await readFile(backup, 'utf8'), (_key, value) => value ?? undefined);
    expect(original.grinders).toHaveLength(1);
    expect(JSON.parse(await readFile(roundtrip, 'utf8'))).toEqual(original);
    await imported.goto('/journal');
    await expect(imported.getByRole('button', { name: /3\/5/ })).toHaveCount(1);
    await expect(imported.getByRole('button', { name: /E2E Ethiopia.*235/ })).toHaveCount(1);
    await imported.goto('/water');
    await expect(imported.getByRole('button', { name: /E2E Water/ })).toHaveCount(1);
    await imported.goto('/settings?s=grinders');
    await expect(imported.getByRole('link', { name: /E2E C40/ })).toHaveCount(1);
  } finally { await fresh.close(); }
});

test('favourites synchronize across tabs', async ({ page, context }) => {
  await onboard(page);
  await recipe(page);
  const other = await context.newPage();
  await recipe(other);
  await page.getByRole('button', { name: 'Dodaj do ulubionych', exact: true }).click();
  await expect(other.getByRole('button', { name: 'Usuń z ulubionych', exact: true })).toHaveAttribute('aria-pressed', 'true');
});

test('journal saves, edits and deletes synchronize across tabs', async ({ page, context }) => {
  await onboard(page);
  const other = await context.newPage();
  await other.goto('/journal');
  await expect(other.locator('button.entry')).toHaveCount(0);
  await recipe(page);
  await page.getByRole('button', { name: 'Dodaj do dziennika', exact: true }).click();
  await page.getByRole('textbox', { name: 'Notatka', exact: true }).fill('Across tabs');
  await page.getByRole('button', { name: 'Zapisz w dzienniku', exact: true }).click();
  await expect(other.locator('button.entry')).toHaveCount(1);
  await expect(other.locator('button.entry')).toContainText('Across tabs');
  await other.locator('button.entry').click();
  await other.getByRole('textbox', { name: 'Notatka', exact: true }).fill('Edited remotely');
  await other.getByRole('button', { name: 'Zapisz w dzienniku', exact: true }).click();
  await page.goto('/journal');
  await expect(page.locator('button.entry')).toContainText('Edited remotely');
  await other.locator('button.entry').click();
  await other.getByRole('button', { name: 'Usuń', exact: true }).click();
  await other.getByRole('button', { name: 'Usuń', exact: true }).click();
  await expect(page.locator('button.entry')).toHaveCount(0);
});

test('journal show more retains access to every entry and comparisons across pages', async ({ page }) => {
  await onboard(page);
  await recipe(page);
  await page.getByRole('button', { name: 'Dodaj do dziennika', exact: true }).click();
  await page.getByRole('button', { name: 'Zapisz w dzienniku', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Zapisano w dzienniku.' })).toBeVisible();
  await page.evaluate(async () => {
    const db = await new Promise<IDBDatabase>(resolve => { const r = indexedDB.open('dial'); r.onsuccess = () => resolve(r.result); });
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(['journal', 'kv'], 'readwrite'), store = tx.objectStore('journal');
      const read = store.getAll();
      read.onsuccess = () => {
        const base = read.result[0];
        store.clear();
        for (let i = 0; i < 121; i++) {
          const id = `page-${i}`;
          store.put({ ...base, id, entry: { ...base.entry, id, brewedAt: base.entry.brewedAt - i, note: `Row ${i}` } });
        }
        const kv = tx.objectStore('kv'), rev = kv.get('journalRevision');
        rev.onsuccess = () => kv.put(rev.result + 1, 'journalRevision');
      };
      tx.oncomplete = () => resolve(); tx.onabort = () => reject(tx.error);
    });
    db.close();
  });
  await page.goto('/journal');
  await expect(page.locator('button.entry')).toHaveCount(50);
  await page.getByRole('button', { name: 'Porównaj', exact: true }).click();
  await page.locator('button.entry').first().click();
  await page.getByRole('button', { name: 'Pokaż więcej', exact: true }).click();
  await expect(page.locator('button.entry')).toHaveCount(100);
  await expect(page.locator('button.entry').first()).toHaveAttribute('aria-pressed', 'true');
  await page.getByRole('button', { name: 'Pokaż więcej', exact: true }).click();
  await expect(page.locator('button.entry')).toHaveCount(121);
  await expect(page.getByRole('button', { name: 'Pokaż więcej', exact: true })).toHaveCount(0);
  await page.locator('button.entry').last().click();
  await expect(page.locator('button.entry')).toHaveCount(0);
  await page.getByRole('button', { name: 'Wstecz', exact: true }).click();
  await expect(page.locator('button.entry')).toHaveCount(121);
  await page.locator('button.entry').last().click();
  await expect(page.getByRole('textbox', { name: 'Notatka', exact: true })).toHaveValue('Row 120');
});

test('installed PWA reloads offline', async ({ page, context }) => {
  await onboard(page);
  await page.evaluate(async () => { await navigator.serviceWorker.ready; });
  await page.reload();
  await expect.poll(() => page.evaluate(() => !!navigator.serviceWorker.controller)).toBe(true);
  await context.setOffline(true);
  await page.reload();
  await expect(page.getByRole('link', { name: 'Dziennik', exact: true })).toBeVisible();
});

test('open a shared brew link', async ({ page, context }) => {
  await context.grantPermissions(['clipboard-read', 'clipboard-write']);
  await onboard(page);
  await recipe(page);
  await page.getByRole('button', { name: 'Udostępnij', exact: true }).click();
  await page.getByRole('button', { name: 'Kopiuj link', exact: true }).click();
  const link = await page.evaluate(() => navigator.clipboard.readText());
  // Production share URLs retain their encoded payload while tests stay on the preview origin.
  const url = new URL(link);
  await page.goto(url.pathname + url.search + url.hash);
  await expect(page.getByRole('heading', { name: 'V60 na 1 filiżankę', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Otwórz przepis', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Zacznij parzenie', exact: true })).toBeVisible();
});
