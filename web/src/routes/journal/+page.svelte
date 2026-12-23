<script lang="ts">
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import JournalList from '#lib/JournalList.svelte';
  import ModuleOff from '#lib/ModuleOff.svelte';
</script>

<h1 class="title">{tr(settings.lang, 'journal')}</h1>
{#if settings.journal}
  <JournalList />
{:else}
  <ModuleOff />
{/if}
