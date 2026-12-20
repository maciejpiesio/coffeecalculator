package app.coffeecalc.domain

import kotlinx.serialization.Serializable

/** One release in shared/data/changelog.json (newest first). */
@Serializable
data class Release(val version: String, val date: String, val items: List<Txt>)

fun parseChangelog(raw: String): List<Release> = json.decodeFromString(raw)

/** The entry to pop up after an update: only when enabled, not seen yet, and the running version has one. */
fun whatsNew(log: List<Release>, current: String, seen: String?, enabled: Boolean): Release? =
    if (!enabled || seen == current) null else log.firstOrNull { it.version == current }
