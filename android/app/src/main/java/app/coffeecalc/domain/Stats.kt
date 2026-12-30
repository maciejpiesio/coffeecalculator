package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.pow

// 1.19.0 statistics (docs/superpowers/specs/2026-12-30-insights.md, vectors shared/test-vectors/stats-*.json).
// Everything is computed from stored data and never stored; web twin: web/src/lib/stats.ts.

val PERIODS = listOf("7d", "30d", "90d", "year", "all", "custom")

@Serializable
data class StatsRange(val from: String? = null, val to: String? = null)

/** A period: a range of local dates, or an error code (date | order) for an invalid custom range. */
data class Period(val range: StatsRange?, val error: String? = null)

fun localDate(at: Long, tz: String): LocalDate = Instant.ofEpochMilli(at).atZone(ZoneId.of(tz)).toLocalDate()

private val ISO_DAY = Regex("\\d{4}-\\d{2}-\\d{2}")
private fun realDate(s: String?): LocalDate? = s?.takeIf { ISO_DAY.matches(it) }?.let { runCatching { LocalDate.parse(it).takeIf { d -> d.year in 1970..9999 } }.getOrNull() }

/** Calendar days in [tz], never now − N × 24 h, so a DST day is still one day. */
fun period(kind: String, now: Long, tz: String, custom: StatsRange? = null): Period {
    val today = localDate(now, tz)
    fun last(n: Long) = Period(StatsRange(today.minusDays(n - 1).toString(), today.toString()))
    return when (kind) {
        "7d" -> last(7)
        "30d" -> last(30)
        "90d" -> last(90)
        "year" -> Period(StatsRange(LocalDate.of(today.year, 1, 1).toString(), today.toString()))
        "custom" -> {
            val from = realDate(custom?.from)
            val to = realDate(custom?.to)
            if (from == null || to == null) Period(null, "date")
            else if (from > to) Period(null, "order")
            else Period(StatsRange(from.toString(), to.toString()))
        }
        else -> Period(StatsRange(null, null))
    }
}

fun inRange(date: LocalDate, range: StatsRange): Boolean {
    val d = date.toString()
    return (range.from == null || d >= range.from) && (range.to == null || d <= range.to)
}

fun entriesIn(entries: List<JournalEntry>, range: StatsRange, tz: String) =
    sortJournal(entries.filter { inRange(localDate(it.brewedAt, tz), range) })

/** day ≤ 31 days, week ≤ 183, else month; the span of all runs from the earliest entry to the later of today and the latest. */
fun granularity(range: StatsRange, dates: List<LocalDate>, now: Long, tz: String): String? {
    if (dates.isEmpty()) return null
    val today = localDate(now, tz)
    val from = range.from?.let(LocalDate::parse) ?: dates.min()
    val to = range.to?.let(LocalDate::parse) ?: maxOf(today, dates.max())
    val span = ChronoUnit.DAYS.between(from, to) + 1
    return if (span <= 31) "day" else if (span <= 183) "week" else "month"
}

fun bucketStart(date: LocalDate, g: String): LocalDate = when (g) {
    "week" -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    "month" -> date.withDayOfMonth(1)
    else -> date
}

// ---- keys ----

/** Hardware key: instance + calibration revision; an instance without a revision is its own labelled legacy group, never revision 1. */
fun grinderKey(e: JournalEntry): String? = e.grinderInstanceId?.let { "$it#${e.calibrationRev?.toString() ?: "legacy"}" } ?: e.grinderId
fun legacyRevKey(key: String?) = key?.endsWith("#legacy") == true
val LEGACY_REV_NAME = Txt("bez rewizji kalibracji", "no calibration revision")

/**
 * D-32 equipment of consecutive entries (comparison h9Equipment and equipment): "same", "other" for a known different model,
 * instance, calibration revision or burrs, else "unknown" (e.g. model-only next to an instance: it may be the same device).
 */
private fun equipmentOf(a: JournalEntry, b: JournalEntry): String {
    if (a.grinderId.isNullOrEmpty() && b.grinderId.isNullOrEmpty() && a.grinderInstanceId.isNullOrEmpty() && b.grinderInstanceId.isNullOrEmpty() || h9Equipment(a, b)) return "same"
    if (equipment(a, b).different) return "other"
    // One instance without a revision on both sides is the same labelled legacy group (F11).
    val k = grinderKey(a)
    return if (legacyRevKey(k) && k == grinderKey(b) && a.grinderId == b.grinderId) "same" else "unknown"
}

/** D-32: another recorded recipe definition beyond the shown levers (comparison details); a legacy entry without a snapshot is unknown, not other. */
private fun otherDefinition(a: JournalEntry, b: JournalEntry) = a.recipeId != b.recipeId ||
    a.brewSnapshot != null && b.brewSnapshot != null && comparisonDetails(a, b).any { it.field == "recipe" || it.field == "recipeDefinition" }

/** Consecutive entries are compared only on the same physical grinder and the same recipe definition. */
private fun sameSetup(a: JournalEntry, b: JournalEntry) = equipmentOf(a, b) == "same" && !otherDefinition(a, b)

fun statsStep(e: JournalEntry, grinders: List<Grinder>): Int? = e.entryGrinder(grinders)?.let { parseSetting(it, e.grind) }

private fun r1(x: Double) = Math.round(x * 10) / 10.0

data class Chem(val gh: Double, val kh: Double) {
    val key get() = "${plainNumber(gh)}/${plainNumber(kh)}"
}

fun chem(e: JournalEntry): Chem? = e.waterSnapshot?.let { Chem(r1(it.result.gh), r1(it.result.kh)) }

/** A JS-style number: no fraction when whole. */
fun plainNumber(x: Double): String = if (x == Math.floor(x) && abs(x) < 1e15) x.toLong().toString() else x.toString()

private fun tenths(g: Double) = Math.round(g * 10)
private fun grams(es: List<JournalEntry>) = es.sumOf { tenths(it.dose) } / 10.0
private fun mean(xs: List<Int>): Double? = if (xs.isEmpty()) null else xs.sum().toDouble() / xs.size
private fun ratings(es: List<JournalEntry>) = es.mapNotNull { it.rating }
private val older = compareBy<JournalEntry> { it.brewedAt }.thenBy { it.id }
private fun chrono(es: List<JournalEntry>) = es.sortedWith(older)
private fun newest(es: List<JournalEntry>) = sortJournal(es).first()

