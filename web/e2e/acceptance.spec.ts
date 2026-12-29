import { readFile } from 'node:fs/promises';
import type { JournalEntry } from '../src/lib/journal';
import { test, expect, type Page, type BrowserContext } from '@playwright/test';

// Reject accidental requests outside the local preview server in every context.
async function localOnly(context: BrowserContext) {
  await context.route('**/*', route => {
    if (new URL(route.request().url()).origin === 'http://127.0.0.1:4173') return route.continue();
    throw new Error(`Non-local request: ${route.request().url()}`);
  });
}

test.beforeEach(async ({ context }) => { await localOnly(context); });

async function onboard(page: Page) {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Czym parzysz?' })).toBeVisible();
  await page.getByRole('checkbox', { name: 'Hario V60', exact: true }).check();
  await page.getByRole('checkbox', { name: 'Chemex', exact: true }).uncheck();
  await page.getByRole('button', { name: 'Dalej', exact: true }).click();
  await expect(page.getByRole('checkbox', { name: /Comandante C40/ }).first()).toBeChecked();
  await page.getByRole('button', { name: 'Dalej', exact: true }).click();
  await page.getByRole('button', { name: 'Zakończ', exact: true }).click();
  await page.getByRole('button', { name: 'Przejdź do aplikacji', exact: true }).click();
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
  await page.locator('#journal-grind').fill('22 klików');
  await page.getByRole('button', { name: `Ocena ${rating}/5`, exact: true }).click();
  await page.getByRole('button', { name: taste, exact: true }).click();
  await page.getByRole('button', { name: 'Zapisz i zakończ', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Zapisano w dzienniku.' })).toBeVisible();
  await page.getByRole('button', { name: 'Gotowe', exact: true }).click();
}

// QA-003 is deliberately one journey: no seeded records and no real-time sleeps.
test('QA-003: cross-domain acceptance, all 25 steps', async ({ page, browser }, testInfo) => {
  const step = (n: number, title: string, run: () => Promise<void>) => test.step(`${n}. ${title}`, run);
  const button = (name: string) => page.getByRole('button', { name, exact: true });
  const stock = async (p: Page, grams: number) => {
    await p.goto('/journal');
    await expect(p.getByRole('button', { name: new RegExp(`E2E Ethiopia.*${grams}`) })).toHaveCount(1);
  };
  const exported = async (p: Page, name: string) => {
    await p.goto('/mine');
    const download = p.waitForEvent('download');
    await p.getByRole('button', { name: 'Eksport JSON', exact: true }).click();
    const path = testInfo.outputPath(name);
    await (await download).saveAs(path);
    return { path, data: JSON.parse(await readFile(path, 'utf8'), (_key, value) => value ?? undefined) };
  };
  let grinderURL = '';
  await page.clock.install({ time: new Date('2026-12-29T10:00:00Z') });
  await step(1, 'Clean app', async () => {
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'Czym parzysz?' })).toBeVisible();
  });
  await step(2, 'Polish and metric', async () => {
    await onboard(page); await page.goto('/settings?s=general');
    await button('Polski').click(); await button('Metryczne').click();
    await expect(button('Metryczne')).toHaveAttribute('aria-pressed', 'true');
  });
  await step(3, '250 g bag', async () => { await addBean(page); await stock(page, 250); });
  await step(4, 'Physical Comandante C40', async () => {
    await page.goto('/settings?s=grinders&g=new');
    await page.locator('#gm').selectOption('c40');
    await page.getByRole('textbox', { name: 'Nazwa', exact: true }).fill('QA C40');
    await button('Dodaj młynek').click(); await expect(page.locator('#g-name')).toHaveValue('QA C40');
    grinderURL = page.url();
  });
  await step(5, 'Calibration revision 2', async () => {
    await page.locator('#g-zero').fill('1'); await button('Zapisz nową kalibrację').click();
    await expect(page.getByRole('heading', { name: 'Kalibracja · 2', exact: true })).toBeVisible();
  });
  await step(6, 'Saved water profile', async () => {
    await page.goto('/water'); await button('Duplikuj').click();
    await page.getByRole('textbox', { name: 'Nazwa', exact: true }).fill('QA Water');
    await button('Zapisz profil').click();
    await expect(page.getByRole('button', { name: /QA Water/ })).toBeVisible();
  });
  await step(7, 'V60 with equipment and water', async () => {
    await recipe(page);
    await page.getByRole('combobox', { name: 'Młynek', exact: true }).selectOption({ label: 'QA C40' });
    await page.getByRole('combobox', { name: 'Woda', exact: true }).selectOption({ label: 'QA Water' });
    await page.getByRole('combobox', { name: 'Ziarno', exact: true }).selectOption({ label: 'E2E Ethiopia' });
  });
  await step(8, '15 g dose', async () => { await dose(page, '15'); });
  await step(9, 'Complete first brew', async () => {
    await start(page); await page.clock.fastForward(180_000); await button('Woda przeszła').click();
  });
  await step(10, 'Save taste and rating', async () => {
    await page.locator('#journal-grind').fill('22 klików');
    await button('Ocena 3/5').click(); await button('zbyt słaby').click(); await button('Zapisz i zakończ').click();
    await expect(page.getByRole('status').filter({ hasText: 'Zapisano w dzienniku.' })).toBeVisible();
    await button('Gotowe').click();
  });
  await step(11, '235 g remaining', async () => { await stock(page, 235); });
  await step(12, 'Apply valid ratio recommendation', async () => {
    await page.getByRole('button', { name: /3\/5/ }).click(); await button('Powtórz z tą zmianą').click();
    await expect(page).toHaveURL(/change=1/);
    await expect(page.getByRole('textbox', { name: 'Proporcja 1:', exact: true })).toHaveValue('15,7');
    await expect(button('Zacznij parzenie')).toBeEnabled();
  });
  await step(13, 'Complete second 15 g brew with recommendation', async () => {
    await expect(page.getByRole('slider', { name: 'Kawa', exact: true })).toHaveValue('15');
    await start(page); await finish(page, 4, 'zrównoważony');
  });
  await step(14, '220 g remaining', async () => { await stock(page, 220); await expect(page.locator('button.entry')).toHaveCount(2); });
  await step(15, 'Compare inputs and outcomes', async () => {
    await button('Porównaj').click();
    await page.getByRole('button', { name: /3\/5/ }).click(); await page.getByRole('button', { name: /4\/5/ }).click();
    await expect(page.getByText('Ocena', { exact: true })).toBeVisible();
    await expect(page.getByText('Proporcja', { exact: true })).toBeVisible();
  });
  const before = await exported(page, 'before.json');
  const [second, first] = before.data.journal as JournalEntry[];
  expect(second.suggestion).toMatchObject({ kind: 'ratio', delta: -1, from: first.id });
  // Acceptance records the target; application is proved by the second brew's stored values.
  expect(second.ratio).toBe(first.ratio - 1);
  expect(second.water).toBe(235);
  expect(second.rating).toBeGreaterThan(first.rating!);
  for (const key of ['beanId', 'grinderId', 'grinderInstanceId', 'calibrationRev', 'dose', 'grind', 'tempC', 'timeSec', 'waterSnapshot'] as const)
    expect(second[key]).toEqual(first[key]);
  await step(16, 'Change calibration to revision 3', async () => {
    await page.goto(grinderURL); await page.locator('#g-zero').fill('2'); await button('Zapisz nową kalibrację').click();
    await expect(page.getByRole('heading', { name: 'Kalibracja · 3', exact: true })).toBeVisible();
  });
  await step(17, 'Change water profile', async () => {
    await page.goto('/water'); await page.getByRole('button', { name: /QA Water/ }).click(); await button('Edytuj').click();
    await page.getByRole('textbox', { name: 'Nazwa', exact: true }).fill('QA Water revised');
    await page.locator('.form input[inputmode=decimal]').first().fill('80');
    await button('Zapisz profil').click();
    await expect(page.getByRole('button', { name: /QA Water revised/ })).toBeVisible();
  });
  await step(18, 'Historical equipment and water unchanged', async () => {
    for (const rating of [3, 4]) {
      await page.goto('/journal'); await page.getByRole('button', { name: new RegExp(`${rating}/5`) }).click();
      await expect(page.locator('dd').filter({ hasText: 'QA C40' })).toContainText('kalibracja 2');
      await expect(page.locator('dd').filter({ hasText: 'QA Water' })).toContainText(/QA Water\s*· r1/);
      await expect(page.locator('dd').filter({ hasText: 'QA Water' })).not.toContainText('revised');
    }
  });
  await step(19, 'Repeat earlier brew', async () => {
    await page.goto('/journal'); await page.getByRole('button', { name: /3\/5/ }).click(); await button('Powtórz bez zmian').click();
    await expect(page.getByRole('slider', { name: 'Kawa', exact: true })).toHaveValue('15');
    await expect(page.getByRole('textbox', { name: 'Proporcja 1:', exact: true })).toHaveValue('16,7');
  });
  await step(20, 'Repeat and export disclosures', async () => {
    await page.locator('button[aria-controls=grind-details]').click();
    await expect(page.getByText(/Kalibracja zmieniona/)).toBeVisible();
    await expect(page.getByText(/Woda.*zmieni|Profil.*zmieni|profil.*zmieni/)).toBeVisible();
    await page.goto('/mine');
    await expect(page.getByText(/ustawień.*ulubionych|ulubionych.*ustawień/)).toBeVisible();
  });
  let backup: Awaited<ReturnType<typeof exported>>;
  await step(21, 'Export portable records', async () => {
    backup = await exported(page, 'acceptance.json');
    expect(backup.data.journal).toEqual(before.data.journal);
    expect(backup.data.journal).toHaveLength(2); expect(backup.data.beans).toHaveLength(1);
    expect(backup.data.grinders).toHaveLength(1); expect(backup.data.water).toHaveLength(1);
    for (const entry of backup.data.journal) {
      expect(entry.calibrationRev).toBe(2); expect(entry.waterSnapshot.name).toBe('QA Water'); expect(entry.brewSnapshot).toBeTruthy();
    }
  });
  const fresh = await browser.newContext({ locale: 'pl-PL', reducedMotion: 'reduce', baseURL: 'http://127.0.0.1:4173' });
  try {
    await localOnly(fresh); const imported = await fresh.newPage();
    await step(22, 'Import into fresh app', async () => {
      await onboard(imported); await imported.goto('/mine');
      await imported.getByLabel('Import JSON', { exact: true }).setInputFiles(backup!.path);
      await expect(imported.getByRole('status')).toContainText('Dodane wpisy w dzienniku: 2');
    });
    await step(23, 'Recovered records and 220 g', async () => {
      await stock(imported, 220); await expect(imported.locator('button.entry')).toHaveCount(2);
      expect((await exported(imported, 'recovered.json')).data).toEqual(backup!.data);
    });
    await step(24, 'Import again', async () => {
      await imported.getByLabel('Import JSON', { exact: true }).setInputFiles(backup!.path);
      await expect(imported.getByRole('status')).toContainText('Dodane wpisy w dzienniku: 0');
    });
    await step(25, 'No duplicates and still 220 g', async () => {
      await stock(imported, 220); await expect(imported.locator('button.entry')).toHaveCount(2);
      expect((await exported(imported, 'reimported.json')).data).toEqual(backup!.data);
    });
  } finally { await fresh.close(); }
});

