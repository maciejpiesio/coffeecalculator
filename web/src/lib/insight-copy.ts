import { grinders, type Lang } from './data';
import { repeatGrind, type JournalEntry, type Taste } from './journal';
import { tasteModel, type Change, type DiffField, type GrindValue, type Observation, type Recommendation } from './insight';
import type { WaterField } from './waterProfiles';
import { countN, tr } from './i18n';
import { showName, unitAfter } from './grinder-copy';
import { fmt, fmtClock, fmtMass, fmtTemp, fmtTime, type Units } from './units';
import { label } from './grinder';
import rulesJson from '../../../shared/data/dial-in-rules.json';

export function suggestionText(entry: JournalEntry, change: Change, lang: Lang, units: Units): string {
  const pl = lang === 'pl';
  if (change.reason === 'noTaste') return pl ? 'Dodaj smak, żeby dostać podpowiedź' : 'Add taste to get a suggestion';
  if (change.kind === 'keep') return pl ? 'Zostaw tak samo' : 'Keep the same settings';
  if (change.reason === 'atLimit') return pl ? 'Ta zmiana wyszłaby poza bezpieczny zakres; zostaw ustawienia albo zmień je ręcznie' : 'This change would leave the safe range; keep the settings or change them by hand';
  if (change.reason === 'notAdjustable') return pl ? 'W tej metodzie moc zmienia się dawką lub rozcieńczeniem, nie proporcją' : 'In this method strength comes from the dose or dilution, not the ratio';
  if (change.reason === 'grindLimit') {
    const delta = `${change.delta > 0 ? '+' : '−'}${units === 'imperial' ? '3.6°F' : '2°C'}`;
    return pl ? `Młynek jest na skraju zakresu: zmień temperaturę o ${delta}` : `The grinder is at the end of its range: change the temperature by ${delta}`;
  }
  if (change.kind === 'none') return pl ? 'Kwaśne i gorzkie naraz: zostaw ustawienia, popraw równomierność zalewania' : 'Sour and bitter together: keep the settings and pour more evenly';
  if (change.reason === 'best') {
    const target = repeatGrind(entry, change.delta, lang);
    return pl ? `Wróć do ${target} z najlepszego parzenia (${change.rating}/5)` : `Go back to ${target} from your best brew (${change.rating}/5)`;
  }
  let text: string;
  if (change.kind === 'grind') {
    const units = grinders.find(g => g.id === entry.grinderId)?.unit[lang];
    const unit = units === 'klików' ? 'klik' : units === 'clicks' ? 'click' : pl ? 'krok' : 'step';
    const from = entry.grind ? `„${entry.grind}”` : pl ? 'użytego ustawienia' : 'the setting used';
    text = pl ? `Zmiel o 1 ${unit} ${change.delta < 0 ? 'drobniej' : 'grubiej'} niż ${from}` : `Grind 1 ${unit} ${change.delta < 0 ? 'finer' : 'coarser'} than ${from}`;
  } else if (change.kind === 'temp') {
    const delta = units === 'imperial' ? '3.6°F' : '2°C';
    text = pl ? `${change.delta > 0 ? 'Podnieś' : 'Obniż'} temperaturę o ${delta}` : `${change.delta > 0 ? 'Raise' : 'Lower'} temperature by ${delta}`;
    if (entry.tempC != null) text += ` (${fmtTemp(entry.tempC, units)} → ${fmtTemp(entry.tempC + change.delta, units)})`;
  } else text = `${pl ? change.delta < 0 ? 'Mocniej' : 'Słabiej' : change.delta < 0 ? 'Stronger' : 'Weaker'}: 1:${fmt(entry.ratio, 1)} → 1:${fmt(entry.ratio + change.delta, 1)}`;
  const reasons: Record<string, [string, string]> = {
    sourFast: ['Kwaśne i za szybkie', 'Sour and too fast'], sourSlow: ['Kwaśne mimo wolnego parzenia', 'Sour despite a slow brew'],
    sourSlowHot: ['Kwaśne, wolne parzenie i wysoka temperatura', 'Sour, slow brew and high temperature'],
    sour: ['Kwaśne lub płaskie', 'Sour or flat'], bitterFast: ['Gorzkie mimo szybkiego parzenia', 'Bitter despite a fast brew'],
    bitterFastCool: ['Gorzka i za szybko, temperatury nie da się obniżyć', 'Bitter and fast, the temperature cannot go lower'],
    bitterSlow: ['Gorzkie i za wolne', 'Bitter and too slow'], bitter: ['Gorzkie lub cierpkie', 'Bitter or astringent'],
    switchLever: ['Poprzednia zmiana nie pomogła, spróbuj innego parametru', 'The previous change did not help, try a different lever']
  };
  const reason = reasons[change.reason];
  return reason ? `${reason[pl ? 0 : 1]}: ${text.charAt(0).toLowerCase()}${text.slice(1)}` : text;
}
export const fieldLabel = (field: DiffField | WaterField, lang: Lang) => tr(lang, ({ bean: 'coffee', grinder: 'grinder', grind: 'grind', dose: 'coffee', water: 'waterIn', ratio: 'ratio', tempC: 'temp', actualSec: 'time', rating: 'rating', taste: 'taste',
  waterProfile: 'waterProfileField', waterGh: 'waterGhField', waterKh: 'waterKhField' } as const)[field]);
