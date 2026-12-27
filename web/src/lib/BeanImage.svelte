<script lang="ts">
  import { beanImage } from '#lib/swiss.svelte.ts';
  // A stored package picture; blob overrides it with a picture not saved yet. Nothing is shown when it is missing.
  let { id, blob = null, alt, size = 96 }: { id: string | null; blob?: Blob | null; alt: string; size?: number } = $props();
  let url = $state<string | null>(null);
  $effect(() => {
    let gone = false, made: string | null = null;
    const show = (b: Blob | null) => { if (gone || !b) return; made = URL.createObjectURL(b); url = made; };
    url = null;
    if (blob) show(blob); else if (id) void beanImage(id).then(show);
    return () => { gone = true; if (made) URL.revokeObjectURL(made); };
  });
</script>

{#if url}<img src={url} {alt} width={size} height={size} style:width="{size}px" style:height="{size}px" />{/if}

<style>
  img { object-fit: cover; display: block; border: 1px solid var(--hair); }
</style>
