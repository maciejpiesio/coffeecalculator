import { mkdtemp, mkdir, writeFile, rm, readFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { chromium, test, expect, type Page } from '@playwright/test';

const routes = ['/', '/?q=v60', '/?m=v60', '/recipe?id=v60-hoffmann-1cup', '/recipe?id=oxo-zuppa-lunga', '/water', '/journal', '/journal?v=stats', '/mine', '/settings',
  ...['general', 'water', 'grinders', 'appearance', 'list', 'sound', 'methods', 'community', 'about'].map(s => `/settings?s=${s}`), '/s#1j.notjson'];

async function fits(page: Page) {
  await page.evaluate(() => document.fonts.ready);
  await expect.poll(() => page.evaluate(() => Math.max(document.documentElement.scrollWidth, ...[...document.querySelectorAll<HTMLElement>('.session')].map(e => e.scrollWidth)))).toBeLessThanOrEqual(360);
}

for (const fontSize of [16, 32]) {
  test(`routes fit 360×780 with Chrome default font ${fontSize}`, async () => {
    const profile = await mkdtemp(join(tmpdir(), 'dial-layout-'));
    await mkdir(join(profile, 'Default'));
    // Chrome's real default font preference survives hydration, unlike an inline root font override.
    await writeFile(join(profile, 'Default', 'Preferences'), JSON.stringify({ webkit: { webprefs: { default_font_size: fontSize } } }));
    const context = await chromium.launchPersistentContext(profile, { channel: 'chromium', headless: true, viewport: { width: 360, height: 780 }, locale: 'pl-PL', reducedMotion: 'reduce', baseURL: 'http://127.0.0.1:4173' });
    try {
      await context.addInitScript(() => localStorage.setItem('cc.settings', JSON.stringify({ onboarded: true, lang: 'pl', theme: 'light', statsPeriod: 'all', countdown: false })));
      const page = await context.newPage();
      await page.goto('/mine');
      await expect(page.locator('input[type=file]').first()).toBeAttached();
      const fixture = JSON.parse(await readFile('../shared/test-vectors/stats-fixture.json', 'utf8'));
      await page.locator('input[type=file]').first().setInputFiles({ name: 'layout.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify({ version: 1, recipes: [], journal: fixture.entries, beans: fixture.beans })) });
      await expect(page.getByRole('status').filter({ hasText: 'Zaimportowano' })).toBeVisible();
      for (const route of routes) {
        await test.step(route, async () => {
          await page.goto(route);
          await expect(page.locator('main')).toBeVisible();
          await expect(page.locator('main h1, main .missing, main [role=alert], main input[type=search]').first()).toBeVisible();
          await expect.poll(() => page.evaluate(() => parseFloat(getComputedStyle(document.documentElement).fontSize))).toBe(fontSize);
          await fits(page);
          if (route === '/journal?v=stats') {
            await page.getByRole('button', { name: 'Pokaż wartości', exact: true }).first().click();
            await fits(page);
          }
        });
      }
      await page.goto('/recipe?id=oxo-zuppa-lunga');
      const warning = page.getByRole('status').filter({ hasText: 'Powyżej 160' });
      const start = page.getByRole('button', { name: 'Zacznij parzenie', exact: true });
      await expect(warning).toBeVisible();
      const w = (await warning.boundingBox())!, b = (await start.boundingBox())!;
      expect(w.y).toBeGreaterThanOrEqual(0);
      expect(w.y + w.height).toBeLessThanOrEqual(b.y);
      expect(b.y + b.height).toBeLessThanOrEqual(780);
      await page.goto('/recipe?id=v60-hoffmann-1cup');
      if (fontSize === 16) {
        await page.getByRole('slider', { name: 'Kawa', exact: true }).focus();
        await page.keyboard.press('Tab');
        await expect(page.getByRole('button', { name: 'Zacznij parzenie', exact: true })).toBeFocused();
      }
      await page.getByRole('button', { name: 'Zacznij parzenie', exact: true }).click();
      await expect(page.getByRole('dialog')).toBeVisible();
      await fits(page);
      if (fontSize === 32) expect(await page.locator('.centre .t-clock').evaluate(e => parseFloat(getComputedStyle(e).fontSize))).toBeGreaterThan(76);
      await expect(page.locator('.steprow .t-label')).toHaveText('Kroki · 5');
      await expect(page.locator('.steprow-item').last().locator('.name')).toHaveText('Odciek');
      await page.clock.install();
      await page.getByRole('button', { name: 'Start', exact: true }).click();
      await expect(page.getByRole('button', { name: 'Pauza', exact: true })).toBeVisible();
      await expect(page.locator('.active-target')).toHaveText(/50 g/);
      await fits(page);
      await page.clock.fastForward(181_000);
      await page.getByRole('button', { name: 'Woda przeszła', exact: true }).click();
      await expect(page.getByLabel('Mielenie', { exact: true })).toHaveValue(/\d+–\d+/);
      const save = page.getByRole('button', { name: 'Zapisz i zakończ', exact: true });
      await expect(save).toBeVisible();
      const saveBox = (await save.boundingBox())!;
      expect(saveBox.y + saveBox.height).toBeLessThanOrEqual(780);
      await fits(page);
      await save.click();
      await expect(page.getByRole('status').filter({ hasText: 'Zapisano w dzienniku.' })).toBeVisible();
      await page.getByRole('button', { name: 'Gotowe', exact: true }).click();
      await page.goto('/journal');
      await page.locator('.entry').first().click();
      await expect(page.locator('.detail')).toBeVisible();
      await expect.poll(async () => (await page.locator('.detail').boundingBox())!.y).toBeGreaterThanOrEqual(0);
      expect((await page.locator('.detail').boundingBox())!.y).toBeLessThan(80);
      await fits(page);
    } finally {
      await context.close();
      await rm(profile, { recursive: true, force: true });
    }
  });
}


test('desktop header shares the content edge and shows full, centred navigation labels', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.addInitScript(() => localStorage.setItem('cc.settings', JSON.stringify({ onboarded: true, lang: 'pl' })));
  await page.goto('/');
  await expect(page.locator('main h1')).toBeVisible();
  await page.evaluate(() => document.fonts.ready);
  expect((await page.locator('.logo').boundingBox())!.x).toBe((await page.locator('main h1').boundingBox())!.x);
  await expect(page.locator('.tabs a')).toHaveCount(5);
  for (const link of await page.locator('.tabs a').all()) {
    const label = link.locator('span'), icon = link.locator('svg');
    expect(await label.evaluate(e => e.scrollWidth <= e.clientWidth)).toBe(true);
    const l = (await label.boundingBox())!, i = (await icon.boundingBox())!;
    expect(Math.abs(l.y + l.height / 2 - i.y - i.height / 2)).toBeLessThan(1);
  }
});
