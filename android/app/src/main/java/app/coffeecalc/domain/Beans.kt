package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.File
import java.io.FileOutputStream

/** A coffee the user owns (shared/schema/bean.schema.json). Optional everywhere: the app works without any bean. */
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
)

fun validBean(bean: Bean): Boolean = bean.id.isNotEmpty() && bean.name.isNotEmpty() &&
    (bean.roast == null || bean.roast in listOf("light", "medium", "dark")) &&
    (bean.roastedOn == null || Regex("\\d{4}-\\d{2}-\\d{2}").matches(bean.roastedOn))

fun readBean(raw: JsonElement): Bean? = runCatching {
    val o = raw.jsonObject
    for (key in listOf("id", "name", "roaster", "roast", "roastedOn", "origin", "process")) {
        val value = o[key]
        if (value != null && value != JsonNull) require(value is JsonPrimitive && value.isString)
    }
    o["finished"]?.takeUnless { it == JsonNull }?.let {
        require(it is JsonPrimitive && !it.isString && it.booleanOrNull != null)
    }
    json.decodeFromJsonElement<Bean>(raw).also { require(validBean(it)) }
}.getOrNull()

data class BeanMerge(val beans: List<Bean>, val added: Int, val rejected: Int)

fun mergeBeans(existing: List<Bean>, imported: List<JsonElement>): BeanMerge {
    val beans = existing.associateByTo(linkedMapOf()) { it.id }
    var added = 0
    var rejected = 0
    for (raw in imported) {
        val bean = readBean(raw)
        if (bean == null) rejected++
        else if (bean.id !in beans) { beans[bean.id] = bean; added++ }
    }
    return BeanMerge(beans.values.toList(), added, rejected)
}

/** Entries without a bean are not one coffee: no best for them. */
fun bestFor(entries: List<JournalEntry>, recipeId: String, beanId: String?): JournalEntry? = if (beanId == null) null else
    entries.filter { it.recipeId == recipeId && it.beanId == beanId && it.rating != null }
        .maxWithOrNull(compareBy<JournalEntry> { it.rating }.thenBy { it.brewedAt })

fun unfinishedBeans(beans: List<Bean>) = beans.filter { it.finished != true }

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
