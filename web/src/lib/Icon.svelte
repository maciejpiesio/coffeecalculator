<script lang="ts" module>
  // UI icons from the Swiss Precision set (assets/paths.json), 24×24, stroke 1.6, round caps.
  export const paths = {
    journal: 'M6 3H18V21H6Z M9 8H15 M9 12H15 M9 16H13',
    brew: 'M2 4H22L14 14V21H10V14Z', water: 'M12 2L5 13A7 7 0 1 0 19 13Z', mine: 'M3 5H21 M3 12H18 M3 19H13',
    settings: 'M3 6H21 M3 12H21 M3 18H21 M8 4V8 M16 10V14 M10 16V20', search: 'M16 16L22 22 M18 10A8 8 0 1 1 2 10A8 8 0 1 1 18 10Z',
    arrow: 'M3 12H21 M13 4L21 12L13 20', back: 'M21 12H3 M11 4L3 12L11 20', chevron: 'M9 5L16 12L9 19', close: 'M5 5L19 19 M5 19L19 5',
    plus: 'M4 12H20 M12 4V20', minus: 'M4 12H20', play: 'M6 3L21 12L6 21Z', pause: 'M7 4V20 M17 4V20', next: 'M4 4L16 12L4 20Z M20 4V20',
    star: 'M12 2L15 9L22 10L17 15L18 22L12 18L6 22L7 15L2 10L9 9Z', check: 'M3 12L9 18L21 5',
    grip: 'M5 9H19 M5 15H19', up: 'M12 20V4 M5 11L12 4L19 11', down: 'M12 4V20 M5 13L12 20L19 13'
  } as const;
  export type IconName = keyof typeof paths;
</script>

<script lang="ts">
  let { name, size = 24, filled = false, label }: { name: IconName; size?: number; filled?: boolean; label?: string } = $props();
  const fill = $derived(filled || name === 'play' || name === 'next');
</script>

<svg width={size} height={size} viewBox="0 0 24 24" fill={fill ? 'currentColor' : 'none'} stroke="currentColor"
  stroke-width={name === 'pause' ? 3 : 1.6} stroke-linecap="round" stroke-linejoin="round"
  aria-hidden={label ? undefined : 'true'} role={label ? 'img' : undefined} aria-label={label}><path d={paths[name]} /></svg>