/** Grind compared on the entry's grinder: step when both parse, else trimmed text; another grinder is another grind. */
private fun grindValue(e: JournalEntry, grinders: List<Grinder>): String =
    "${e.grinderId}|${statsStep(e, grinders)?.toString() ?: ("t:" + e.grind.orEmpty().trim())}"

val PARAMS = listOf("recipe", "bean", "grinder", "grind", "tempC", "ratio", "dose", "water")
/** Changes-chart parameters: PARAMS plus the unknown-equipment event (D-32). */
val CHANGE_PARAMS = listOf("recipe", "bean", "grinder", "grinderUnknown", "grind", "tempC", "ratio", "dose", "water")

private fun paramValue(p: String, e: JournalEntry, grinders: List<Grinder>): Any? = when (p) {
    "recipe" -> e.recipeId
    "bean" -> e.beanId
    "grinder" -> e.grinderId
    "grind" -> grindValue(e, grinders)
    "tempC" -> e.tempC
    "ratio" -> Math.round(e.ratio * 10)
    "dose" -> Math.round(e.dose * 10)
    else -> chem(e)
}

/** The dial-in comparable() with water by chemistry (rounded result GH/KH) instead of profile id and revision. */
fun differences(a: JournalEntry, b: JournalEntry, grinders: List<Grinder>): List<String> = buildList {
    if (a.recipeId != b.recipeId) add("recipe")
    if (a.beanId != b.beanId) add("bean")
    if (a.grinderId != b.grinderId) { add("grinder"); add("grind") }
    else {
        val g = a.entryGrinder(grinders)
        val sa = g?.let { grindStep(a.grind, it) }
        val sb = g?.let { grindStep(b.grind, it) }
        if (if (sa != null && sb != null) sa != sb else a.grind.orEmpty().trim() != b.grind.orEmpty().trim()) add("grind")
    }
    if (a.tempC != b.tempC) add("tempC")
    if (Math.round(a.ratio * 10) != Math.round(b.ratio * 10)) add("ratio")
    if (Math.round(a.dose * 10) != Math.round(b.dose * 10)) add("dose")
    if (chem(a) != chem(b)) add("water")
}

/** The parameters of [params] that take more than one value among [es]. */
fun confounders(es: List<JournalEntry>, params: List<String>, grinders: List<Grinder>) =
    params.filter { p -> es.map { paramValue(p, it, grinders) }.distinct().size > 1 }

// ---- ranking ----

private fun <K : Comparable<K>> nullLast(a: K?, b: K?) = when { a == b -> 0; a == null -> 1; b == null -> -1; else -> a.compareTo(b) }

/** Most brews: count desc, then the newest brewedAt desc, then the key asc (null last). */
private fun <K : Comparable<K>> byCount(groups: Map<out K?, List<JournalEntry>>): List<Pair<K?, List<JournalEntry>>> =
    groups.toList().sortedWith { a, b ->
        b.second.size.compareTo(a.second.size).takeIf { it != 0 }
            ?: b.second.maxOf { it.brewedAt }.compareTo(a.second.maxOf { it.brewedAt }).takeIf { it != 0 }
            ?: nullLast(a.first, b.first)
    }

/** Best: only groups with ≥ 3 rated, by mean desc, rated count desc, newest desc, key asc. */
private fun best(groups: Map<String, List<JournalEntry>>): List<Pair<String, List<JournalEntry>>> =
    groups.toList().filter { ratings(it.second).size >= 3 }.sortedWith { a, b ->
        val ra = ratings(a.second); val rb = ratings(b.second)
        mean(rb)!!.compareTo(mean(ra)!!).takeIf { it != 0 } ?: rb.size.compareTo(ra.size).takeIf { it != 0 }
            ?: b.second.maxOf { it.brewedAt }.compareTo(a.second.maxOf { it.brewedAt }).takeIf { it != 0 }
            ?: a.first.compareTo(b.first)
    }

private fun beanNames(beans: List<Bean>, es: List<JournalEntry>): Map<String, String?> {
    val latest = mutableMapOf<String, JournalEntry>()
    for (e in es) e.beanId?.let { id ->
        val prev = latest[id]
        if (prev == null || e.brewedAt > prev.brewedAt || e.brewedAt == prev.brewedAt && e.id < prev.id) latest[id] = e
    }
    val names = latest.mapValues { it.value.bean }.toMutableMap()
    for (b in beans.asReversed()) names[b.id] = b.name
    return names
}

fun beanName(beanId: String, beans: List<Bean>, es: List<JournalEntry>): String? = beanNames(beans, es)[beanId]

// ---- cost (an estimate) ----

data class Cost(val amount: Double, val currency: String?)

private fun entryCosts(beans: List<Bean>): (JournalEntry) -> Cost? {
    val byId = beans.asReversed().associateBy { it.id }
    val bags = mutableMapOf<String, List<BagEvent>>()
    return cost@{ e ->
        val bean = byId[e.beanId] ?: return@cost null
        val list = bags.getOrPut(bean.id) { bean.stock?.let { activeEvents(it).filterIsInstance<BagEvent>() }.orEmpty() }
        var lo = 0; var hi = list.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (list[mid].at <= e.brewedAt) lo = mid + 1 else hi = mid }
        val bag = list.getOrNull(lo - 1)
        val price = if (bag != null) bag.price else bean.price
        val grams = if (bag != null) bag.grams else bean.stock?.grams
        val currency = if (bag != null) bag.currency else bean.currency
        if (price == null || grams == null || !(grams > 0)) return@cost null
        Cost(e.dose * price / grams, currency)
    }
}

/** The newest active bag at brewedAt, else the first bag; a bag never borrows a missing price. */
fun entryCost(e: JournalEntry, beans: List<Bean>): Cost? = entryCosts(beans)(e)

@Serializable data class Spend(val currency: String?, val amount: Double, val brews: Int, val perBrew: Double)

private fun spendOf(es: List<JournalEntry>, beans: List<Bean>): Pair<List<Spend>, Int> {
    val costOf = entryCosts(beans)
    val costs = chrono(es).map(costOf)
    val priced = costs.filterNotNull()
    val spend = priced.groupBy { it.currency }.map { (c, xs) -> val sum = xs.sumOf { it.amount }; Spend(c, sum, xs.size, sum / xs.size) }
        .sortedWith { a, b -> nullLast(a.currency, b.currency) }
    return spend to costs.count { it == null }
}

// ---- STATS-001 overview ----