// QA-003 step 15: missing both inputs is unknown, never evidence of a held control.
test('QA-003 comparison discloses unknown coffee, physical grinder and water inputs', async ({ page }) => {
  await page.clock.install({ time: new Date('2026-12-29T10:00:00Z') });
  await onboard(page);
  for (const rating of [3, 4]) {
    await recipe(page);
    await page.getByRole('button', { name: 'Dodaj do dziennika', exact: true }).click();
    await page.getByRole('button', { name: `Ocena ${rating}/5`, exact: true }).click();
    await page.getByRole('button', { name: 'Zapisz w dzienniku', exact: true }).click();
    await expect(page.getByRole('status').filter({ hasText: 'Zapisano w dzienniku.' })).toBeVisible();
  }
  await page.goto('/journal');
  await page.getByRole('button', { name: 'Porównaj', exact: true }).click();
  await page.getByRole('button', { name: /3\/5/ }).click();
  await page.getByRole('button', { name: /4\/5/ }).click();
  await expect(page.getByText('Ocena', { exact: true })).toBeVisible();
  await expect(page.getByRole('note').filter({ hasText: 'Nieznane dane' })).toContainText('Kawa');
  await expect(page.getByRole('note').filter({ hasText: 'Nieznane dane' })).toContainText('Woda');
  await expect(page.getByText('Tylko model młynka (starszy zapis)', { exact: false })).toBeVisible();
  await expect(page.getByRole('main')).toContainText('Niezidentyfikowana kawa');
});

