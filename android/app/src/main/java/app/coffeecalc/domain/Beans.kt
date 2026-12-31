package app.coffeecalc.domain

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.File
import java.io.FileOutputStream

/** A coffee the user owns (shared/schema/bean.schema.json revision 2). Optional everywhere: the app works without any bean. */
@Serializable
data class Bean(
    val id: String,
    val name: String,
    val roaster: String? = null,
    val roast: String? = null,
    val roastedOn: String? = null,
    val origin: String? = null,
    val process: String? = null,
    val finished: Boolean? = null,
    val region: String? = null,
    val producer: String? = null,
    val variety: String? = null,
    val flavorNotes: List<String>? = null,
    val notes: String? = null,
    val purchasedOn: String? = null,
    val openedOn: String? = null,
    val price: Double? = null,
    val currency: String? = null,
    val image: BeanImage? = null,
    val stock: BeanStock? = null,
    val archived: Boolean? = null,
)

/** Metadata only; the bytes live in filesDir/bean-images/<id>. */
@Serializable
data class BeanImage(val id: String, val type: String, val bytes: Long, val width: Int? = null, val height: Int? = null)

/** Inventory: grams of the first bag, tracked from [since]; the remaining weight is computed (beanLedger), never stored. */
@Serializable
data class BeanStock(val since: Long, val grams: Double, val events: List<StockEvent>)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("kind")
sealed interface StockEvent { val id: String; val at: Long }

@Serializable @SerialName("adjust")
data class AdjustEvent(override val id: String, override val at: Long, val grams: Double, val note: String? = null) : StockEvent

@Serializable @SerialName("waste")
data class WasteEvent(override val id: String, override val at: Long, val grams: Double, val note: String? = null) : StockEvent

@Serializable @SerialName("bag")
data class BagEvent(override val id: String, override val at: Long, val grams: Double, val roastedOn: String? = null, val purchasedOn: String? = null,
    val openedOn: String? = null, val price: Double? = null, val currency: String? = null) : StockEvent

@Serializable @SerialName("skip")
data class SkipEvent(override val id: String, override val at: Long, val entryId: String) : StockEvent

@Serializable @SerialName("undo")
data class UndoEvent(override val id: String, override val at: Long, val target: String) : StockEvent

val IMAGE_TYPES = listOf("image/jpeg", "image/png", "image/webp")
private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
private val CURRENCY = Regex("[A-Z]{3}")
private fun date(v: String?) = v == null || DATE.matches(v)
private fun price(v: Double?) = v == null || v.isFinite() && v >= 0
private fun currency(v: String?) = v == null || CURRENCY.matches(v)
private fun positive(v: Double) = v.isFinite() && v > 0

/** The schema plus the rules it cannot state: unique event ids, adjust not 0 g, an undo never targets itself. */
fun validBean(bean: Bean): Boolean = bean.id.isNotEmpty() && bean.name.isNotEmpty() &&
    (bean.roast == null || bean.roast in listOf("light", "medium", "dark")) &&
    date(bean.roastedOn) && date(bean.purchasedOn) && date(bean.openedOn) && price(bean.price) && currency(bean.currency) &&
    (bean.flavorNotes == null || bean.flavorNotes.all { it.isNotEmpty() }) &&
    (bean.image == null || bean.image.id.isNotEmpty() && bean.image.type in IMAGE_TYPES && bean.image.bytes > 0 &&
        (bean.image.width ?: 1) > 0 && (bean.image.height ?: 1) > 0) &&
    (bean.stock == null || bean.stock.since >= 0 && positive(bean.stock.grams) && bean.stock.events.distinctBy { it.id }.size == bean.stock.events.size &&
        bean.stock.events.all { e -> e.id.isNotEmpty() && e.at >= 0 && when (e) {
            is AdjustEvent -> e.grams.isFinite() && e.grams != 0.0
            is WasteEvent -> positive(e.grams)
            is BagEvent -> positive(e.grams) && date(e.roastedOn) && date(e.purchasedOn) && date(e.openedOn) && price(e.price) && currency(e.currency)
            is SkipEvent -> e.entryId.isNotEmpty()
            is UndoEvent -> e.target.isNotEmpty() && e.target != e.id
        } })