@Serializable data class MethodShare(val method: String, val brews: Int, val share: Double)
@Serializable data class TopGrinder(val key: String, val grinderId: String?, val instanceId: String?, val name: String?, val brews: Int)
@Serializable data class TopBean(val beanId: String, val name: String?, val brews: Int)
@Serializable data class BestBean(val beanId: String, val name: String?, val avgRating: Double, val rated: Int, val brews: Int)
@Serializable data class BestRecipe(val recipeId: String, val name: Txt, val avgRating: Double, val rated: Int, val brews: Int)

@Serializable
data class Overview(val brews: Int, val rated: Int, val avgRating: Double?, val coffeeGrams: Double, val spend: List<Spend>, val unpriced: Int,
    val methods: List<MethodShare>, val grinder: TopGrinder?, val bean: TopBean?, val bestBean: BestBean?, val recipes: List<BestRecipe>)

private fun methodShares(es: List<JournalEntry>) =
    byCount(es.groupBy { it.method }).map { (m, xs) -> MethodShare(m!!, xs.size, xs.size.toDouble() / es.size) }

private fun bestBeanOf(es: List<JournalEntry>, names: Map<String, String?>) = best(es.filter { it.beanId != null }.groupBy { it.beanId!! }).firstOrNull()
    ?.let { (id, xs) -> BestBean(id, names[id], mean(ratings(xs))!!, ratings(xs).size, xs.size) }

/** [entries] are all stored entries; only those inside [range] count. */
fun overview(entries: List<JournalEntry>, beans: List<Bean>, range: StatsRange, tz: String): Overview {
    val es = entriesIn(entries, range, tz)
    val names = beanNames(beans, es)
    val (spend, unpriced) = spendOf(es, beans)
    val grinder = byCount(es.filter { grinderKey(it) != null }.groupBy { grinderKey(it) }).firstOrNull()?.let { (k, xs) ->
        val n = newest(xs); TopGrinder(k!!, n.grinderId, n.grinderInstanceId, n.grinderName, xs.size)
    }
    val bean = byCount(es.filter { it.beanId != null }.groupBy { it.beanId }).firstOrNull()?.let { (id, xs) -> TopBean(id!!, names[id], xs.size) }
    val recipes = best(es.groupBy { it.recipeId }).take(3).map { (id, xs) -> BestRecipe(id, newest(xs).recipeName, mean(ratings(xs))!!, ratings(xs).size, xs.size) }
    return Overview(es.size, ratings(es).size, mean(ratings(es)), grams(es), spend, unpriced, methodShares(es).take(3), grinder, bean,
        bestBeanOf(es, names), recipes)
}

// ---- STATS-002 trends ----

@Serializable data class Bucket(val start: String, val n: Int, val mean: Double, val min: Double, val max: Double)
@Serializable data class Series(val key: String, val n: Int, val buckets: List<Bucket>, val shown: Boolean, val reason: String?, val value: Double? = null)
@Serializable data class NumericChart(val id: String, val series: List<Series>)
/** [beanScope] "unidentified": a predecessor by chronology without a beanId; descriptive, never a learning trial. */
@Serializable data class ChangeEvent(val entryId: String, val previousId: String, val params: List<String>, val beanScope: String? = null)
@Serializable data class ParamBar(val param: String, val n: Int)
@Serializable data class ChangesChart(val id: String, val n: Int, val shown: Boolean, val events: List<ChangeEvent>, val bars: List<ParamBar>)
@Serializable data class GramBucket(val start: String, val grams: Double, val n: Int)
@Serializable data class BeanGrams(val beanId: String?, val name: String?, val grams: Double, val n: Int)
@Serializable data class BeansChart(val id: String, val n: Int, val shown: Boolean, val buckets: List<GramBucket>, val beans: List<BeanGrams>)
@Serializable data class MethodsChart(val id: String, val n: Int, val shown: Boolean, val bars: List<MethodShare>)
@Serializable data class TagCount(val tag: String, val n: Int)
@Serializable data class TasteChart(val id: String, val n: Int, val shown: Boolean, val bars: List<TagCount>)
@Serializable data class WaterGroup(val key: String, val name: String?, val gh: Double, val kh: Double, val n: Int, val rated: Int,
    val avgRating: Double?, val enough: Boolean)
/** [basis]: the groups are approximate recorded GH/KH bins, never exact composition or learning equality. */
@Serializable data class WaterChart(val id: String, val n: Int, val shown: Boolean, val groups: List<WaterGroup>, val confounders: List<String>,
    val basis: String = WATER_BASIS)

const val WATER_BASIS = "similarRecordedGhKh"

@Serializable
data class Trends(val granularity: String?, val rating: NumericChart, val grind: NumericChart, val time: NumericChart, val temp: NumericChart,
    val changes: ChangesChart, val beans: BeansChart, val methods: MethodsChart, val taste: TasteChart, val water: WaterChart)

private class Point(val date: LocalDate, val value: Double)

private fun series(key: String, points: List<Point>, g: String): Series {
    val buckets = points.groupBy { bucketStart(it.date, g) }.toSortedMap().map { (start, ps) ->
        val v = ps.map { it.value }; Bucket(start.toString(), v.size, v.sum() / v.size, v.min(), v.max())
    }
    val values = points.map { it.value }
    return when {
        values.size < 5 || buckets.size < 3 -> Series(key, values.size, buckets, false, "few")
        values.distinct().size == 1 -> Series(key, values.size, buckets, false, "flat", values.first())
        else -> Series(key, values.size, buckets, true, null)
    }
}

private fun seriesBy(es: List<JournalEntry>, tz: String, g: String, key: (JournalEntry) -> String?, value: (JournalEntry) -> Double?) =
    chrono(es).mapNotNull { e -> key(e)?.let { k -> value(e)?.let { k to Point(localDate(e.brewedAt, tz), it) } } }
        .groupBy({ it.first }, { it.second }).map { (k, ps) -> series(k, ps, g) }
        .sortedWith(compareByDescending<Series> { it.n }.thenBy { it.key })

val TASTE_ORDER = TASTES + TASTE_DETAILS

private val RECIPE_PARAMS = listOf("recipe", "bean", "grinder", "grind", "tempC", "ratio", "dose")

fun waterGroups(es: List<JournalEntry>): List<Pair<WaterGroup, List<JournalEntry>>> =
    es.filter { chem(it) != null }.groupBy { chem(it)!! }.toList().sortedWith(compareBy<Pair<Chem, List<JournalEntry>>> { it.first.gh }.thenBy { it.first.kh })
        .map { (c, xs) ->
            val r = ratings(xs)
            WaterGroup(c.key, newest(xs).waterSnapshot!!.name, c.gh, c.kh, xs.size, r.size, mean(r), r.size >= 3) to xs
        }

