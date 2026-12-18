<script lang="ts">
  // Line-only glyph from methods.json (24×24 path, stroke only), same geometry as Android.
  let { d, size = 28 }: { d: string; size?: number } = $props();
</script>

<svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"
  stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path {d} /></svg>
