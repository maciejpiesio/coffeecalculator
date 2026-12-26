<script lang="ts">
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import BeansList from '#lib/BeansList.svelte';
  import JournalList from '#lib/JournalList.svelte';
  import ModuleOff from '#lib/ModuleOff.svelte';
</script>

<h1 class="title">{tr(settings.lang, 'journal')}</h1>
{#if settings.journal}
  <BeansList />
  <JournalList />
{:else}
  <ModuleOff />
{/if}