/** previousEntry (Insight.kt) for many entries: each recipe + bean list in sortJournal order once, then a binary search per lookup. */
internal fun previousIndex(entries: List<JournalEntry>): (JournalEntry) -> JournalEntry? {
    val lists = sortJournal(entries).groupBy { it.recipeId to it.beanId }
    return { entry ->
        val l = lists[entry.recipeId to entry.beanId].orEmpty()
        var lo = 0; var hi = l.size // first index with brewedAt < entry.brewedAt (brewedAt descending)
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (l[mid].brewedAt < entry.brewedAt) hi = mid else lo = mid + 1 }
        l.getOrNull(lo)
    }
}

fun trends(entries: List<JournalEntry>, range: StatsRange, tz: String, now: Long, grinders: List<Grinder>, beans: List<Bean> = emptyList()): Trends {
    val es = entriesIn(entries, range, tz)
    val names = beanNames(beans, es)
    val g = granularity(range, es.map { localDate(it.brewedAt, tz) }, now, tz) ?: "day"
    val rating = NumericChart("rating", listOf(series("all", chrono(es).mapNotNull { e -> e.rating?.let { Point(localDate(e.brewedAt, tz), it.toDouble()) } }, g)))
    val grind = NumericChart("grind", seriesBy(es, tz, g, { e -> grinderKey(e)?.let { "${e.method}|$it" } }, { statsStep(it, grinders)?.toDouble() }))
    val time = NumericChart("time", seriesBy(es, tz, g, { it.method }, { it.actualSec?.toDouble() }))
    val temp = NumericChart("temp", seriesBy(es, tz, g, { it.method }, { it.tempC }))

    val previousOf = previousIndex(entries)
    val events = chrono(es).mapNotNull { e ->
        previousOf(e)?.let { p ->
            // D-32: other equipment or another recipe definition is its own labelled event, never a grind (or other parameter) change.
            val eq = equipmentOf(p, e)
            val own = listOfNotNull("recipe".takeIf { otherDefinition(p, e) }, when (eq) { "other" -> "grinder"; "unknown" -> "grinderUnknown"; else -> null })
            (own.ifEmpty { differences(p, e, grinders).filter { it != "recipe" && it != "bean" } }).takeIf { it.isNotEmpty() }
                ?.let { ChangeEvent(e.id, p.id, it, if (e.beanId == null) "unidentified" else null) }
        }
    }
    val bars = CHANGE_PARAMS.map { p -> ParamBar(p, events.count { p in it.params }) }.filter { it.n > 0 }
    val changes = ChangesChart("changes", events.size, events.size >= 3, events, bars)

    val gramBuckets = es.groupBy { bucketStart(localDate(it.brewedAt, tz), g) }.toSortedMap().map { (s, xs) -> GramBucket(s.toString(), grams(xs), xs.size) }
    val beanGrams = es.groupBy { it.beanId }.map { (id, xs) -> Triple(id, xs, tenths(grams(xs))) }.sortedWith { a, b ->
        b.third.compareTo(a.third).takeIf { it != 0 } ?: (if ((a.first == null) != (b.first == null)) (if (a.first == null) 1 else -1) else 0).takeIf { it != 0 }
            ?: b.second.size.compareTo(a.second.size).takeIf { it != 0 } ?: nullLast(a.first, b.first)
    }.map { (id, xs, _) -> BeanGrams(id, names[id], grams(xs), xs.size) }
    val beansChart = BeansChart("beans", es.size, es.size >= 5 && gramBuckets.size >= 2, gramBuckets, beanGrams)

    val shares = methodShares(es)
    val methods = MethodsChart("methods", es.size, es.size >= 5 && shares.size >= 2, shares)

    val tagged = es.map { it.taste.orEmpty() + it.tasteDetail.orEmpty() }.filter { it.isNotEmpty() }
    val taste = TasteChart("taste", tagged.size, tagged.size >= 5,
        TASTE_ORDER.map { t -> TagCount(t, tagged.count { t in it }) }.filter { it.n > 0 })

    val groups = waterGroups(es)
    val enough = groups.filter { it.first.enough }
    val water = WaterChart("water", groups.sumOf { it.first.n }, enough.size >= 2, groups.map { it.first },
        if (enough.size >= 2) confounders(enough.flatMap { it.second }, RECIPE_PARAMS, grinders) else emptyList())
    return Trends(g, rating, grind, time, temp, changes, beansChart, methods, taste, water)
}

// ---- STATS-003 insights ----

@Serializable data class InsightRun(val avgRating: Double, val rated: Int, val entries: List<String>)
@Serializable data class WaterSide(val name: String?, val gh: Double, val kh: Double, val avgRating: Double, val rated: Int)

@Serializable
data class StatsInsight(
    val kind: String, val n: Int, val small: Boolean,
    val recipeId: String? = null, val recipeName: Txt? = null, val beanId: String? = null, val beanName: String? = null,
    val grinderId: String? = null, val from: String? = null, val to: String? = null, val direction: String? = null,
    val before: InsightRun? = null, val after: InsightRun? = null,
    val better: WaterSide? = null, val other: WaterSide? = null, val hardness: String? = null, val confounders: List<String>? = null,
    val method: String? = null, val grinderKey: String? = null, val grinderName: String? = null, val rated: Int? = null,
    val brews: Int? = null, val total: Int? = null,
)

val INSIGHT_KINDS = listOf("grindChange", "waterBean", "grindRange", "mostRepeated")

private fun grindText(e: JournalEntry, grinders: List<Grinder>): String {
    val g = e.entryGrinder(grinders)
    return g?.let { gr -> statsStep(e, grinders)?.let { grindLabel(it, gr) } } ?: e.grind.orEmpty().trim()
}

/** Type 7 quantile (linear between order statistics), as R and numpy default. */
fun quantile(sorted: List<Double>, p: Double): Double {
    val h = (sorted.size - 1) * p
    val lo = Math.floor(h).toInt()
    val hi = minOf(lo + 1, sorted.size - 1)
    return sorted[lo] + (h - lo) * (sorted[hi] - sorted[lo])
}

private fun run(xs: List<JournalEntry>) = InsightRun(mean(ratings(xs)) ?: 0.0, ratings(xs).size, xs.map { it.id })