private enum class J { STR, NUM, INT, BOOL }
private val NOTE = mapOf("id" to J.STR, "at" to J.INT, "kind" to J.STR, "grams" to J.NUM, "note" to J.STR)
private val EVENT_KEYS = mapOf(
    "adjust" to NOTE, "waste" to NOTE,
    "bag" to mapOf("id" to J.STR, "at" to J.INT, "kind" to J.STR, "grams" to J.NUM, "roastedOn" to J.STR, "purchasedOn" to J.STR,
        "openedOn" to J.STR, "price" to J.NUM, "currency" to J.STR),
    "skip" to mapOf("id" to J.STR, "at" to J.INT, "kind" to J.STR, "entryId" to J.STR),
    "undo" to mapOf("id" to J.STR, "at" to J.INT, "kind" to J.STR, "target" to J.STR),
)
private val TOP = mapOf("id" to J.STR, "name" to J.STR, "roaster" to J.STR, "roast" to J.STR, "roastedOn" to J.STR, "origin" to J.STR,
    "process" to J.STR, "region" to J.STR, "producer" to J.STR, "variety" to J.STR, "notes" to J.STR, "purchasedOn" to J.STR,
    "openedOn" to J.STR, "currency" to J.STR, "price" to J.NUM, "finished" to J.BOOL, "archived" to J.BOOL)

private fun typed(v: JsonElement, t: J): Boolean {
    val p = v as? JsonPrimitive ?: return false
    return when (t) {
        J.STR -> p.isString
        J.NUM -> !p.isString && p.doubleOrNull?.isFinite() == true
        J.INT -> !p.isString && p.longOrNull != null
        J.BOOL -> !p.isString && p.booleanOrNull != null
    }
}

/** Nested objects are read as they are: an unknown field, a missing required one or a wrong JSON type refuses the bean. */
private fun strict(o: JsonObject, spec: Map<String, J>, required: List<String>) {
    require(o.keys.all { it in spec })
    require(required.all { o[it] != null && o[it] != JsonNull })
    for ((k, v) in o) if (v != JsonNull) require(typed(v, spec.getValue(k)))
}

/** normalizeBean: unknown top-level fields are dropped; types are checked, since serialization accepts quoted numbers. */
fun readBean(raw: JsonElement): Bean? = runCatching {
    val o = raw.jsonObject
    for ((key, type) in TOP) o[key]?.takeUnless { it == JsonNull }?.let { require(typed(it, type)) }
    o["flavorNotes"]?.takeUnless { it == JsonNull }?.let { notes -> require(notes.jsonArray.all { typed(it, J.STR) }) }
    o["image"]?.takeUnless { it == JsonNull }?.let {
        strict(it.jsonObject, mapOf("id" to J.STR, "type" to J.STR, "bytes" to J.INT, "width" to J.INT, "height" to J.INT), listOf("id", "type", "bytes"))
    }
    o["stock"]?.takeUnless { it == JsonNull }?.let { s ->
        val stock = s.jsonObject
        require(stock.keys.all { it in setOf("since", "grams", "events") })
        require(typed(stock.getValue("since"), J.INT) && typed(stock.getValue("grams"), J.NUM))
        for (e in stock.getValue("events").jsonArray) {
            val event = e.jsonObject
            val kind = event.getValue("kind").jsonPrimitive.also { require(it.isString) }.content
            val spec = requireNotNull(EVENT_KEYS[kind])
            strict(event, spec, spec.keys.filter { it !in setOf("note", "roastedOn", "purchasedOn", "openedOn", "price", "currency") })
        }
    }
    json.decodeFromJsonElement<Bean>(JsonObject(o.filterKeys { it in TOP || it in setOf("flavorNotes", "image", "stock") })).also { require(validBean(it)) }
}.getOrNull()

/** Import summary (BEAN-005). [imageData]: base64 of the images to store, by id (imagesAdded). */
data class BeanMerge(val beans: List<Bean>, val added: Int, val rejected: Int, val eventsAdded: Int = 0, val imagesMissing: Int = 0,
    val imagesAdded: List<String> = emptyList(), val imageData: Map<String, String> = emptyMap())

const val MAX_IMAGE_BYTES = 1_048_576L

