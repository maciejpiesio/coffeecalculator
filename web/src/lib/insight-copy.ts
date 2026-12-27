import { grinders, type Lang } from './data';
import { repeatGrind, type JournalEntry, type Taste } from './journal';
import type { Change, DiffField } from './insight';
import type { WaterField } from './waterProfiles';
import { tr } from './i18n';
import { showName } from './grinder-copy';
import { fmt, fmtMass, fmtTemp, fmtTime, type Units } from './units';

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