fun insights(entries: List<JournalEntry>, beans: List<Bean>, range: StatsRange, tz: String, grinders: List<Grinder>): List<StatsInsight> {
    val es = entriesIn(entries, range, tz)
    val names = beanNames(beans, es)
    val out = mutableListOf<Pair<String, StatsInsight>>()
    fun same(a: JournalEntry, b: JournalEntry) = differences(a, b, grinders).isEmpty() && sameSetup(a, b)

    for ((key, chain0) in es.filter { it.beanId != null }.groupBy { "${it.recipeId}|${it.beanId}" }) {
        val c = chrono(chain0)
        val k = (c.size - 1 downTo 1).firstOrNull { differences(c[it - 1], c[it], grinders) == listOf("grind") && sameSetup(c[it - 1], c[it]) } ?: continue
        val after = c.drop(k)
        if (after.any { !same(c[k], it) }) continue
        var j = k - 1
        while (j > 0 && same(c[j - 1], c[k - 1])) j--
        val before = c.subList(j, k)
        val b = run(before); val a = run(after)
        if (b.rated < 2 || a.rated < 3 || abs(a.avgRating - b.avgRating) < 0.5) continue
        val n = a.rated + b.rated
        out += key to StatsInsight("grindChange", n, n < 10, recipeId = c[k].recipeId, recipeName = newest(c).recipeName, beanId = c[k].beanId,
            beanName = names[c[k].beanId], grinderId = c[k].grinderId, from = grindText(c[k - 1], grinders),
            to = grindText(c[k], grinders), direction = if (a.avgRating > b.avgRating) "higher" else "lower", before = b, after = a)
    }

    for ((beanId, xs) in es.filter { it.beanId != null }.groupBy { it.beanId!! }) {
        val enough = waterGroups(xs).filter { it.first.enough }
        if (enough.size < 2) continue
        val order = compareByDescending<Pair<WaterGroup, List<JournalEntry>>> { it.first.avgRating }.thenByDescending { it.first.rated }
            .thenBy { it.first.gh }.thenBy { it.first.kh }
        val hi = enough.sortedWith(order).first()
        val lo = enough.sortedWith(order).last()
        if (hi.first.avgRating!! - lo.first.avgRating!! < 0.5) continue
        fun side(w: WaterGroup) = WaterSide(w.name, w.gh, w.kh, w.avgRating!!, w.rated)
        val n = hi.first.rated + lo.first.rated
        out += beanId to StatsInsight("waterBean", n, n < 10, beanId = beanId, beanName = names[beanId],
            better = side(hi.first), other = side(lo.first),
            hardness = if (hi.first.gh < lo.first.gh) "softer" else if (hi.first.gh > lo.first.gh) "harder" else null,
            confounders = confounders(hi.second + lo.second, RECIPE_PARAMS - "bean", grinders))
    }

    for ((key, xs) in es.filter { grinderKey(it) != null && it.rating != null && statsStep(it, grinders) != null }
        .groupBy { "${it.method}|${grinderKey(it)}" }) {
        val top = xs.filter { it.rating!! >= 4 }
        if (top.size < 5) continue
        val steps = top.map { statsStep(it, grinders)!!.toDouble() }.sorted()
        val n = newest(xs)
        val g = n.entryGrinder(grinders)!!
        out += key to StatsInsight("grindRange", top.size, top.size < 10, method = n.method, grinderKey = grinderKey(n), grinderId = n.grinderId,
            grinderName = n.grinderName ?: g.name, from = grindLabel(Math.round(quantile(steps, 0.25)).toInt(), g),
            to = grindLabel(Math.round(quantile(steps, 0.75)).toInt(), g), rated = xs.size)
    }

    val counts = byCount(es.groupBy { it.recipeId })
    counts.firstOrNull()?.let { (id, xs) ->
        if (xs.size >= 5 && (counts.size < 2 || xs.size > counts[1].second.size))
            out += id!! to StatsInsight("mostRepeated", xs.size, xs.size < 10, recipeId = id, recipeName = newest(xs).recipeName, brews = xs.size, total = es.size)
    }
    return out.sortedWith(compareBy<Pair<String, StatsInsight>> { INSIGHT_KINDS.indexOf(it.second.kind) }.thenByDescending { it.second.n }.thenBy { it.first })
        .map { it.second }
}

/** 1 decimal, half-up; a decimal comma in Polish. */
fun decimal1(x: Double, lang: String): String {
    val t = Math.round(x * 10)
    val sign = if (t < 0) "-" else ""
    return "$sign${abs(t) / 10}${if (lang == "pl") "," else "."}${abs(t) % 10}"
}

private fun hardnessNumber(x: Double, lang: String) = if (x == Math.floor(x)) x.toLong().toString() else decimal1(x, lang)

fun brewsWord(n: Int, lang: String): String = if (lang != "pl") (if (n == 1) "brew" else "brews") else when {
    n == 1 -> "parzenie"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "parzenia"
    else -> "parzeń"
}

private fun overRatings(n: Int, lang: String) = if (lang == "pl") (if (n == 1) "przy 1 ocenie" else "przy $n ocenach")
    else (if (n == 1) "over 1 rating" else "over $n ratings")

val PARAM_NAMES = mapOf(
    "recipe" to Txt("przepis", "recipe"), "bean" to Txt("kawa", "coffee"), "grinder" to Txt("młynek", "grinder"),
    "grind" to Txt("mielenie", "grind"), "tempC" to Txt("temperatura", "temperature"), "ratio" to Txt("proporcja", "ratio"),
    "dose" to Txt("dawka", "dose"), "water" to Txt("woda", "water"),
)

/** Changes-chart labels: equipment and recipe-definition events are their own events (D-32). */
val CHANGE_NAMES = PARAM_NAMES + mapOf("recipe" to Txt("inna definicja przepisu", "other recipe definition"), "grinder" to Txt("inny młynek", "other grinder"),
    "grinderUnknown" to Txt("nie da się porównać młynka", "grinder not comparable"))

