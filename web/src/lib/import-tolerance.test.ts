import { expect, it, vi } from 'vitest';
import { IDBFactory } from 'fake-indexeddb';
import vector from '../../../shared/test-vectors/import-tolerance.json';
import { exportRecipes, importRecipes, readRecipeFile } from './recipes';
import { getImage, importRecipeFile, listBeans, listGrinders, listJournal, listRecipes, listWater, openDb } from './db';

it('imports every section through the caller pipeline, skipping only malformed optional records', async () => {
  vi.stubGlobal('indexedDB', new IDBFactory());
  const db = (await openDb(() => {}))!;
  try {
    const raw = JSON.stringify(vector.file), file = readRecipeFile(raw);
    const recipes = importRecipes(raw, []);
    const result = await importRecipeFile(db, recipes, file.journal!, file.beans!, file.images, file.water!, file.grinders!);
    expect(result).toMatchObject({ added: 1, rejected: 2, beansAdded: 1, beansRejected: 2, waterAdded: 1, waterRejected: 2, grindersAdded: 1, grindersRejected: 2 });
    const stored = JSON.parse(exportRecipes(await listRecipes(db), await listJournal(db), await listBeans(db), null, await listWater(db), await listGrinders(db)));
    for (const section of ['recipes', 'journal', 'beans', 'water', 'grinders'] as const) {
      expect(stored[section]).toHaveLength(1);
      expect(stored[section][0].id).toBe(vector.file[section][0].id);
    }
    expect((await getImage(db, 'img-tolerance'))?.size).toBe(4);
    // Re-imports and invalid replacements leave all existing values intact.
    await importRecipeFile(db, recipes, file.journal!, file.beans!, file.images, file.water!, file.grinders!);
    expect(JSON.parse(exportRecipes(await listRecipes(db), await listJournal(db), await listBeans(db), null, await listWater(db), await listGrinders(db)))).toEqual(stored);
    for (const section of ['journal', 'beans', 'water', 'grinders']) {
      expect(() => readRecipeFile(JSON.stringify({ ...vector.file, [section]: {} }))).toThrow();
    }
    expect(() => importRecipes(JSON.stringify({ ...vector.file, recipes: [{}] }), recipes)).toThrow();
    expect(await listRecipes(db)).toEqual(recipes);
  } finally { db.close(); vi.unstubAllGlobals(); }
});
