import { readFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { expect, it, vi } from 'vitest';
import { IDBFactory } from 'fake-indexeddb';
import manifest from '../../../shared/test-vectors/legacy/manifest.json';
import { exportRecipes, importRecipes, readRecipeFile } from './recipes';
import { importRecipeFile, listBeans, listGrinders, listJournal, listRecipes, listWater, openDb } from './db';

const read = (file: string) => readFileSync(new URL('../../../shared/test-vectors/legacy/' + file, import.meta.url), 'utf8');
const canonical = (v: any): any => Array.isArray(v) ? v.map(canonical) : v && typeof v === 'object'
  ? Object.fromEntries(Object.entries(v).filter(([, x]) => x != null).map(([k, x]) => [k, canonical(x)])) : v;
function content(file: any, missingImages = false) {
  return Object.fromEntries(['recipes', 'journal', 'beans', 'water', 'grinders'].map(section => [section,
    (file[section] ?? []).filter((r: any, i: number, all: any[]) => all.findIndex(x => x.id === r.id) === i).map((r: any) => {
      if (section !== 'beans' || !missingImages) return canonical(r);
      const { image: _image, ...bean } = r; return canonical(bean);
    }).sort((a: any, b: any) => a.id.localeCompare(b.id))]));
}
async function exchange(raw: string) {
  vi.stubGlobal('indexedDB', new IDBFactory());
  const db = (await openDb(() => {}))!;
  try {
    const file = readRecipeFile(raw), recipes = importRecipes(raw, []);
    const result = await importRecipeFile(db, recipes, file.journal ?? [], file.beans ?? [], file.images, file.water ?? [], file.grinders ?? []);
    expect([result.rejected, result.beansRejected ?? 0, result.waterRejected ?? 0, result.grindersRejected ?? 0]).toEqual([0, 0, 0, 0]);
    const pictured = (file.beans ?? []).filter((b: any) => b.image).length;
    if (pictured && !file.images?.included) expect(result.imagesMissing).toBe(pictured);
    return JSON.parse(exportRecipes(await listRecipes(db), await listJournal(db), await listBeans(db), null, await listWater(db), await listGrinders(db)));
  } finally { db.close(); vi.unstubAllGlobals(); }
}

for (const fixture of manifest) it(`recognizes every field from ${fixture.tag} (${fixture.commit})`, async () => {
  const raw = read(fixture.file), input = JSON.parse(raw);
  expect(createHash('sha256').update(raw).digest('hex')).toBe(fixture.sha256);
  const output = await exchange(raw);
  expect(content(output)).toEqual(content(input, !input.images?.included));
  for (const [section, count] of Object.entries(fixture.sections)) expect(input[section] ?? []).toHaveLength(count);
});

it('round trips the rich web export through the committed Kotlin return vector and back to web', async () => {
  const source = JSON.parse(read('current-web-rich.json'));
  const kotlin = JSON.parse(read('current-web-rich-kotlin.json'));
  expect(content(kotlin)).toEqual(content(source, true));
  const output = await exchange(JSON.stringify(kotlin));
  expect(content(output)).toEqual(content(kotlin));
  expect(content(await exchange(JSON.stringify(output)))).toEqual(content(output));
});