export function diffValue(field: DiffField | WaterField, value: unknown, entry: JournalEntry, lang: Lang, units: Units): string {
  if (value == null) return '—';
  if (field === 'waterProfile') { const v = value as { name: string; revision: number }; return v.revision ? `${v.name} · r${v.revision}` : v.name; }
  if (field === 'waterGh' || field === 'waterKh') return `${fmt(value as number, 1)} ppm`;
  if (field === 'bean') return entry.bean || String(value);
  if (field === 'grinder') return showName(entry.grinderName || grinders.find(g => g.id === value)?.name || String(value));
  if (field === 'taste') return (value as Taste[]).map(t => tr(lang, t)).join(', ');
  if (field === 'dose' || field === 'water') return fmtMass(value as number, units);
  if (field === 'ratio') return `1:${fmt(value as number, 1)}`;
  if (field === 'tempC') return fmtTemp(value as number, units);
  if (field === 'actualSec') return fmtTime(value as number);
  if (field === 'rating') return `${value}/5`;
  return String(value);
}

// 1.17.0 result card (ENGINE-007, vectors dial-in-copy.json): the copy tables of the spec.
type Copy = Record<string, { pl: string; en: string }>;
export const REASON_COPY: Copy = {
  sour: { pl: 'Ostatnie parzenie było zbyt kwaśne.', en: 'Your last brew tasted too acidic.' },
  sourFast: { pl: 'Ostatnie parzenie skończyło się wcześnie i było zbyt kwaśne.', en: 'Your last brew finished early and tasted too acidic.' },
  sourSteep: { pl: 'Ostatnie parzenie było zbyt kwaśne; dłuższe parzenie więcej ekstrahuje.', en: 'Your last brew tasted too acidic; a longer steep extracts more.' },
  sourYield: { pl: 'Espresso było zbyt kwaśne; dłuższa wydajność zwykle pomaga bardziej niż drobniejsze mielenie.', en: 'The shot tasted too acidic; a longer yield usually helps more than a finer grind.' },
  bitter: { pl: 'Ostatnie parzenie było zbyt gorzkie.', en: 'Your last brew tasted too bitter.' },
  bitterSlow: { pl: 'Ostatnie parzenie trwało dłużej niż plan i było zbyt gorzkie.', en: 'Your last brew ran longer than planned and tasted too bitter.' },
  bitterDark: { pl: 'Przy ciemnym paleniu goryczka częściej wynika z mocy niż z mielenia.', en: 'With a dark roast, bitterness is more often strength than grind.' },
  bitterRatio: { pl: 'Ostatnie parzenie było zbyt gorzkie; więcej wody obniża moc.', en: 'Your last brew tasted too bitter; more water lowers the strength.' },
  bitterSteep: { pl: 'Ostatnie parzenie było zbyt gorzkie; krótsze parzenie mniej ekstrahuje.', en: 'Your last brew tasted too bitter; a shorter steep extracts less.' },
  bitterYield: { pl: 'Espresso było zbyt gorzkie; spróbuj krótszej wydajności.', en: 'The shot tasted too bitter; try a shorter yield.' },
  weak: { pl: 'Ostatnie parzenie było zbyt słabe.', en: 'Your last brew tasted too weak.' },
  strong: { pl: 'Ostatnie parzenie było zbyt mocne.', en: 'Your last brew tasted too strong.' },
  astringent: { pl: 'Cierpkość to zwykle drobne frakcje lub kanały, nie za długie parzenie.', en: 'Astringency usually comes from fines or channeling, not from brewing too long.' },
  astringentBean: { pl: 'Przy zaparzaniu cierpkość rzadko wynika z parzenia; sprawdź palenie lub ziarno.', en: 'In immersion, astringency rarely comes from brewing; look at the roast or the bean.' },
  uneven: { pl: 'Ten smak przy tym czasie wskazuje raczej na nierówny przepływ niż na jedno ustawienie.', en: 'This taste with this time points to uneven flow rather than one setting.' },
  mixed: { pl: 'Sygnały smaku są sprzeczne.', en: 'The taste signals contradict each other.' },
  mixedAcidity: { pl: 'Zaznaczono naraz zbyt kwaśny smak i przyjemną kwasowość.', en: 'Both too acidic and pleasant acidity were tagged.' },
  flat: { pl: 'Płaski smak ma kilka przyczyn: wodę, wiek kawy albo moc.', en: 'A flat cup has several causes: water, bean age or strength.' },
  flatWater: { pl: 'Płaski smak przy wysokiej zasadowości wody: spróbuj wody o niższym KH.', en: 'A flat cup with high-alkalinity water: try water with a lower KH.' },
  flatBean: { pl: 'Płaski smak przy kawie starszej niż 6 tygodni: mielenie tego nie naprawi.', en: 'A flat cup from coffee older than 6 weeks: the grind will not fix it.' },
  unclear: { pl: 'Ten opis smaku nie wskazuje jednej zmiany.', en: 'This taste does not point to one change.' },
  balanced: { pl: 'Ostatnie parzenie było zrównoważone.', en: 'Your last brew was balanced.' },
  positive: { pl: 'Ostatnie parzenie smakowało dobrze.', en: 'Your last brew tasted good.' },
  grindLimit: { pl: 'Młynek jest na skraju zakresu, więc zostaje temperatura.', en: 'The grinder is at the end of its range, so the temperature is left.' },
  atLimit: { pl: 'Ta zmiana wyszłaby poza bezpieczny zakres; zostaw ustawienia albo zmień je ręcznie.', en: 'This change would leave the safe range; keep the settings or change them by hand.' },
  notAdjustable: { pl: 'W tej metodzie moc zmienia się dawką lub rozcieńczeniem, nie proporcją.', en: 'In this method strength comes from the dose or dilution, not the ratio.' },
  notModelled: { pl: 'W kawiarce kwaśność zależy od ognia i wody na starcie; Dial tego nie modeluje.', en: 'In a moka pot sourness depends on the heat and the starting water; Dial does not model them.' },
  atEquilibrium: { pl: 'Po 7 godzinach dłuższe parzenie cold brew już nic nie zmienia.', en: 'After 7 hours, a longer cold brew steep changes nothing.' },
  best: { pl: 'Wróć do ustawienia z najlepszego parzenia tej kawy.', en: 'Go back to the setting of your best brew of this coffee.' },
  switchLever: { pl: 'Ta sama zmiana już nie pomogła, więc tym razem inny parametr.', en: 'The same change did not help before, so a different setting this time.' },
  tried: { pl: 'To ustawienie było już gorsze, więc tym razem inny parametr.', en: 'That setting was worse before, so a different setting this time.' },
  oscillation: { pl: 'Powrót do tamtego ustawienia dawał odwrotny problem, więc tym razem inny parametr.', en: 'Going back gave the opposite problem, so a different setting this time.' },
  revert: { pl: 'Poprzednie zmiany tej kawy nie poprawiły wyniku.', en: 'Earlier changes to this coffee did not improve the result.' },
  explored: { pl: 'Proste zmiany tej kawy są wyczerpane.', en: 'The simple changes for this coffee are used up.' },
  weakBypass: { pl: 'Ostatnie parzenie było zbyt słabe.', en: 'Your last brew tasted too weak.' },
  strongBypass: { pl: 'Ostatnie parzenie było zbyt mocne.', en: 'Your last brew tasted too strong.' },
  weakIce: { pl: 'Ostatnie parzenie było zbyt słabe.', en: 'Your last brew tasted too weak.' },
  strongIce: { pl: 'Ostatnie parzenie było zbyt mocne.', en: 'Your last brew tasted too strong.' }
};
export const ASK_COPY: Copy = {
  taste: { pl: 'Zaznacz smak, żeby dostać podpowiedź.', en: 'Tag the taste to get a suggestion.' },
  time: { pl: 'Następnym razem zmierz czas parzenia.', en: 'Next time, time the brew.' },
  rating: { pl: 'Oceń to parzenie, żeby Dial wiedział, czy zmiana pomogła.', en: 'Rate this brew so Dial can tell whether the change helped.' },
  repeat: { pl: 'Zaparz jeszcze raz bez zmian i zaznacz smak.', en: 'Brew once more unchanged and tag the taste.' },
  flow: { pl: 'Następnym razem sprawdź, czy złoże jest płaskie i czy woda spływa równo.', en: 'Next time, check that the bed is flat and the water drains evenly.' }
};
export const TASTE_COPY: Copy = {
  sour: { pl: 'zbyt kwaśny', en: 'too acidic' },
  flat: { pl: 'płaski', en: 'flat' },
  bitter: { pl: 'zbyt gorzki', en: 'too bitter' },
  astringent: { pl: 'cierpki', en: 'astringent' },
  weak: { pl: 'zbyt słaby', en: 'too weak' },
  strong: { pl: 'zbyt mocny', en: 'too strong' },
  hollow: { pl: 'pusty', en: 'hollow' },
  heavy: { pl: 'zbyt ciężki', en: 'too heavy' },
  balanced: { pl: 'zrównoważony', en: 'balanced' },
  sweet: { pl: 'słodki', en: 'sweet' },
  clean: { pl: 'czysty', en: 'clean' },
  acidity: { pl: 'z przyjemną kwasowością', en: 'pleasant acidity' }
};
const KEEP_COPY: Copy = {
  balanced: { pl: 'równowagę', en: 'balance' },
  sweet: { pl: 'słodycz', en: 'sweetness' },
  clean: { pl: 'czystość', en: 'clean cup' },
  acidity: { pl: 'przyjemną kwasowość', en: 'pleasant acidity' }
};

