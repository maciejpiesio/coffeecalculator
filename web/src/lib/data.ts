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
export type Grinder = { id: string; name: string; umPerStep: number; firstUm?: number; numbers?: number; subLabels?: string[]; unit: Text; verified: boolean };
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
export const grinders: Grinder[] = grindersJson.grinders;
export const grindDescriptors: { maxUm: number; text: Text }[] = grindersJson.descriptors;
export const water = waterJson;
export const waterRecipes: WaterRecipe[] = waterJson.recipes;

export const methodById = (id: string) => methods.find((m) => m.id === id);
