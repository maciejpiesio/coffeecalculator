import { test, expect, type Page } from '@playwright/test';
import fixture from '../../shared/test-vectors/stats-fixture.json' with { type: 'json' };

async function openStats(page: Page, at: string, entries: object[]) {
  const cdp = await page.context().newCDPSession(page);
  await cdp.send('Emulation.setTimezoneOverride', { timezoneId: 'UTC' });
  await page.clock.install({ time: new Date(at) });
  await page.goto('/');
  await page.getByRole('button', { name: 'Dalej', exact: true }).click();
  await page.getByRole('button', { name: 'Dalej', exact: true }).click();
  await page.getByRole('button', { name: 'Zakończ', exact: true }).click();
  await page.getByRole('button', { name: 'Przejdź do aplikacji', exact: true }).click();
  await page.goto('/mine');
  await page.getByLabel('Import JSON', { exact: true }).setInputFiles({
    name: 'time-cases.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify({ version: 1, recipes: [], journal: entries }))
  });
  await expect(page.getByRole('status')).toContainText(`Dodane wpisy w dzienniku: ${entries.length}`);
  await page.goto('/journal?v=stats');
  await page.getByRole('button', { name: '7 dni', exact: true }).click();
  return cdp;
}
const entry = (id: string, at: string) => ({ ...fixture.entries[0], id, brewedAt: Date.parse(at) });
const count = (page: Page) => page.locator('.stats .hero .big');

test('mounted stats cross midnight and Jan 1 without journal changes or remounting', async ({ page }) => {
  await openStats(page, '2026-12-31T23:59:50Z', [entry('old', '2026-12-25T12:00:00Z'), entry('new-a', '2027-01-01T00:00:00Z'), entry('new-b', '2027-01-01T00:00:01Z')]);
  await expect(count(page)).toHaveText('1');
  await page.clock.fastForward(31_000);
  await expect(count(page)).toHaveText('2');
});

test('mounted stats enable the year summary on Dec 1', async ({ page }) => {
  const entries = Array.from({ length: 30 }, (_, i) => entry(`year-${i}`, `2026-0${1 + i % 3}-15T12:00:00Z`));
  await openStats(page, '2026-11-30T23:59:50Z', entries);
  await expect(page.getByRole('button', { name: /Twój rok 2026 w kawie/ })).toHaveCount(0);
  await page.clock.fastForward(31_000);
  await expect(page.getByRole('button', { name: /Twój rok 2026 w kawie/ })).toBeVisible();
});

test('visibility resume recategorizes history after a device time zone change', async ({ page }) => {
  const cdp = await openStats(page, '2027-01-01T00:30:00Z', [entry('cutoff', '2026-12-25T12:00:00Z'), entry('today', '2027-01-01T00:10:00Z')]);
  await expect(count(page)).toHaveText('1');
  await cdp.send('Emulation.setTimezoneOverride', { timezoneId: 'America/Los_Angeles' });
  await page.evaluate(() => document.dispatchEvent(new Event('visibilitychange')));
  await expect(count(page)).toHaveText('2');
});