const CONF = { high: ['wysoka', 'high'], medium: ['średnia', 'medium'], low: ['niska', 'low'] } as const;
const BASIS = { evidence: ['Oparte na badaniach', 'Backed by research'], heuristic: ['Reguła heurystyczna', 'Heuristic rule'], personal: ['Z Twoich parzeń', 'From your brews'] } as const;
const LEVER_KINDS = ['grind', 'temp', 'ratio', 'steep', 'bypass', 'ice'];
/** ENGINE-008: the knowledge base's rationale per rule id (shared/data/dial-in-rules.json), shown in Explain. */
const RULE_RATIONALE: Copy = Object.fromEntries(rulesJson.rules.map(r => [r.id, r.rationale]));
const steepSpan = (s: number) => (s >= 3600 && s % 3600 === 0 ? `${s / 3600} h` : s >= 60 && s % 60 === 0 ? `${s / 60} min` : `${s} s`);
const clock = (s: number) => fmtClock(s * 1000);

/** One line per observation (Explain); never a causal claim. */
function observationText(o: Observation, lang: Lang): string {
  const pl = lang === 'pl', v = o.value ?? 0;
  switch (o.kind) {
    case 'taste': return `${pl ? 'Smak' : 'Taste'}: ${TASTE_COPY[o.code]?.[lang] ?? o.code}`;
    case 'time': {
      const head = pl ? 'Czas: ' : 'Time: ';
      if (o.code === 'unknown') return head + (pl ? 'nie zmierzono' : 'not measured');
      if (o.code === 'onTarget' && !v) return head + (pl ? 'zgodnie z planem' : 'as planned');
      return head + (pl ? `${Math.abs(v)} s ${v < 0 ? 'krócej' : 'dłużej'} niż plan` : `${Math.abs(v)} s ${v < 0 ? 'shorter' : 'longer'} than planned`);
    }
    case 'rating': return `${pl ? 'Ocena' : 'Rating'}: ${v}/5`;
    case 'water': return pl ? `Woda: KH ${fmt(v, 1)} ppm (wysoka zasadowość)` : `Water: KH ${fmt(v, 1)} ppm (high alkalinity)`;
    case 'roast': return o.code === 'light' ? (pl ? 'Jasne palenie: kwasowość bywa cechą kawy' : 'Light roast: acidity can be the coffee itself')
      : pl ? 'Ciemne palenie: goryczka bywa cechą kawy' : 'Dark roast: bitterness can be the coffee itself';
    case 'age': {
      const days = pl ? `${v} ${v === 1 ? 'dzień' : 'dni'}` : `${v} ${v === 1 ? 'day' : 'days'}`;
      return o.code === 'fresh' ? (pl ? `Świeża kawa (${days} od palenia): wynik bywa niestabilny` : `Fresh coffee (${days} since roast): results can vary`)
        : pl ? `Kawa ${days} od palenia: smak mógł się spłaszczyć` : `Coffee ${days} since roast: the flavour may have faded`;
    }
    case 'history': return ({
      tried: [`Ta zmiana była już próbowana: ${v}/5`, `This change was tried before: ${v}/5`],
      oscillation: [`To ustawienie dało odwrotny problem: ${v}/5`, `That setting gave the opposite problem: ${v}/5`],
      best: [`Najlepsze parzenie tej kawy: ${v}/5`, `Best brew of this coffee: ${v}/5`],
      revert: [`Najlepsze parzenie tej kawy: ${v}/5`, `Best brew of this coffee: ${v}/5`],
      switchLever: ['Ta sama zmiana nie poprawiła oceny', 'The same change did not raise the rating']
    } as Record<string, [string, string]>)[o.code]?.[pl ? 0 : 1] ?? o.code;
    case 'equipment': return o.code === 'grindText' ? (pl ? 'Ustawienie młynka zapisane jako tekst: zmień je ręcznie' : 'Grind saved as text: turn it by hand')
      : pl ? 'Brak zapisanego mielenia' : 'No grind recorded';
  }
}

