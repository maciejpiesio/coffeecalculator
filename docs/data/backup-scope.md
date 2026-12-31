# What Export JSON preserves

Export JSON is a portable data export for moving or merging your saved data between Dial on web and Android. It is not a complete backup of an installation. The export scope is stated beside the export button in both apps.

The version-1 file includes:

- Own recipes, including their source, contributor and inverted-method flag. Built-in recipes come with the app and are not exported separately.
- Saved journal entries, with their annotations and any stored brew, water and equipment snapshots.
- Coffee profiles, including finished and archived coffees, inventory events and package-image metadata.
- Your water profiles, including archived profiles.
- Your grinder instances, including archived instances and calibration history. Built-in grinder models come with the app.

Package-image bytes are optional. The default export omits them; choose **Include images** to carry the pictures. When an imported file does not contain a picture and it is not already stored on that device, Dial imports the coffee without that image metadata and counts the missing image.

The file does not include settings, favourites, gear order, hidden methods, module switches, machine specifications, statistics preferences, the last brew configuration, an active timer/session, or local deletion records. Turning off a module does not delete its saved data or exclude that data from export.

## Import merges data

Import adds or merges data rather than replacing the device with an earlier snapshot. An existing journal entry keeps its saved content on an ID clash. Identical recipe content is deduplicated; recipes that differ in content are kept, with a new ID when necessary. Existing coffee profiles retain their fields while inventory events are joined by event ID. Water profiles use revision and update time; grinder imports join calibration revisions and report conflicts.

A journal entry deleted on a device stays deleted there after an old import or a stale save, including after restart. Those deletion records are local and are not in the file. A fresh device has no such deletion history and can import the entry. Exporting and importing cannot transfer favourites or settings, or reproduce a complete installation state.

A newer document version, damaged JSON, malformed section shape or invalid recipe refuses the import before stored data changes. An invalid individual record in an optional section (journal, coffees, water or grinders) is skipped and counted; valid records still import. An invalid incoming record never replaces existing valid data.

## Keep the original when damage is reported

Web storage readers retain recognized content and drop unknown fields from the normal export. Genuinely invalid records are skipped and activate the existing data-damage banner; their originals remain in IndexedDB. Android stores preserve damaged originals before cleaning a persisted file. A normal export contains recognized live data, not a recovery copy of malformed records. Keep the original import file and local app data when investigating damage; do not clear storage or uninstall before recovering anything you need.

These regression checks cover historical exported files and cross-platform domain round trips. They do not establish protection against every power loss, disk failure, browser eviction or operating-system interruption. Keep a separate copy of the JSON export, with image bytes when needed, and retain your source files.