/** Descriptive wording only: what the records show together, never a cause (bannedWords in stats-insights.json). */
fun insightText(i: StatsInsight, lang: String, methodName: (String) -> String): String {
    val pl = lang == "pl"
    val text = when (i.kind) {
        "grindChange" -> {
            val a = i.after!!; val b = i.before!!
            val dir = if (i.direction == "higher") (if (pl) "wyższe" else "higher") else (if (pl) "niższe" else "lower")
            if (pl) "${i.recipeName!!.pl}, ${i.beanName}: od zmiany mielenia z ${i.from} na ${i.to} oceny są $dir: " +
                "${decimal1(a.avgRating, lang)} (${a.rated} ${brewsWord(a.rated, lang)}) wobec ${decimal1(b.avgRating, lang)} (${b.rated} ${brewsWord(b.rated, lang)})."
            else "${i.recipeName!!.en}, ${i.beanName}: since the grind changed from ${i.from} to ${i.to}, ratings are $dir: " +
                "${decimal1(a.avgRating, lang)} (${a.rated} ${brewsWord(a.rated, lang)}) vs ${decimal1(b.avgRating, lang)} (${b.rated} ${brewsWord(b.rated, lang)})."
        }
        "waterBean" -> {
            val h = i.better!!; val o = i.other!!
            fun w(s: WaterSide) = "${s.name} (${hardnessNumber(s.gh, lang)}/${hardnessNumber(s.kh, lang)})"
            val water = if (pl) when (i.hardness) { "softer" -> "z bardziej miękką wodą"; "harder" -> "z twardszą wodą"; else -> "z wodą" }
                else when (i.hardness) { "softer" -> "with the softer water"; "harder" -> "with the harder water"; else -> "with water" }
            val base = if (pl) "${i.beanName}: wyższe oceny $water ${w(h)} niż z ${w(o)}: ${decimal1(h.avgRating, lang)} ${overRatings(h.rated, lang)} wobec " +
                "${decimal1(o.avgRating, lang)} ${overRatings(o.rated, lang)}."
                else "${i.beanName}: higher ratings $water ${w(h)} than with ${w(o)}: ${decimal1(h.avgRating, lang)} ${overRatings(h.rated, lang)} vs " +
                "${decimal1(o.avgRating, lang)} ${overRatings(o.rated, lang)}."
            val c = i.confounders.orEmpty()
            if (c.isEmpty()) base
            else base + (if (pl) " Inne parametry też się różniły: " else " Other settings differed too: ") + c.joinToString(", ") { PARAM_NAMES.getValue(it).of(lang) } + "."
        }
        "grindRange" -> {
            val r = if (i.from == i.to) i.from else "${i.from}–${i.to}"
            val name = i.grinderName.orEmpty() + if (legacyRevKey(i.grinderKey)) ", ${LEGACY_REV_NAME.of(lang)}" else ""
            if (pl) "Twoje parzenia ${methodName(i.method!!)} ocenione na 4–5 miały ustawienie $r ($name). ${i.n} ${brewsWord(i.n, lang)}."
            else "Your ${methodName(i.method!!)} brews rated 4–5 used setting $r ($name). ${i.n} ${brewsWord(i.n, lang)}."
        }
        else -> if (pl) "Najczęściej powtarzany przepis: ${i.recipeName!!.pl} (${i.brews} z ${i.total} parzeń)."
            else "Most repeated recipe: ${i.recipeName!!.en} (${i.brews} of ${i.total} brews)."
    }
    return if (i.small) text + (if (pl) " Mała próba." else " Small sample.") else text
}

// ---- STATS-004 comparisons ----

@Serializable data class Outcome(val field: String, val a: JsonElement, val b: JsonElement)
/** [unknownInputs]: controls the pair cannot show as equal or different (recipeDefinition, bean, grinder, water); [grinderScope]
 *  instance, legacyModel (model only on both sides) or mixed. A short diff never implies an isolated trial. */
@Serializable data class PairCompare(val older: String, val newer: String, val changed: List<String>, val confounded: Boolean, val outcomes: List<Outcome>,
    val unknownInputs: List<String> = emptyList(), val grinderScope: String? = null)

private fun tags(e: JournalEntry) = (e.taste.orEmpty() + e.tasteDetail.orEmpty()).distinct().sorted()
private fun intEl(x: Int?): JsonElement = x?.let { JsonPrimitive(it) } ?: JsonNull

fun comparePair(a: JournalEntry, b: JournalEntry, grinders: List<Grinder>): PairCompare {
    val (o, n) = if (older.compare(a, b) <= 0) a to b else b to a
    val c = controls(o, n, null, grinders)
    val changed = differences(o, n, grinders).filter { it !in listOf("tempC", "ratio", "dose", "water") }.toMutableSet()
    for (p in listOf("grind", "tempC", "ratio", "dose")) if (p in c.different) changed += p
    // Derived masses never count; a captured input edit counts once: "dose" in dose mode, else "input" (water/beverage amount).
    val lever = inputLever(o, n)
    if (lever != null) changed -= "dose"
    if (lever == true) changed += if (n.brewSnapshot!!.input.brewMode == Mode.DOSE) "dose" else "input"
    if ("water" in c.different) changed += "water"
    val pairChanges = PARAMS.filter { it in changed } + listOf("input").filter { it in changed } + comparisonDetails(o, n).map { it.field }
        .filter { it !in listOf("recipe", "waterPlan", "grindStart") && !(it == "timeSec" && "recipe" in changed) }
    val outcomes = buildList {
        if (o.actualSec != n.actualSec) add(Outcome("actualSec", intEl(o.actualSec), intEl(n.actualSec)))
        if (o.rating != n.rating) add(Outcome("rating", intEl(o.rating), intEl(n.rating)))
        if (tags(o) != tags(n)) add(Outcome("taste", JsonArray(tags(o).map(::JsonPrimitive)), JsonArray(tags(n).map(::JsonPrimitive))))
    }
    val u = c.unknown
    val hardware = if (grinderScope(o, n) == "legacyModel") emptyList() else listOf("grinderInstance" to "grinderInstance", "calibrationRev" to "calibration")
    val unknown = (listOf("recipeDefinition" to "recipeDefinition", "bean" to "bean", "grinder" to "grinderModel") + hardware + listOf("water" to "water"))
        .filter { it.second in u }.map { it.first }
    return PairCompare(o.id, n.id, pairChanges, pairChanges.size >= 2, outcomes, unknown, grinderScope(o, n))
}

@Serializable data class LastVsBest(val last: String, val best: String?, val reason: String?, val changed: List<String>? = null,
    val confounded: Boolean? = null, val outcomes: List<Outcome>? = null, val unknownInputs: List<String>? = null, val grinderScope: String? = null)

/** [entryId] null = the newest entry; null with no entries. */
fun lastVsBest(entries: List<JournalEntry>, entryId: String?, grinders: List<Grinder>): LastVsBest? {
    val last = entryId?.let { id -> entries.firstOrNull { it.id == id } } ?: sortJournal(entries).firstOrNull() ?: return null
    if (last.beanId == null) return LastVsBest(last.id, null, "noBean")
    val best = bestFor(entries, last.recipeId, last.beanId) ?: return LastVsBest(last.id, null, "noRated")
    if (best.id == last.id) return LastVsBest(last.id, best.id, "same")
    val p = comparePair(best, last, grinders)
    return LastVsBest(last.id, best.id, null, p.changed, p.confounded, p.outcomes, p.unknownInputs, p.grinderScope)
}