export type RecommendationText = { title: string; previous: string | null; reason: string | null; keep: string | null; positives: string | null;
  ask: string | null; confidence: string | null; basis: string | null; observations: string[]; rationale: string | null };
/** ENGINE-007: the card (title, previous, reason, keep the rest, positives, ask) and Explain (confidence, basis, observations, rationale). */
export function recommendationText(r: Recommendation, lang: Lang, units: Units): RecommendationText {
  const pl = lang === 'pl';
  const g = grinders.find(x => x.id === r.equipment.grinderId);
  const unit = g?.unit[lang];
  const grindText = (v: GrindValue) => (v.step != null && g ? `${label(g, v.step)} ${unitAfter(g, label(g, v.step), lang)}` : pl ? `„${v.text}”` : `“${v.text}”`);
  const value = (v: Recommendation['previous']): string | null => {
    if (v == null) return null;
    if (typeof v === 'object') return grindText(v);
    switch (r.kind) {
      case 'temp': return fmtTemp(v, units);
      case 'ratio': return `1:${fmt(v, 1)}`;
      case 'steep': return clock(v);
      default: return fmtMass(v, units);
    }
  };
  const tryIt = (s: string) => (pl ? `Spróbuj ${s}` : `Try ${s}`);
  let title: string;
  const p = value(r.proposed);
  if (r.reason === 'noTaste') title = pl ? 'Dodaj smak' : 'Add taste';
  else if (r.kind === 'none') title = pl ? 'Bez zmiany' : 'No change yet';
  else if (r.kind === 'keep') title = pl ? 'Powtórz bez zmian' : 'Repeat unchanged';
  else if (r.kind === 'revert') title = pl ? `Wróć do najlepszego parzenia (${r.rating}/5)` : `Go back to your best brew (${r.rating}/5)`;
  else if (r.kind === 'grind' && p == null) {
    const click = unit === 'klików' || unit === 'clicks';
    const n = countN(lang, Math.abs(r.delta), click ? ['klik', 'kliki', 'klików'] : ['krok', 'kroki', 'kroków'], click ? ['click', 'clicks'] : ['step', 'steps']);
    title = pl ? `Zmiel o ${n} ${r.delta < 0 ? 'drobniej' : 'grubiej'}` : `Grind ${n} ${r.delta < 0 ? 'finer' : 'coarser'}`;
  } else if (r.kind === 'steep') {
    const span = steepSpan(Math.abs(r.delta));
    title = pl ? `Parz ${span} ${r.delta > 0 ? 'dłużej' : 'krócej'}: ${p}` : `Steep ${span} ${r.delta > 0 ? 'longer' : 'shorter'}: ${p}`;
  } else if (r.kind === 'bypass') title = pl ? `Spróbuj ${p} wody do rozcieńczenia` : `Try ${p} of bypass water`;
  else if (r.kind === 'ice') title = pl ? `Spróbuj ${p} lodu` : `Try ${p} of ice`;
  else title = tryIt(p!);
  const prev = r.kind === 'revert' ? null : value(r.previous);
  const change = LEVER_KINDS.includes(r.kind);
  const positives = change || r.kind === 'revert' ? tasteModel(r.inputs.taste, r.inputs.tasteDetail).positives.map(t => KEEP_COPY[t][lang]) : [];
  return {
    title,
    previous: prev == null ? null : `${pl ? 'Wcześniej' : 'Previously'} ${prev}`,
    reason: r.reason === 'noTaste' ? null : REASON_COPY[r.reason]?.[lang] ?? null,
    keep: change ? (pl ? 'Pozostałe parametry bez zmian.' : 'Keep the remaining parameters unchanged.')
      : r.kind === 'revert' ? (pl ? 'Przywraca wszystkie ustawienia tamtego parzenia.' : 'Restores every setting of that brew.') : null,
    positives: positives.length ? `${pl ? 'Zachowaj' : 'Keep'}: ${positives.join(', ')}` : null,
    ask: r.ask ? ASK_COPY[r.ask][lang] : null,
    confidence: r.confidence ? `${pl ? 'Pewność' : 'Confidence'}: ${CONF[r.confidence][pl ? 0 : 1]}` : null,
    basis: r.basis ? BASIS[r.basis][pl ? 0 : 1] : null,
    observations: r.observations.map(o => observationText(o, lang)),
    rationale: RULE_RATIONALE[r.rule]?.[lang] ?? null
  };
}
export type RecommendationAction = 'brewWith' | 'repeat' | 'edit' | 'explain' | 'dismiss';
export function recommendationActions(r: Recommendation, recipeExists: boolean): RecommendationAction[] {
  const out: RecommendationAction[] = [];
  if (recipeExists && (LEVER_KINDS.includes(r.kind) || r.kind === 'revert')) out.push('brewWith');
  if (recipeExists && r.reason !== 'noTaste') out.push('repeat');
  out.push('edit');
  if (r.observations.length) out.push('explain');
  out.push('dismiss');
  return out;
}
/** Why a revert's "Brew that again" is disabled: its target brew was deleted (or cannot be repeated). */
export const revertGoneText = (lang: Lang) => lang === 'pl' ? 'Najlepsze parzenie zostało usunięte' : 'The best brew was deleted';
/** Button text of an action (brewWith of a revert says so). */
export const actionLabel = (a: RecommendationAction, r: Recommendation, lang: Lang) => ({
  brewWith: r.kind === 'revert' ? ['Wróć do tego parzenia', 'Brew that again'] : ['Powtórz z tą zmianą', 'Brew again with this change'],
  repeat: ['Powtórz bez zmian', 'Repeat unchanged'], edit: ['Zmień ręcznie', 'Edit manually'], explain: ['Dlaczego?', 'Explain'], dismiss: ['Odrzuć', 'Dismiss']
} as Record<RecommendationAction, [string, string]>)[a][lang === 'pl' ? 0 : 1];