/** The bytes a file with this image grows by: 4 × ceil(bytes / 3). */
fun base64Length(bytes: Long) = 4 * ((bytes + 2) / 3)

/** An included image item that matches the bean's metadata exactly and decodes to its size, at most 1 MiB; else null. */
private fun imageItem(images: JsonElement?, image: BeanImage): String? = runCatching {
    val o = images?.jsonObject ?: return null
    if (o["included"]?.jsonPrimitive?.booleanOrNull != true) return null
    val item = o["items"]?.jsonArray?.map { it.jsonObject }?.firstOrNull { it["id"]?.jsonPrimitive?.contentOrNull == image.id } ?: return null
    val data = item.getValue("data").jsonPrimitive.also { require(it.isString) }.content
    require(item["type"]?.jsonPrimitive?.contentOrNull == image.type && item["bytes"]?.jsonPrimitive?.longOrNull == image.bytes)
    require(image.bytes <= MAX_IMAGE_BYTES && java.util.Base64.getDecoder().decode(data).size.toLong() == image.bytes)
    data
}.getOrNull()

/**
 * New ids are added (an image kept only when stored here or included and intact; otherwise dropped and counted).
 * An existing id keeps its profile and image; only its ledger merges, existing events winning an id clash.
 */
fun mergeBeans(existing: List<Bean>, imported: List<JsonElement>, images: JsonElement? = null, localImages: Set<String> = emptySet()): BeanMerge {
    val beans = existing.associateByTo(linkedMapOf()) { it.id }
    var added = 0; var rejected = 0; var events = 0; var missing = 0
    val data = linkedMapOf<String, String>()
    for (raw in imported) {
        val bean = readBean(raw)
        val old = bean?.let { beans[it.id] }
        when {
            bean == null -> rejected++
            old == null -> {
                val image = bean.image
                val item = image?.takeIf { it.id !in localImages }?.let { imageItem(images, it) }
                if (item != null) data[image.id] = item
                val keep = image == null || image.id in localImages || item != null
                if (!keep) missing++
                beans[bean.id] = if (keep) bean else bean.copy(image = null)
                added++
            }
            bean.stock == null -> {}
            old.stock == null -> { beans[old.id] = old.copy(stock = bean.stock); events += bean.stock.events.size }
            else -> {
                val known = old.stock.events.map { it.id }.toSet()
                val extra = bean.stock.events.filter { it.id !in known }
                if (extra.isNotEmpty()) beans[old.id] = old.copy(stock = old.stock.copy(events = old.stock.events + extra))
                events += extra.size
            }
        }
    }
    return BeanMerge(beans.values.toList(), added, rejected, events, missing, data.keys.toList(), data)
}

data class Ledger(val tracked: Boolean, val remaining: Double?, val negative: Boolean, val used: Double,
    val counted: List<String>, val skipped: List<String>, val undone: List<String>)

private fun tenths(g: Double) = Math.round(g * 10)

/** Events an undo cancels: an undo of an undo or of an unknown id has no effect. */
fun undoneEvents(events: List<StockEvent>): Set<String> {
    val byId = events.associateBy { it.id }
    return events.filterIsInstance<UndoEvent>().mapNotNull { u -> byId[u.target]?.takeIf { it !is UndoEvent }?.id }.toSet()
}

fun activeEvents(stock: BeanStock): List<StockEvent> {
    val undone = undoneEvents(stock.events)
    return stock.events.filter { it !is UndoEvent && it.id !in undone }.sortedWith(compareBy<StockEvent> { it.at }.thenBy { it.id })
}

/** Consumption is derived from the journal, keyed by entry id, so a brew saved, restored or imported twice is deducted once. */
fun beanLedger(bean: Bean, entries: List<JournalEntry>): Ledger {
    val stock = bean.stock ?: return Ledger(false, null, false, 0.0, emptyList(), emptyList(), emptyList())
    val active = activeEvents(stock)
    val skips = active.filterIsInstance<SkipEvent>().map { it.entryId }.toSet()
    val mine = sortJournal(entries.distinctBy { it.id }.filter { it.beanId == bean.id && it.brewedAt >= stock.since })
    val (skipped, counted) = mine.partition { it.id in skips }
    val used = counted.sumOf { tenths(it.dose) }
    val total = tenths(stock.grams) - used + active.sumOf { e -> when (e) {
        is BagEvent -> tenths(e.grams); is AdjustEvent -> tenths(e.grams); is WasteEvent -> -tenths(e.grams); else -> 0L
    } }
    return Ledger(true, total / 10.0, total < 0, used / 10.0, counted.map { it.id }, skipped.map { it.id }, undoneEvents(stock.events).sorted())
}