test('QA-003 comparison discloses mixed inputs rather than an isolated intervention', async ({ page }) => {
  await page.clock.install({ time: new Date('2026-12-29T10:00:00Z') });
  await onboard(page);
  for (const rating of [3, 4]) {
    await recipe(page);
    await dose(page, rating === 3 ? '15' : '16');
    await page.getByRole('button', { name: 'Dodaj do dziennika', exact: true }).click();
    await page.locator('#journal-grind').fill(rating === 3 ? '22 klików' : '21 klików');
    await page.getByRole('button', { name: `Ocena ${rating}/5`, exact: true }).click();
    await page.getByRole('button', { name: 'Zapisz w dzienniku', exact: true }).click();
    await expect(page.getByRole('status').filter({ hasText: 'Zapisano w dzienniku.' })).toBeVisible();
  }
  await page.goto('/journal');
  await page.getByRole('button', { name: 'Porównaj', exact: true }).click();
  await page.getByRole('button', { name: /Mielenie 22 klików/ }).click();
  await page.getByRole('button', { name: /Mielenie 21 klików/ }).click();
  await expect(page.getByRole('note').filter({ hasText: 'Zmieniło się kilka rzeczy naraz' })).toBeVisible();
  await expect(page.getByText('Mielenie', { exact: true })).toBeVisible();
  await expect(page.getByText('Kawa', { exact: true })).toBeVisible();
  await page.goto('/journal');
  test.fail(true, 'Selecting a rating after editing dose and grind must preserve that rating in the saved journal entry.');
  await expect(page.getByRole('button', { name: /3\/5/ })).toHaveCount(1);
});
