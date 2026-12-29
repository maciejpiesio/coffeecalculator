<script lang="ts">
  // A hardness input in the display unit (ppm, mg/l, °dH, gpg); the bound value is always ppm as CaCO3.
  import { fromPpm, toPpm, UNIT_LABEL, type HardnessUnit } from './water';
  let { label, value = $bindable(), unit, onedit, id }: { label: string; value: number | null; unit: HardnessUnit; onedit?: () => void; id?: string } = $props();
  const shown = (ppm: number | null) => (ppm == null || !Number.isFinite(ppm) ? '' : String(Math.round(fromPpm(ppm, unit) * 1000) / 1000));
  let text = $state(shown(value));
  let mine: number | null = value;
  // An outside change (a recipe picked, a label converted, another unit) rewrites the text; the user's own typing does not.
  $effect(() => { const v = value; void unit; if (v !== mine) { mine = v; text = shown(v); } });
  $effect(() => { void unit; text = shown(mine); });
  function input(raw: string) {
    text = raw;
    const n = raw.trim() === '' ? NaN : Number(raw.replace(',', '.'));
    mine = Number.isFinite(n) ? toPpm(n, unit) : null;
    value = mine;
    onedit?.();
  }
</script>
<label class="kv"><span>{label} <small class="muted">{unit === 'ppm' || unit === 'mgl' ? UNIT_LABEL[unit] + ' CaCO3' : UNIT_LABEL[unit]}</small></span>
  <input {id} type="text" inputmode="decimal" value={text} oninput={e => input(e.currentTarget.value)} /></label>
<style>
  input { width: 7em; min-width: 0; flex: 0 1 7em; max-width: 50%; text-align: right; }
  small { display: block; font-size: 0.875rem; font-weight: 600; }
</style>
