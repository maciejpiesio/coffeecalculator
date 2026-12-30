import methodsJson from '../../../shared/data/methods.json';
import grindersJson from '../../../shared/data/grinders.json';
import waterJson from '../../../shared/data/water.json';
import descriptionsJson from '../../../shared/data/recipe-descriptions.json';

export type Lang = 'pl' | 'en';
export type Text = Record<Lang, string>;
export type Step = { at: number; to?: number; tempC?: number; valve?: string; durationSec?: number; text: Text };
export type Recipe = {
  id: string;
  method: string;
  verified: boolean;
  name: Text;
  dose: number;
  water: number;
  verification?: string;
  scalingPolicy?: string | null;
  bypass?: number;
  targetYield?: number;
  minDose?: number;
  maxDose?: number;
  maxWater?: number;
  ice?: number;
  tempC: number;
  grindUm: number[];
  timeSec: number;
  steps: Step[];
  source: { author: string; title: string; url: string };
  /** Community only: who sent the issue (the recipe's own author stays in source.author). */
  submittedBy?: string | null;
  inverted?: boolean | null;
};
export type Method = { id: string; group: string; name: Text; icon: string; absorption: number; yieldBased?: boolean };
/** grinders.schema.json revision 3 (Grinder Lab, grinder.ts). Neither umPerStep nor points: a notation-only model (no µm anywhere). */
export type Grinder = {
  id: string; name: string; unit: Text; verified: boolean; source?: string;
  /** Revision 5: plural forms of a counted unit (pl one/few/many, en one/other); absent = unit shown as is. */
  unitCount?: { pl: string[]; en: string[] };
  manufacturer?: string | null; model?: string | null; variant?: string | null;
  mechanism?: 'linear' | 'dial' | 'rotation' | 'stepless'; adjustment?: 'external' | 'internal' | null;
  maxStep?: number; zero?: 'burrs-touch' | 'dial-start' | 'scale-start' | null;
  umPerStep?: number; firstUm?: number; points?: { step: number; um: number; note?: string | null }[];
  numbers?: number; subLabels?: string[]; stepsPerRotation?: number; marks?: number; firstRotation?: 0 | 1; increment?: number; scaleMin?: number;
  basis?: 'manufacturer' | 'measured' | 'community' | 'estimate' | null; confidence?: 'high' | 'medium' | 'low' | null; measure?: 'gap' | 'particle' | null;
};
export type WaterRecipe = {
  id: string; name: string; gh: number; kh: number; verified: boolean; note: Text;
  source: { author: string; url: string };
};

export const groups: { id: string; name: Text }[] = methodsJson.groups;
export const methods: Method[] = methodsJson.methods;
export const recipes: Recipe[] = methodsJson.recipes;
// Catalog descriptions (shared/data/recipe-descriptions.json, id → {pl, en}): metadata of the official catalog only,
// never part of Recipe, exports, Last, the session or Community. Own and community recipes have none.
const descriptions = descriptionsJson as Record<string, Partial<Text>>;
const catalogIds = new Set(recipes.map(r => r.id));
/** The base recipe's description in the app language, else English, else null (no section at all). */
export function description(id: string, lang: Lang): string | null {
  if (!catalogIds.has(id)) return null;
  const d = descriptions[id];
  return d?.[lang]?.trim() || d?.en?.trim() || null;
}
export const grinders: Grinder[] = grindersJson.grinders as Grinder[];
export const grindDescriptors: { maxUm: number; text: Text }[] = grindersJson.descriptors;
export const water = waterJson;
export const waterRecipes: WaterRecipe[] = waterJson.recipes;

export const methodById = (id: string) => methods.find((m) => m.id === id);

export const VERIFICATIONS = ['primary', 'verified-core', 'secondary', 'adapted', 'generic', 'experimental', 'unverified'] as const;
/** Legacy verified flags still work; an unknown supplied state never claims verification. */
export function verificationOf(r: Recipe): typeof VERIFICATIONS[number] | 'community' {
  if (r.id.startsWith('community-')) return 'community';
  if (r.verification == null) return r.verified ? 'primary' : 'unverified';
  return VERIFICATIONS.find(v => v === r.verification) ?? 'unverified';
}