/** Deduplicate before grouping: the first occurrence of an entry id wins even across beans. */
fun beanLedgers(entries: List<JournalEntry>, beans: List<Bean>): Map<String, Ledger> {
    val groups = entries.distinctBy { it.id }.groupBy { it.beanId }
    return beans.associate { it.id to beanLedger(it, groups[it.id].orEmpty()) }
}

/** The ledger as it will be once [draft] is saved: the warning in the journal form. */
fun remainingAfter(bean: Bean, entries: List<JournalEntry>, draft: JournalEntry) =
    beanLedger(bean, entries.filterNot { it.id == draft.id } + draft)

data class CurrentBag(val grams: Double?, val roastedOn: String?, val purchasedOn: String?, val openedOn: String?, val price: Double?, val currency: String?)

/** The newest active bag event, else the first bag; a bag event never borrows the first bag's values. */
fun currentBag(bean: Bean): CurrentBag = bean.stock?.let { s -> activeEvents(s).filterIsInstance<BagEvent>().lastOrNull() }
    ?.let { CurrentBag(it.grams, it.roastedOn, it.purchasedOn, it.openedOn, it.price, it.currency) }
    ?: CurrentBag(bean.stock?.grams, bean.roastedOn, bean.purchasedOn, bean.openedOn, bean.price, bean.currency)

data class BestEntry(val entryId: String, val recipeId: String, val rating: Int)
data class BestGrind(val entryId: String, val grinderId: String?, val grind: String, val rating: Int)
data class BeanStats(val remaining: Double?, val negative: Boolean, val avgDose: Double?, val brewsLeft: Long?, val daysSinceRoast: Long?,
    val daysSinceOpening: Long?, val brews: Int, val rated: Int, val avgRating: Double?, val best: BestEntry?, val bestGrind: BestGrind?,
    val costPerGram: Double?, val costPerBrew: Double?, val currency: String?)

/** Whole days from a typed date to [today]; null when absent or not a real calendar date. Never a freshness judgement. */
fun daysSince(date: String?, today: java.time.LocalDate): Long? = date?.let {
    runCatching { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(it), today) }.getOrNull()
}

fun beanStats(bean: Bean, entries: List<JournalEntry>, today: java.time.LocalDate): BeanStats {
    val ledger = beanLedger(bean, entries)
    val all = sortJournal(entries.distinctBy { it.id }.filter { it.beanId == bean.id })
    val byId = all.associateBy { it.id }
    val recent = ledger.counted.take(5).mapNotNull { byId[it] }
    // A rounded average of 0 (imported doses below 0.05 g) gives no estimate instead of a division by zero.
    val avgTenths = if (recent.isEmpty()) null else Math.round(recent.sumOf { tenths(it.dose) }.toDouble() / recent.size).takeIf { it != 0L }
    val avgDose = avgTenths?.let { it / 10.0 }
    val remainingTenths = ledger.remaining?.let(::tenths)
    val brewsLeft = if (remainingTenths == null || avgTenths == null) null else if (remainingTenths <= 0) 0L else remainingTenths / avgTenths
    val rated = all.filter { it.rating != null }
    val best = rated.maxWithOrNull(compareBy { it.rating })
    val grind = rated.filter { !it.grind.isNullOrBlank() }.maxWithOrNull(compareBy { it.rating })
    val bag = currentBag(bean)
    val perGram = if (bag.price != null && bag.grams != null) bag.price / bag.grams else null
    return BeanStats(ledger.remaining, ledger.negative, avgDose, brewsLeft, daysSince(bag.roastedOn, today), daysSince(bag.openedOn, today),
        all.size, rated.size, if (rated.isEmpty()) null else rated.sumOf { it.rating!! }.toDouble() / rated.size,
        best?.let { BestEntry(it.id, it.recipeId, it.rating!!) }, grind?.let { BestGrind(it.id, it.grinderId, it.grind!!, it.rating!!) },
        perGram, if (perGram != null && avgDose != null) perGram * avgDose else null, bag.currency.takeIf { bag.price != null })
}

