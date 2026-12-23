<script lang="ts">
  import { resolve } from '$app/paths';
  import { settings } from '#lib/settings.svelte.ts';
  import { tr } from '#lib/i18n.ts';
</script>

<p>{tr(settings.lang, 'moduleOff')} <a href={resolve('/settings') + '?s=general'}>{tr(settings.lang, 'settings')} → {tr(settings.lang, 'general')}</a></p>
