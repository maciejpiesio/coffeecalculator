/// <reference types="@unplugin-pwa/core/info" />
/// <reference types="@unplugin-pwa/core/vanillajs" />
// See https://svelte.dev/docs/kit/types#app.d.ts
declare global {
  namespace App {
    // Shallow history entry while the full-screen brew view is open, so Back returns to the app.
    interface PageState { brew?: boolean }
  }
}
export {};