/** Entries without a bean are not one coffee: no best for them. */
fun bestFor(entries: List<JournalEntry>, recipeId: String, beanId: String?): JournalEntry? = if (beanId == null) null else
    entries.filter { it.recipeId == recipeId && it.beanId == beanId && it.rating != null }
        .maxWithOrNull(compareBy<JournalEntry> { it.rating }.thenBy { it.brewedAt }.thenByDescending { it.id })

/** Picker choices: neither finished nor archived. */
fun unfinishedBeans(beans: List<Bean>) = beans.filter { it.finished != true && it.archived != true }

@Serializable
data class BeanRecord(val id: String, val revision: Long, val bean: Bean? = null)

/** A null bean is a tombstone: importing an old export must never resurrect a deleted bag. */
class BeanStore(private val file: File) {
    private val temp get() = File(file.parentFile, "${file.name}.tmp")
    fun write(records: List<BeanRecord>) {
        require(records.distinctBy { it.id }.size == records.size)
        require(records.all { it.id.isNotEmpty() && it.revision > 0 && (it.bean == null || it.bean.id == it.id && validBean(it.bean)) })
        try {
            FileOutputStream(temp).use { out ->
                out.write(json.encodeToString(records).toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            check(temp.renameTo(file)) { "Beans rename failed" }
        } finally { temp.delete() }
    }

    fun load(): Pair<List<BeanRecord>, Boolean> {
        if (!file.exists()) return emptyList<BeanRecord>() to false
        val raw = runCatching { json.parseToJsonElement(file.readText()).jsonArray }.getOrNull()
        val clean = raw.orEmpty().mapNotNull { item -> runCatching {
            val o = item.jsonObject
            val id = o.getValue("id").jsonPrimitive.also { require(it.isString && it.content.isNotEmpty()) }.content
            val revision = o.getValue("revision").jsonPrimitive.also { require(!it.isString) }.long.also { require(it > 0) }
            val bean = o["bean"]?.takeUnless { it == JsonNull }?.let { requireNotNull(readBean(it)) }
            require(bean == null || bean.id == id)
            BeanRecord(id, revision, bean)
        }.getOrNull() }.distinctBy { it.id }
        val damaged = raw == null || clean.size != raw.size
        if (damaged) {
            val backup = File.createTempFile("${file.name}.damaged.", ".json", file.parentFile)
            file.copyTo(backup, overwrite = true)
            write(clean)
        }
        return clean to damaged
    }
}

/**
 * Package images, one file per image id in filesDir/bean-images (temp file plus rename).
 * Any non-empty id is valid (schema): ASCII letters, digits and '-' are the file name as before;
 * any other id is '_' + lowercase hex of its UTF-8, so it never escapes the directory or clashes.
 */
class BeanImageStore(private val dir: File) {
    private fun name(id: String): String {
        require(id.isNotEmpty())
        return if (id.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' }) id
        else "_" + id.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) }
    }
    private fun idOf(name: String): String? = if (!name.startsWith("_")) name else runCatching {
        val hex = name.substring(1)
        require(hex.isNotEmpty() && hex.length % 2 == 0)
        String(ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }, Charsets.UTF_8)
    }.getOrNull()
    private fun file(id: String) = File(dir, name(id))
    fun write(id: String, bytes: ByteArray) {
        dir.mkdirs()
        val target = file(id)
        val temp = File(dir, "${target.name}.tmp")
        try {
            FileOutputStream(temp).use { it.write(bytes); it.fd.sync() }
            check(temp.renameTo(target)) { "Image rename failed" }
        } finally { temp.delete() }
    }
    fun read(id: String): ByteArray? = runCatching { file(id).takeIf { it.isFile }?.readBytes() }.getOrNull()
    fun delete(id: String) { runCatching { file(id).delete() } }
    fun ids(): Set<String> = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.mapNotNull { idOf(it.name) }?.toSet() ?: emptySet()
}

/** A brew just deducted from a tracked bean: the notice after Save. */
data class Deduction(val beanId: String, val beanName: String, val entryId: String, val grams: Double, val remaining: Double, val negative: Boolean)
