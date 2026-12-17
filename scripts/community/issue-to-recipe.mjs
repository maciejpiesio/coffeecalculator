// @ts-nocheck -- plain Node script, also imported by web tests
// Turns a "New community recipe" issue form into an entry in shared/community/recipes.json.
// Input comes from env (ISSUE_BODY, ISSUE_NUMBER, ISSUE_AUTHOR) and is treated as data only.
// On success it writes the file and prints the recipe id; on bad input it writes the reasons to
// $ERRORS_FILE (markdown list) and exits 1. The data-integrity tests (web/src/lib/domain.test.ts) are the final gate.
import fs from 'node:fs';

const root = new URL('../../', import.meta.url);
const file = new URL('shared/community/recipes.json', root);
const methods = JSON.parse(fs.readFileSync(new URL('shared/data/methods.json', root), 'utf8')).methods.map((m) => m.id);

// Issue forms render as "### <label>\n\n<value>". Labels must match .github/ISSUE_TEMPLATE/recipe.yml.
const LABELS = {
  method: 'Method', name_pl: 'Name (Polish)', name_en: 'Name (English)', dose: 'Coffee (g)', water: 'Water (g)',
  ice: 'Ice (g)', temp: 'Water temperature (°C)', grind: 'Grind range (µm)', time: 'Total time (m:ss)',
  steps: 'Steps', author: 'Recipe author', source: 'Source link',
};

export function parseForm(body) {
  const fields = {};
  const parts = body.replace(/\r/g, '').split(/^### /m).slice(1);
  for (const part of parts) {
    const nl = part.indexOf('\n');
    const label = part.slice(0, nl).trim();
    const value = part.slice(nl + 1).trim();
    const key = Object.keys(LABELS).find((k) => LABELS[k] === label);
    if (key) fields[key] = value === '_No response_' ? '' : value;
  }
  return fields;
}

const num = (s) => Number(String(s ?? '').replace(',', '.').trim());
// "m:ss" or "h:mm:ss" (cold brew runs for hours).
const secs = (s) => {
  const m = /^(?:(\d+):)?(\d+):([0-5]\d)$/.exec(String(s ?? '').trim());
  return m ? Number(m[1] ?? 0) * 3600 + Number(m[2]) * 60 + Number(m[3]) : NaN;
};
const clean = (s) => String(s ?? '').replace(/\s+/g, ' ').trim().slice(0, 200);
const slug = (s) => clean(s).toLowerCase().normalize('NFKD').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 40) || 'recipe';
const text = (s) => {
  const [pl, en] = String(s).split('//').map(clean);
  return { pl: pl || en, en: en || pl };
};

export function toRecipe(f, issue, login) {
  const errors = [];
  const need = (ok, msg) => { if (!ok) errors.push(msg); };
  need(methods.includes(f.method), `Unknown method "${clean(f.method)}".`);
  const name = { pl: clean(f.name_pl), en: clean(f.name_en) };
  need(name.pl && name.en, 'Both names (Polish and English) are required.');
  const dose = num(f.dose), water = num(f.water), tempC = num(f.temp);
  need(dose > 0 && dose < 200, 'Coffee must be a number of grams between 0 and 200.');
  need(water > 0 && water < 5000, 'Water must be a number of grams between 0 and 5000.');
  need(tempC >= 0 && tempC <= 100, 'Temperature must be 0–100 °C.');
  const ice = f.ice ? num(f.ice) : undefined;
  need(ice === undefined || ice >= 0, 'Ice must be a number of grams.');
  const g = /^\s*(\d+)\s*[-–]\s*(\d+)\s*$/.exec(f.grind ?? '');
  const grindUm = g ? [Number(g[1]), Number(g[2])] : [];
  need(g && grindUm[0] > 0 && grindUm[0] <= grindUm[1], 'Grind must look like "600-800" (µm, low to high).');
  const timeSec = secs(f.time);
  need(timeSec > 0, 'Total time must look like "3:00" (or "12:00:00").');
  const steps = String(f.steps ?? '').split('\n').map((l) => l.trim()).filter(Boolean).map((line, i) => {
    const [at, to, ...rest] = line.split('|');
    const s = { at: secs(at), text: text(rest.join('|')) };
    if (clean(to)) s.to = num(to);
    need(Number.isInteger(s.at) && s.at >= 0, `Step ${i + 1}: time must look like "0:45".`);
    need(s.to === undefined || s.to >= 0, `Step ${i + 1}: grams must be a number.`);
    need(s.text.pl, `Step ${i + 1}: text is missing.`);
    return s;
  });
  need(steps.length > 0, 'Add at least one step.');
  need(steps.every((s, i) => i === 0 || s.at >= steps[i - 1].at), 'Step times must not go backwards.');
  need(steps.every((s) => s.at <= timeSec), 'No step may start after the total time.');
  const pours = steps.filter((s) => s.to !== undefined).map((s) => s.to);
  need(pours.every((t, i) => i === 0 || t >= pours[i - 1]), 'Poured grams must not go down.');
  need(pours.at(-1) === water, `The last step with grams (${pours.at(-1) ?? 'none'}) must equal the total water (${water}).`);
  const url = clean(f.source);
  const own = /^own$|^własn/i.test(url);
  need(own || /^https:\/\/\S+$/.test(url), 'Source must be an https:// link or "own".');
  const author = clean(f.author) || `@${login}`;
  const recipe = {
    id: `community-${slug(name.en)}-${issue}`, method: f.method, verified: false, name,
    dose, water, ...(ice !== undefined ? { ice } : {}), tempC, grindUm, timeSec, steps,
    source: { author, title: `${name.en} (community #${issue})`, url: own ? '' : url },
  };
  return { recipe, errors };
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const issue = Number(process.env.ISSUE_NUMBER);
  const { recipe, errors } = toRecipe(parseForm(process.env.ISSUE_BODY ?? ''), issue, process.env.ISSUE_AUTHOR ?? 'unknown');
  if (errors.length) {
    fs.writeFileSync(process.env.ERRORS_FILE ?? 'errors.md', errors.map((e) => `- ${e}`).join('\n') + '\n');
    console.error(errors.join('\n'));
    process.exit(1);
  }
  const data = JSON.parse(fs.readFileSync(file, 'utf8'));
  // Editing the issue replaces its earlier entry instead of adding a duplicate.
  data.recipes = data.recipes.filter((r) => !r.id.endsWith(`-${issue}`));
  data.recipes.push(recipe);
  fs.writeFileSync(file, JSON.stringify(data, null, 2) + '\n');
  console.log(recipe.id);
}
