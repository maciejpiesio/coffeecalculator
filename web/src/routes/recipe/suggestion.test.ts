import { readFileSync } from 'node:fs';
import ts from 'typescript';
import { expect, it } from 'vitest';
import { ratioInUse } from '#lib/brew.ts';
import { recipes } from '#lib/data.ts';

// Codex 1.12.2 round 3: the suggestion is stored only while the screen still shows the preview's input and ratio.
const source = readFileSync(new URL('./+page.svelte', import.meta.url), 'utf8');
const derived = (name: string) => source.match(new RegExp(`const ${name} = \\$derived(?:<[^>]*>)?\\(([\\s\\S]*?)\\);\n`))![1];
const preview = source.match(/const preview = untrack\(\(\) => (\(.*\))\);/)![1];

const base = recipes.find(r => r.id === 'v60-hoffmann') ?? recipes[0];
const kept = (edit: string) => new Function('ratioInUse', 'base', ts.transpile(`
  let entry = { mode: 'dose', value: 15, shown: 'dose' }, ratioText = '17.0', ratioTouched = false, restoredRatio = 17;
  const repeated = { id: 'e1' }, change = { kind: 'ratio', delta: 1, reason: 'weakSlow' }, applied = null, repeatGrindActive = true, grinderPicked = false;
  const r = () => ratioInUse(base, ratioText, ratioTouched, restoredRatio);
  const preview = ${preview.replace(/\br\b/g, 'r()')};
  ${edit}
  return ${derived('suggestion').replace(/\br\b(?!\w)/g, 'r()')};
`, { target: ts.ScriptTarget.ESNext }))(ratioInUse, base);

it('keeps the suggestion while the preview is untouched', () => {
  expect(kept('')).toEqual({ kind: 'ratio', delta: 1, reason: 'weakSlow', from: 'e1' });
  expect(kept(`entry = { ...entry, shown: 'water' };`)).not.toBeNull(); // switching the shown field is no edit
});

it('drops the suggestion after a ratio or mass edit, also back to the original ratio', () => {
  expect(kept(`ratioText = '16'; ratioTouched = true;`)).toBeNull();
  expect(kept(`ratioText = '18'; ratioTouched = true;`)).toBeNull();
  expect(kept(`entry = { ...entry, value: 16 };`)).toBeNull();
  expect(kept(`entry = { mode: 'water', value: 255, shown: 'water' };`)).toBeNull();
});
