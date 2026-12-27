<script lang="ts">
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
  import BeansList from '#lib/BeansList.svelte';
  import JournalList from '#lib/JournalList.svelte';
  import ModuleOff from '#lib/ModuleOff.svelte';
  let beanOpen = $state(false);
</script>

<h1 class="title">{tr(settings.lang, 'journal')}</h1>
{#if settings.journal}
  <BeansList onopen={open => beanOpen = open} />
  {#if !beanOpen}<JournalList />{/if}
{:else}
  <ModuleOff />
{/if}
