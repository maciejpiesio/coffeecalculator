import { readFileSync } from 'node:fs';
import ts from 'typescript';
import { expect, it } from 'vitest';
import { bestFor, journalRestore, journalSnapshot, repeatGrind } from './journal';
import { grinders, recipes } from './data';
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
    const id = repeated.recipeId, grinderId = 'c40', grinder = { id: grinderId }, change = { kind: 'grind', delta: -1 }, L = 'en';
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

// Codex 1.12.2 #2: the bean's best brew restores its grinder over a snapshot's recorded one; #1: capture keeps what the preview shows.
const derived = (name: string) => source.match(new RegExp(`const ${name} = \\$derived\\(([\\s\\S]*?)\\);\n`))![1];
for (const bestGrinder of ['jultra', 'c40', null]) it(`a snapshot repeat follows the bean's best grinder (${bestGrinder})`, () => {
  const repeated = { ...journalSnapshot(recipes[0], 16, 220, 'manual', 1), grinderId: 'c40', beanId: 'bean-a', grind: '20 clicks' };
  const saved = { ...repeated, id: 'best-b', beanId: 'bean-b', grinderId: bestGrinder, rating: 5 };
  const script = ts.transpile(`
    let repeatGrindActive = true, beanId = 'bean-a', entry = {}, restoredRatio, ratioText, ratioTouched, badText, chosenGrinder = null, beanPicked = false, grinderPicked = false;
    const snap = { grinder: { id: 'c40', name: 'Comandante C40', settingText: '20 clicks' } };
    const id = repeated.recipeId, L = 'en', owned = ['c40'], settings = {}, pickGrinder = () => 'c40';
    ${handler}
    const state = () => { const keepGrinder = ${derived('keepGrinder')}; const grinderId = ${derived('grinderId')};
      const snapGrind = ${derived('snapGrind')}; const repeatedGrind = snapGrind;
      const grinder = grinders.find(g => g.id === grinderId), instance = null;
      return { grinderId, startGrinder: ${derived('startGrinder')} }; };
    const before = state();
    chooseBean('bean-b');
    return { before, after: state() };
  `, { target: ts.ScriptTarget.ESNext });
  const r = new Function('repeated', 'journal', 'bestFor', 'journalRestore', 'repeatGrind', 'fmt', 'grinders', script)(repeated, { list: [saved] }, bestFor, journalRestore, repeatGrind, fmt, grinders);
  expect(r.before.startGrinder).toEqual({ id: 'c40', name: 'Comandante C40', settingText: '20 clicks' });
  expect(r.after.grinderId).toBe(bestGrinder ?? 'c40');
  // The preview drops the old setting after a bean change, so the capture records none either.
  expect(r.after.startGrinder?.settingText).toBeNull();
  expect(r.after.startGrinder?.id).toBe(bestGrinder ?? 'c40');
});