@Serializable data class CompareGroup(val key: String, val n: Int, val rated: Int, val avgRating: Double?, val enough: Boolean, val newest: String,
    val name: JsonElement? = null)
/** [basis] WATER_BASIS for recipeAcrossWater (approximate GH/KH bins), else null. */
@Serializable data class GroupCompare(val shown: Boolean, val groups: List<CompareGroup>, val confounders: List<String>, val basis: String? = null)

private fun group(key: String, xs: List<JournalEntry>, name: JsonElement?): CompareGroup {
    val r = ratings(xs)
    return CompareGroup(key, xs.size, r.size, mean(r), r.size >= 3, newest(xs).id, name)
}

/** mode beanAcrossRecipes(beanId) | recipeAcrossWater(recipeId) | methodAcrossGrind(method, grinderKey), over all entries. */
fun groupCompare(entries: List<JournalEntry>, mode: String, arg: List<String>, grinders: List<Grinder>): GroupCompare {
    val (groups, params) = when (mode) {
        "beanAcrossRecipes" -> {
            val gs = entries.filter { it.beanId == arg[0] }.groupBy { it.recipeId }.map { (id, xs) -> group(id, xs, json.encodeToJsonElement(newest(xs).recipeName)) to xs }
            val (enough, rest) = gs.partition { it.first.enough }
            (enough.sortedWith(compareByDescending<Pair<CompareGroup, List<JournalEntry>>> { it.first.avgRating }.thenBy { it.first.key }) +
                rest.sortedWith(compareByDescending<Pair<CompareGroup, List<JournalEntry>>> { it.first.n }.thenBy { it.first.key })) to
                listOf("grinder", "grind", "water")
        }
        "recipeAcrossWater" -> waterGroups(entries.filter { it.recipeId == arg[0] }).map { (w, xs) -> group(w.key, xs, w.name?.let(::JsonPrimitive)) to xs } to
            listOf("bean", "grinder", "grind", "tempC", "ratio", "dose")
        else -> entries.filter { it.method == arg[0] && grinderKey(it) == arg[1] && statsStep(it, grinders) != null }
            .groupBy { statsStep(it, grinders)!! }.toSortedMap().map { (s, xs) -> group(s.toString(), xs, null) to xs } to
            listOf("recipe", "bean", "tempC", "ratio", "dose", "water")
    }
    val shown = groups.size >= 2
    return GroupCompare(shown, groups.map { it.first }, if (shown) confounders(groups.flatMap { it.second }, params, grinders) else emptyList(),
        WATER_BASIS.takeIf { mode == "recipeAcrossWater" })
}

// ---- STATS-005 CSV ----

/** Math.round(x × 10^d) as plain digits with a dot before the last d; trailing zeros and a bare dot removed; −0 as 0. */
fun csvNum(x: Double, d: Int): String {
    val r = Math.round(x * 10.0.pow(d))
    if (r == 0L) return "0"
    val s = abs(r).toString().padStart(d + 1, '0')
    val frac = s.takeLast(d).trimEnd('0')
    return (if (r < 0) "-" else "") + s.dropLast(d) + if (frac.isEmpty()) "" else ".$frac"
}

private val FORMULA = setOf('=', '+', '-', '@', '\t', '\r')
private val QUOTED = setOf(',', '"', ';', '\t', '\r', '\n')

/** A text cell: the formula guard, then RFC 4180 quoting; ';' and tab are quoted too, so a ';'-separated reader cannot split a cell into a formula. */
fun csvText(s: String): String {
    val t = if (s.isNotEmpty() && s[0] in FORMULA) "'$s" else s
    return if (t.any { it in QUOTED }) "\"" + t.replace("\"", "\"\"") + "\"" else t
}

private sealed interface Cell
private class T(val s: String?) : Cell
private class N(val x: Double?, val d: Int) : Cell
private class B(val b: Boolean?) : Cell

private fun t(s: String?) = T(s)
private fun n(x: Number?, d: Int) = N(x?.toDouble(), d)

private fun csv(header: List<String>, rows: List<List<Cell>>): String = buildString {
    append('\uFEFF')
    append(header.joinToString(",")).append("\r\n")
    for (r in rows) append(r.joinToString(",") { c -> when (c) {
        is T -> c.s?.let(::csvText) ?: ""
        is N -> c.x?.let { csvNum(it, c.d) } ?: ""
        is B -> c.b?.toString() ?: ""
    } }).append("\r\n")
}

val JOURNAL_CSV = listOf("id", "brewed_at", "date", "origin", "recipe_id", "recipe_name_pl", "recipe_name_en", "method", "dose_g", "water_g", "cup_g",
    "ratio", "temp_c", "plan_sec", "actual_sec", "grinder_id", "grinder_name", "grinder_instance_id", "calibration_rev", "grind", "bean_id", "bean",
    "rating", "taste", "taste_detail", "water_profile", "water_gh", "water_kh", "note")
val HISTORY_CSV = listOf("id", "date", "time", "weekday", "method", "recipe_id", "bean_id", "dose_g", "water_g", "ratio", "temp_c", "plan_sec",
    "actual_sec", "delta_sec", "grinder_id", "grind_step", "water_gh", "water_kh", "rating", "cost_estimate", "currency")
val BEANS_CSV = listOf("id", "name", "roaster", "roast", "origin", "region", "producer", "variety", "process", "flavor_notes", "roasted_on",
    "opened_on", "purchased_on", "price", "currency", "tracked", "initial_g", "remaining_g", "negative", "brews", "finished", "archived")
val GRINDER_CSV = listOf("entry_id", "date", "method", "recipe_id", "bean_id", "roast", "grinder_id", "grinder_name", "grinder_instance_id",
    "calibration_rev", "grind", "step", "um_estimate", "dose_g", "rating", "actual_sec")

private val DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx")
private val HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm")
private fun zoned(at: Long, tz: String): ZonedDateTime = Instant.ofEpochMilli(at).atZone(ZoneId.of(tz))

