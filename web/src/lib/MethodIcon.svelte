<script lang="ts">
  // Line-only glyph from methods.json (24×24 path, stroke only).
  let { d, size = 28 }: { d: string; size?: number } = $props();
</script>

<svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5"
  stroke-linecap="square" stroke-linejoin="miter" aria-hidden="true"><path {d} /></svg>