/** "Brew again with this change" could not apply the change (BUG-008): say why, never show the unchanged recipe as applied. */
export function changeUnavailableText(r: { applied: boolean; unavailable?: 'noGrind' | 'grinder' | 'range' }, lang: Lang): string {
  const pl = lang === 'pl';
  switch (r.unavailable) {
    case 'noGrind': return pl ? 'Zmiana mielenia niedostępna: wpis nie ma rozpoznanego ustawienia młynka. Ustawienia są takie jak w zapisanym parzeniu.' : 'Grind change unavailable: the entry has no recognised grinder setting. The settings are those of the recorded brew.';
    case 'grinder': return pl ? 'Zmiana mielenia niedostępna: zapisany młynek nie pasuje do tego parzenia. Ustawienia są takie jak w zapisanym parzeniu.' : 'Grind change unavailable: the recorded grinder does not match this brew. The settings are those of the recorded brew.';
    case 'range': return pl ? 'Zmiana niedostępna: wyszłaby poza zakres młynka. Ustawienia są takie jak w zapisanym parzeniu.' : 'Change unavailable: it would leave the grinder range. The settings are those of the recorded brew.';
    default: return pl ? 'Zmiana niedostępna. Ustawienia są takie jak w zapisanym parzeniu.' : 'Change unavailable. The settings are those of the recorded brew.';
  }
}