fun journalCsv(entries: List<JournalEntry>, tz: String) = csv(JOURNAL_CSV, chrono(entries).map { e ->
    val z = zoned(e.brewedAt, tz)
    listOf(t(e.id), t(z.format(DATE_TIME)), t(z.toLocalDate().toString()), t(e.origin), t(e.recipeId), t(e.recipeName.pl), t(e.recipeName.en),
        t(e.method), n(e.dose, 1), n(e.water, 0), n(e.cup, 0), n(e.ratio, 2), n(e.tempC, 1), n(e.timeSec, 0), n(e.actualSec, 0), t(e.grinderId),
        t(e.grinderName), t(e.grinderInstanceId), n(e.calibrationRev, 0), t(e.grind), t(e.beanId), t(e.bean), n(e.rating, 0),
        t(e.taste?.joinToString(";")), t(e.tasteDetail?.joinToString(";")), t(e.waterSnapshot?.name), n(e.waterSnapshot?.result?.gh, 1),
        n(e.waterSnapshot?.result?.kh, 1), t(e.note))
})

fun historyCsv(entries: List<JournalEntry>, beans: List<Bean>, grinders: List<Grinder>, tz: String): String {
    val costOf = entryCosts(beans)
    return csv(HISTORY_CSV, chrono(entries).map { e ->
        val z = zoned(e.brewedAt, tz)
        val cost = costOf(e)
        listOf(t(e.id), t(z.toLocalDate().toString()), t(z.format(HOUR_MINUTE)), n(z.dayOfWeek.value, 0), t(e.method), t(e.recipeId), t(e.beanId),
            n(e.dose, 1), n(e.water, 0), n(e.ratio, 2), n(e.tempC, 1), n(e.timeSec, 0), n(e.actualSec, 0),
            n(if (e.actualSec != null && e.timeSec != null) e.actualSec - e.timeSec else null, 0), t(e.grinderId), n(statsStep(e, grinders), 0),
            n(e.waterSnapshot?.result?.gh, 1), n(e.waterSnapshot?.result?.kh, 1), n(e.rating, 0), n(cost?.amount, 2), t(cost?.currency))
    })
}

fun beansCsv(beans: List<Bean>, entries: List<JournalEntry>): String {
    val ledgers = beanLedgers(entries, beans)
    val counts = entries.groupingBy { it.beanId }.eachCount()
    return csv(BEANS_CSV, beans.sortedBy { it.id }.map { b ->
        val bag = currentBag(b)
        val ledger = ledgers.getValue(b.id)
        listOf(t(b.id), t(b.name), t(b.roaster), t(b.roast), t(b.origin), t(b.region), t(b.producer), t(b.variety), t(b.process),
            t(b.flavorNotes?.joinToString("; ")), t(bag.roastedOn), t(bag.openedOn), t(bag.purchasedOn), n(bag.price, 2), t(bag.currency),
            B(ledger.tracked), n(b.stock?.grams, 1), n(ledger.remaining, 1), B(if (ledger.tracked) ledger.negative else null),
            n(counts[b.id] ?: 0, 0), B(b.finished ?: false), B(b.archived ?: false))
    })
}

fun grinderCsv(entries: List<JournalEntry>, beans: List<Bean>, grinders: List<Grinder>, instances: List<GrinderInstance>, tz: String): String {
    val byId = beans.asReversed().associateBy { it.id }
    return csv(GRINDER_CSV, chrono(entries).filter { (it.grinderId != null || it.grinderInstanceId != null) && !it.grind.isNullOrBlank() }.map { e ->
        val g = e.entryGrinder(grinders)
        val step = statsStep(e, grinders)
        val cal = instances.firstOrNull { it.id == e.grinderInstanceId }?.calibration(e.calibrationRev ?: 1)
        val um = if (g == null || step == null) null else if (cal != null) calibratedUm(g, cal, step.toDouble())?.um else umAt(g, step.toDouble())
        listOf(t(e.id), t(localDate(e.brewedAt, tz).toString()), t(e.method), t(e.recipeId), t(e.beanId), t(byId[e.beanId]?.roast),
            t(e.grinderId), t(e.grinderName), t(e.grinderInstanceId), n(e.calibrationRev, 0), t(e.grind), n(step, 0), n(um, 0), n(e.dose, 1),
            n(e.rating, 0), n(e.actualSec, 0))
    })
}

fun csvName(kind: String, now: Long, tz: String) = "dial-$kind-${localDate(now, tz)}.csv"

// ---- STATS-006 yearly summary ----

@Serializable data class TopRecipe(val recipeId: String, val name: Txt, val brews: Int)
@Serializable data class MonthCount(val month: String, val brews: Int)

@Serializable
data class YearSummary(val available: Boolean, val reason: String? = null, val year: Int? = null, val brews: Int? = null, val needed: Int? = null,
    val monthsNeeded: Int? = null, val days: Int? = null, val coffeeGrams: Double? = null, val beans: Int? = null, val recipes: Int? = null,
    val methods: List<MethodShare>? = null, val topRecipe: TopRecipe? = null, val bestBean: BestBean? = null, val rated: Int? = null,
    val avgRating: Double? = null, val spend: List<Spend>? = null, val unpriced: Int? = null, val months: JsonElement? = null,
    val first: String? = null)

/** Offered for a past year, or the current one from 1 December; ≥ 30 brews in ≥ 3 months. Nothing is stored. */
fun yearSummary(entries: List<JournalEntry>, beans: List<Bean>, year: Int, tz: String, now: Long): YearSummary {
    val today = localDate(now, tz)
    if (year > today.year || year == today.year && today.monthValue < 12) return YearSummary(false, "early")
    val es = sortJournal(entries.filter { localDate(it.brewedAt, tz).year == year })
    val dates = es.map { localDate(it.brewedAt, tz) }
    val months = dates.map { it.monthValue }.distinct().size
    if (es.size < 30 || months < 3) return YearSummary(false, "few", brews = es.size, needed = 30, months = JsonPrimitive(months), monthsNeeded = 3)
    val names = beanNames(beans, es)
    val (spend, unpriced) = spendOf(es, beans)
    val top = byCount(es.groupBy { it.recipeId }).first()
    val perMonth = (1..12).map { m -> MonthCount("%04d-%02d".format(year, m), dates.count { it.monthValue == m }) }
    return YearSummary(true, null, year, es.size, days = dates.distinct().size, coffeeGrams = grams(es), beans = es.mapNotNull { it.beanId }.distinct().size,
        recipes = es.map { it.recipeId }.distinct().size, methods = methodShares(es).take(3),
        topRecipe = TopRecipe(top.first!!, newest(top.second).recipeName, top.second.size), bestBean = bestBeanOf(es, names),
        rated = ratings(es).size, avgRating = mean(ratings(es)), spend = spend, unpriced = unpriced,
        months = json.encodeToJsonElement(perMonth), first = dates.min().toString())
}
