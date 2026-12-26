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
  steps: 'Steps', author: 'Recipe author', source: 'Source link', recipe_json: 'Recipe data (JSON)',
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
// Limits for submitted data: over a limit is an error, never a silent cut.
const MAX = { steps: 50, text: 500, url: 500, grams: 5000, timeSec: 172800 };
const squash = (s) => String(s ?? '').replace(/\s+/g, ' ').trim();
const clean = (s) => String(s ?? '').replace(/\s+/g, ' ').trim().slice(0, 200);
const slug = (s) => clean(s).toLowerCase().normalize('NFKD').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 40) || 'recipe';
// Full step text (whitespace squashed, never cut); its length is checked against MAX.text like the recipe data.
const text = (s) => {
  const [pl, en] = String(s).split('//').map(squash);
  return { pl: pl || en, en: en || pl };
};

function fromFields(f, issue, login) {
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
  const shown = []; // each step's text as written, compared with recipe data in full
  const steps = String(f.steps ?? '').split('\n').map((l) => l.trim()).filter(Boolean).map((line, i) => {
    const [at, to, ...rest] = line.split('|');
    shown.push(squash(rest.join('|')));
    const s = { at: secs(at), text: text(rest.join('|')) };
    if (clean(to)) s.to = num(to);
    need(Number.isInteger(s.at) && s.at >= 0, `Step ${i + 1}: time must look like "0:45".`);
    need(s.to === undefined || s.to >= 0, `Step ${i + 1}: grams must be a number.`);
    need(s.text.pl, `Step ${i + 1}: text is missing.`);
    need(s.text.pl.length <= MAX.text && s.text.en.length <= MAX.text, `Step ${i + 1}: text is longer than ${MAX.text} characters.`);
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
  return { recipe, errors, shown };
}

// The fields as the app's suggest link writes them (web/src/lib/community.ts formFields, Community.kt): an empty field is
// read from the recipe data, so a link that had to leave a long field out still goes through.
const clock = (sec) => {
  const h = Math.floor(sec / 3600), m = Math.floor((sec % 3600) / 60), s = String(sec % 60).padStart(2, '0');
  return h ? `${h}:${String(m).padStart(2, '0')}:${s}` : `${m}:${s}`;
};
const stepLine = (s) => `${s.text.pl} // ${s.text.en}`;
function fieldsOf(r) {
  return {
    method: r.method, name_pl: r.name.pl, name_en: r.name.en, dose: String(r.dose), water: String(r.water),
    ice: r.ice == null ? '' : String(r.ice), temp: String(r.tempC), grind: `${r.grindUm[0]}-${r.grindUm[1]}`, time: clock(r.timeSec),
    steps: r.steps.map((s) => `${clock(s.at)} | ${s.to ?? ''} | ${stepLine(s)}`).join('\n'), author: r.source.author, source: r.source.url || 'own',
  };
}

// ---- Recipe data (JSON): the app fills it so every parameter survives (bypass, targetYield, limits, step temperature,
// valve and duration, source title). Version 1 is { v: 1, recipe: <recipe without id and trust> }.
const KEYS = ['method', 'name', 'dose', 'water', 'ice', 'bypass', 'targetYield', 'minDose', 'maxDose', 'maxWater', 'inverted', 'tempC', 'grindUm', 'timeSec', 'steps', 'source'];
const IGNORED = ['id', 'verified', 'verification', 'submittedBy']; // set by the issue and the maintainers, never by a submission
const STEP_KEYS = ['at', 'to', 'text', 'tempC', 'valve', 'durationSec'];
const drop = (o) => Object.fromEntries(Object.entries(o).filter(([, v]) => v !== null && v !== undefined));
const isNum = (v) => typeof v === 'number' && Number.isFinite(v);
const isText = (t) => t && typeof t === 'object' && !Array.isArray(t) && Object.keys(t).every((k) => k === 'pl' || k === 'en') &&
  typeof t.pl === 'string' && typeof t.en === 'string' && (t.pl.trim() || t.en.trim()) && squash(t.pl).length <= MAX.text && squash(t.en).length <= MAX.text;
const textOf = (t) => ({ pl: squash(t.pl) || squash(t.en), en: squash(t.en) || squash(t.pl) });

function fromJson(raw, issue, login, errors) {
  const need = (ok, msg) => { if (!ok) errors.push(`Recipe data: ${msg}`); return ok; };
  let doc;
  try { doc = JSON.parse(String(raw).replace(/^```(?:json)?\s*|\s*```$/g, '')); } catch { need(false, 'is not valid JSON; clear the field to use the fields above.'); return null; }
  if (!need(doc && doc.v === 1, `unknown version ${JSON.stringify(doc?.v)} (this bot reads version 1).`)) return null;
  const r = doc.recipe && typeof doc.recipe === 'object' ? drop(doc.recipe) : null;
  if (!need(r, '"recipe" is missing.')) return null;
  for (const k of Object.keys(r)) need(KEYS.includes(k) || IGNORED.includes(k), `unknown field "${k}".`);
  need(methods.includes(r.method), `method "${clean(r.method)}" is unknown.`);
  need(isText(r.name) && r.name.pl.trim() && r.name.en.trim() && squash(r.name.pl).length <= 200 && squash(r.name.en).length <= 200, 'name needs Polish and English (name.pl, name.en), each at most 200 characters.');
  for (const k of ['author', 'title']) need(r.source?.[k] === undefined || typeof r.source[k] === 'string' && squash(r.source[k]).length <= 200, `source.${k} must be text of at most 200 characters.`);
  need(isNum(r.dose) && r.dose > 0 && r.dose < 200, 'dose must be grams between 0 and 200.');
  need(isNum(r.water) && r.water > 0 && r.water < 5000, 'water must be grams between 0 and 5000.');
  for (const k of ['ice', 'bypass', 'targetYield', 'minDose', 'maxDose', 'maxWater']) need(r[k] === undefined || isNum(r[k]) && r[k] >= 0 && r[k] < MAX.grams, `${k} must be grams between 0 and ${MAX.grams}.`);
  need(r.targetYield === undefined || r.targetYield > 0 && r.targetYield <= r.water, 'targetYield must be above 0 and at most the water.');
  need(r.inverted === undefined || typeof r.inverted === 'boolean', 'inverted must be true or false.');
  need(isNum(r.tempC) && r.tempC >= 0 && r.tempC <= 100, 'tempC must be 0–100.');
  need(Array.isArray(r.grindUm) && r.grindUm.length === 2 && r.grindUm.every((x) => Number.isInteger(x) && x > 0) && r.grindUm[0] <= r.grindUm[1], 'grindUm must be [low, high] in µm.');
  need(Number.isInteger(r.timeSec) && r.timeSec > 0 && r.timeSec <= MAX.timeSec, `timeSec must be whole seconds up to ${MAX.timeSec}.`);
  need(!Array.isArray(r.steps) || r.steps.length <= MAX.steps, `at most ${MAX.steps} steps.`);
  const steps = Array.isArray(r.steps) ? r.steps.map((x, i) => {
    const st = x && typeof x === 'object' ? drop(x) : {};
    for (const k of Object.keys(st)) need(STEP_KEYS.includes(k), `steps[${i}]: unknown field "${k}".`);
    need(Number.isInteger(st.at) && st.at >= 0, `steps[${i}].at must be whole seconds.`);
    need(st.to === undefined || isNum(st.to) && st.to >= 0, `steps[${i}].to must be grams.`);
    need(isText(st.text), `steps[${i}].text needs pl and en (only), each at most ${MAX.text} characters.`);
    need(st.tempC === undefined || isNum(st.tempC) && st.tempC >= 0 && st.tempC <= 100, `steps[${i}].tempC must be 0–100.`);
    need(st.valve === undefined || st.valve === 'open' || st.valve === 'closed', `steps[${i}].valve must be "open" or "closed".`);
    need(st.durationSec === undefined || Number.isInteger(st.durationSec) && st.durationSec > 0 && st.durationSec <= r.timeSec, `steps[${i}].durationSec must be whole seconds within timeSec.`);
    // Rebuilt from the allowed keys only: nothing else from the submission reaches the catalog file.
    const out = { at: st.at };
    if (st.to !== undefined) out.to = st.to;
    out.text = isText(st.text) ? textOf(st.text) : { pl: '', en: '' };
    if (st.tempC !== undefined) out.tempC = st.tempC;
    if (st.valve !== undefined) out.valve = st.valve;
    if (st.durationSec !== undefined) out.durationSec = st.durationSec;
    return out;
  }) : [];
  need(steps.length > 0, 'steps must list at least one step.');
  need(steps.every((x, i) => i === 0 || x.at >= steps[i - 1].at), 'step times must not go backwards.');
  need(steps.every((x) => x.at <= r.timeSec), 'no step may start after timeSec.');
  const pours = steps.filter((x) => x.to !== undefined).map((x) => x.to);
  need(pours.every((t, i) => i === 0 || t >= pours[i - 1]), 'poured grams must not go down.');
  need(pours.at(-1) === r.water, `the last step with grams (${pours.at(-1) ?? 'none'}) must equal water (${r.water}).`);
  const src = r.source && typeof r.source === 'object' ? r.source : {};
  const url = typeof src.url === 'string' ? src.url.trim() : '';
  need(url === '' || url.length <= MAX.url && /^https:\/\/\S+$/.test(url), `source.url must be an https:// link (at most ${MAX.url} characters) or empty.`);
  const name = isText(r.name) ? { pl: clean(r.name.pl), en: clean(r.name.en) } : { pl: '', en: '' };
  const recipe = { ...Object.fromEntries(KEYS.filter((k) => r[k] !== undefined).map((k) => [k, r[k]])), steps };
  return {
    ...recipe, id: `community-${slug(name.en)}-${issue}`, verified: false, name,
    // The recipe's own author and title stay as published; the person who sent the issue is kept apart.
    source: { author: clean(src.author), title: clean(src.title) || name.en, url },
    submittedBy: `@${login}`,
  };
}

/**
 * Turns the parsed form into a recipe. With "Recipe data (JSON)" the JSON is the recipe and the visible fields must agree
 * with it (an edit in only one of them is reported, never guessed); without it the visible fields are read as before.
 * @returns {{ recipe: any, errors: string[] }}
 */
export function toRecipe(f, issue, login) {
  if (!clean(f.recipe_json)) { const { recipe, errors } = fromFields(f, issue, login); return { recipe, errors }; }
  const errors = [];
  const recipe = fromJson(f.recipe_json, issue, login, errors);
  if (!recipe) return { recipe: fromFields(f, issue, login).recipe, errors };
  // A field left empty (the app leaves long ones out of a link that would be too long) is read from the data.
  const filled = { ...f };
  for (const [k, v] of Object.entries(fieldsOf(recipe))) if (!clean(filled[k])) filled[k] = v;
  const legacy = fromFields(filled, issue, login);
  // The visible fields are what reviewers read: they must be valid too, and agree with the data.
  if (legacy.errors.length) errors.push(...legacy.errors.map((e) => `Fields above: ${e}`));
  else {
    const a = legacy.recipe;
    const pick = (x) => ({ method: x.method, name: x.name, dose: x.dose, water: x.water, ice: x.ice, tempC: x.tempC, grindUm: x.grindUm, timeSec: x.timeSec,
      steps: x.steps.map((s) => [s.at, s.to]), url: x.source.url });
    const p = pick(a), q = pick(recipe);
    const differ = Object.keys(p).filter((k) => JSON.stringify(p[k]) !== JSON.stringify(q[k]));
    // Step text as written, in full: "pl // en" (or one text when both are the same). Not split at "//", which the
    // text itself may contain.
    const sameText = legacy.shown.length === recipe.steps.length &&
      recipe.steps.every((s, i) => legacy.shown[i] === stepLine(s) || (s.text.pl === s.text.en && legacy.shown[i] === s.text.pl));
    if (!sameText && !differ.includes('steps')) differ.push('steps');
    if (clean(f.author) && clean(f.author) !== recipe.source.author) differ.push('author');
    if (differ.length) errors.push(`The fields above and Recipe data disagree on: ${differ.join(', ')}. Edit both, or clear Recipe data to use only the fields above.`);
  }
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
