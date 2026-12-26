import { readFileSync } from 'node:fs';
import ts from 'typescript';
import { expect, it } from 'vitest';
import { bestFor, journalRestore, journalSnapshot, repeatGrind } from './journal';
import { recipes } from './data';
import { fmt } from './units';

// Exercise the page's handler without adding a DOM test dependency.
const source = readFileSync(new URL('../routes/recipe/+page.svelte', import.meta.url), 'utf8');
const handler = source.slice(source.indexOf('  function chooseBean('), source.indexOf('  function instruction('));
const grind = source.match(/const repeatedGrind = \$derived\((.*)\);/)![1];

for (const rated of [false, true]) it(`clears repeat grind after choosing a bean (${rated ? 'rated' : 'unrated'})`, () => {
  const repeated = { ...journalSnapshot(recipes[0], 16, 220, 'manual', 1), grinderId: 'c40', beanId: 'bean-a', grind: '20 clicks' };
  const saved = { ...repeated, id: 'best-b', beanId: 'bean-b', dose: 25, ratio: 15, rating: 5 };
  const script = ts.transpile(`
    let repeatGrindActive = true, beanId = 'bean-a', entry = {}, restoredRatio, ratioText, ratioTouched, badText, chosenGrinder, beanPicked = false;
    const snap = null, snapGrind = null;
    const id = repeated.recipeId, grinderId = 'c40', change = { kind: 'grind', delta: -1 }, L = 'en';
    ${handler}
    const before = ${grind};
    chooseBean('bean-b');
    return { before, after: ${grind}, repeatGrindActive, beanId, entry, restoredRatio, chosenGrinder };
  `, { target: ts.ScriptTarget.ESNext });
  const result = new Function('repeated', 'journal', 'bestFor', 'journalRestore', 'repeatGrind', 'fmt', script)(repeated, { list: rated ? [saved] : [] }, bestFor, journalRestore, repeatGrind, fmt);
  expect(result.before).toBe('19 clicks');
  expect(result.after).toBeNull();
  expect(result.repeatGrindActive).toBe(false);
  expect(result.beanId).toBe('bean-b');
  if (rated) {
    expect(result.entry.value).toBe(25);
    expect(result.restoredRatio).toBe(15);
    expect(result.chosenGrinder).toBe('c40');
  }
});
