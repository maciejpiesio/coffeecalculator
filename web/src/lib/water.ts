import { water } from './data';

const M = water.molarMass;
const CONC_PPM = 1000;

/** Grams of salt per litre of distilled water that give a 1000 ppm (as CaCO3) concentrate. */
export const saltPerLitre = {
  // 2 mol HCO3- per mol CaCO3 equivalent.
  nahco3: (CONC_PPM / M.CaCO3) * 2 * M.NaHCO3 / 1000,
  mgso4: (CONC_PPM / M.CaCO3) * M.MgSO4_7H2O / 1000
};

/** Two-bottle method: grams of each concentrate, topped up with distilled water to `liters`. */
export function concentrate(gh: number, kh: number, liters: number) {
  const hardnessG = (gh * liters * 1000) / CONC_PPM;
  const bufferG = (kh * liters * 1000) / CONC_PPM;
  return { hardnessG, bufferG, distilledG: liters * 1000 - hardnessG - bufferG };
}

/** Salts straight into the batch. Below ~0.1 g you need a 0.01 g scale. */
export function direct(gh: number, kh: number, liters: number) {
  return {
    mgso4G: (gh * liters * saltPerLitre.mgso4) / CONC_PPM,
    nahco3G: (kh * liters * saltPerLitre.nahco3) / CONC_PPM
  };
}

export const ppmToDh = (ppm: number) => ppm / 17.848;
export const ppmToGpg = (ppm: number) => ppm / 17.118;

export const validWater = (gh: number, kh: number, liters: number, direct: boolean) =>
  [gh, kh, liters].every(Number.isFinite) && gh >= 0 && kh >= 0 && liters > 0 && (direct || gh + kh <= 1000);
