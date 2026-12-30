package app.coffeecalc

import app.coffeecalc.domain.showName
import app.coffeecalc.domain.FeedbackPrefs
import app.coffeecalc.domain.Grinder
import app.coffeecalc.domain.GrinderInstance
import app.coffeecalc.domain.validGrinderInstance
import app.coffeecalc.domain.newGrinderInstance
import app.coffeecalc.domain.modelOf
import app.coffeecalc.domain.grinderRef
import app.coffeecalc.domain.Descriptions
import app.coffeecalc.domain.ListField

import app.coffeecalc.domain.ownedGrinders
import app.coffeecalc.domain.pickGrinder
import app.coffeecalc.domain.orderGear

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.ImportedData
import app.coffeecalc.domain.ImportStore
import app.coffeecalc.domain.Bean
import app.coffeecalc.domain.BeanRecord
import app.coffeecalc.domain.BeanStore
import app.coffeecalc.domain.validBean
import app.coffeecalc.domain.BagEvent
import app.coffeecalc.domain.Deduction
import app.coffeecalc.domain.BeanImage
import app.coffeecalc.domain.BeanImageStore
import app.coffeecalc.domain.StockEvent
import app.coffeecalc.domain.beanLedger
import app.coffeecalc.domain.JournalEntry
import app.coffeecalc.domain.JournalStore
import app.coffeecalc.domain.sortJournal
import app.coffeecalc.domain.upsertJournal
import app.coffeecalc.domain.validEntry
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.Units
import app.coffeecalc.domain.WaterCalc
import app.coffeecalc.domain.json
import app.coffeecalc.domain.valid
import app.coffeecalc.domain.COMMUNITY_URL
import app.coffeecalc.domain.parseCommunity
import app.coffeecalc.domain.parseChangelog
import app.coffeecalc.domain.whatsNew
import app.coffeecalc.domain.Last
import app.coffeecalc.domain.Session
import app.coffeecalc.domain.StoredSession
import app.coffeecalc.domain.SwissPrefs
import app.coffeecalc.domain.restoreSession
import app.coffeecalc.timer.TimerState

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** FIFO for journal I/O, including import barriers; failures do not stop later writes. */
internal class JournalIoQueue {
    private val work = Channel<() -> Unit>(Channel.UNLIMITED)
    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (operation in work) operation()
        }
    }
    fun <T> submit(operation: () -> T): CompletableDeferred<T> {
        val result = CompletableDeferred<T>()
        check(work.trySend {
            try { result.complete(operation()) }
            catch (failure: Throwable) { result.completeExceptionally(failure) }
        }.isSuccess)
        return result
    }
    /** Waits until everything queued before this call has run; false when [timeoutMs] passes first. */
    fun flush(timeoutMs: Long): Boolean = runBlocking { withTimeoutOrNull(timeoutMs) { submit {}.await() } != null }
}

enum class Hardness { PPM, DH, GPG }
/** Appearance mode; LIGHT/DARK are applied with UiModeManager.setApplicationNightMode, so the splash and system bars follow too. */
enum class ThemeMode(val night: Int) { SYSTEM(android.app.UiModeManager.MODE_NIGHT_AUTO), LIGHT(android.app.UiModeManager.MODE_NIGHT_NO), DARK(android.app.UiModeManager.MODE_NIGHT_YES) }

/** Settings + custom recipes in SharedPreferences, exposed as Compose state. */
private const val GEAR_ORDER = "swiss.gearOrder.v1"

class AppState(private val context: Context) {
    private val prefs = context.getSharedPreferences("cc", Context.MODE_PRIVATE)
    private fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    val catalog = Catalog(asset("methods.json"), asset("grinders.json"), asset("water.json"))
    val water = WaterCalc(catalog.water.molarMass)
    val descriptions = Descriptions(runCatching { asset("recipe-descriptions.json") }.getOrNull(), catalog.brew.recipes.map { it.id }.toSet())
    /** Dial-in rationale per rule id (shared/data/dial-in-rules.json), shown in Explain; empty when the asset cannot be read. */
    val ruleRationale: Map<String, app.coffeecalc.domain.Txt> by lazy { runCatching { app.coffeecalc.domain.parseRuleRationale(asset("dial-in-rules.json")) }.getOrDefault(emptyMap()) }

    var storageError by mutableStateOf(false)
        private set
    private var blocked = false
    private fun <T> setting(key: String, fallback: T, read: () -> T): T = try { read() } catch (_: Exception) {
        storageError = true
        val raw = prefs.all[key]?.toString() ?: "null"
        // Back up and drop the bad value in one commit, or it is backed up again on every start.
        if (!prefs.edit().putString("$key.damaged.${System.currentTimeMillis()}", raw).remove(key).commit()) blocked = true
        fallback
    }
    /** Backs up damaged mine data and stores [clean] in its place (null removes it). */
    private fun backup(raw: String, clean: String?) {
        storageError = true
        val edit = prefs.edit().putString("mine.damaged.${System.currentTimeMillis()}", raw)
        if (clean == null) edit.remove("mine") else edit.putString("mine", clean)
        if (!edit.commit()) blocked = true
    }
    var units by mutableStateOf(setting("units", Units.METRIC) { Units.valueOf(prefs.getString("units", "METRIC")!!) })
        private set
    // An owned id is a catalog id or one of the user's grinders (grinder-<uuid>, 1.16.0); instances load after the import recovery,
    // so the stored ids are kept as written and resolved against them when read.
    private fun grinderIdOk(id: String) = catalog.grind.grinders.any { it.id == id } || id.startsWith("grinder-")
    var grinder by mutableStateOf(setting("grinder", "c40") { prefs.getString("grinder", "c40")!!.also { require(grinderIdOk(it)) } })
        private set
    private var ownedIds by mutableStateOf(setting("grinders", listOf(grinder)) {
        prefs.getString("grinders", grinder)!!.split(",").filter { it.isNotEmpty() && grinderIdOk(it) }
    })
    val grinders: List<String> get() = ownedGrinders(catalog.grind.grinders, ownedIds, grinderInstances)
    private var defaultId by mutableStateOf(setting<String?>("grinder.default", null) { prefs.getString("grinder.default", "")?.ifEmpty { null } })
    val grinderDefault: String? get() = defaultId?.takeIf { it in grinders }
    val recipeGrinder: String get() = pickGrinder(catalog.grind.grinders, grinders, grinderDefault, grinder, grinderInstances)
    var hardness by mutableStateOf(setting("hardness", Hardness.PPM) { Hardness.valueOf(prefs.getString("hardness", "PPM")!!) })
        private set
    var themeMode by mutableStateOf(setting("theme", ThemeMode.SYSTEM) { ThemeMode.valueOf(prefs.getString("theme", "SYSTEM")!!) })
        private set
    /** Colour palette id from [app.coffeecalc.ui.Palettes]; "swiss" is the default. */
    var palette by mutableStateOf(setting("palette", "swiss") { prefs.getString("palette", "swiss")!!.also { require(it in app.coffeecalc.ui.Palettes) } })
        private set
    var journalEnabled by mutableStateOf(setting("module.journal", true) { prefs.getBoolean("module.journal", true) })
        private set
    var waterEnabled by mutableStateOf(setting("module.water", true) { prefs.getBoolean("module.water", true) })
        private set
    fun updateJournalEnabled(v: Boolean) {
        if (!blocked && runCatching { prefs.edit().putBoolean("module.journal", v).commit() }.getOrDefault(false)) journalEnabled = v else storageError = true
    }
    fun updateWaterEnabled(v: Boolean) {
        if (!blocked && runCatching { prefs.edit().putBoolean("module.water", v).commit() }.getOrDefault(false)) waterEnabled = v else storageError = true
    }
    /** Brew screen (1.20.0): a 3 s countdown before the timer starts; on by default. */
    var countdown by mutableStateOf(setting("brew.countdown", true) { prefs.getBoolean("brew.countdown", true) })
        private set
    fun updateCountdown(v: Boolean) {
        if (!blocked && runCatching { prefs.edit().putBoolean("brew.countdown", v).commit() }.getOrDefault(false)) countdown = v else storageError = true
    }
    /** Statistics period (1.19.0): the last choice, 30 days by default; the custom range is its last valid one. Not exported. */
    var statsPeriod by mutableStateOf(setting("stats.period", "30d") { prefs.getString("stats.period", "30d")!!.also { require(it in app.coffeecalc.domain.PERIODS) } })
        private set
    var statsCustom by mutableStateOf(setting<app.coffeecalc.domain.StatsRange?>("stats.custom", null) {
        prefs.getString("stats.custom", null)?.split('/')?.let { (a, b) -> app.coffeecalc.domain.period("custom", 0, "UTC", app.coffeecalc.domain.StatsRange(a, b)).range!! }
    })
        private set
    fun updateStatsPeriod(v: String) {
        if (!blocked && runCatching { prefs.edit().putString("stats.period", v).commit() }.getOrDefault(false)) statsPeriod = v else storageError = true
    }
    fun updateStatsCustom(r: app.coffeecalc.domain.StatsRange) {
        if (!blocked && runCatching { prefs.edit().putString("stats.custom", "${r.from}/${r.to}").commit() }.getOrDefault(false)) statsCustom = r else storageError = true
    }

    var dynamicColor by mutableStateOf(setting("dynamic", false) { prefs.getBoolean("dynamic", false) })
        private set
    /** Method ids the user hid from the Brew list. Unknown ids (removed methods) are dropped. */
    var hiddenMethods by mutableStateOf(setting("hidden", emptySet<String>()) {
        prefs.getStringSet("hidden", emptySet())!!.filterTo(mutableSetOf()) { id -> catalog.brew.methods.any { it.id == id } }
    })
        private set
    /** My gear order (pref "swiss.gearOrder.v1", JSON array of method ids only); null keeps the catalog order. */
    var gearOrder by mutableStateOf(setting(GEAR_ORDER, null as List<String>?) {
        prefs.getString(GEAR_ORDER, null)?.let { raw -> json.decodeFromString<List<String>>(raw).distinct().filter { id -> catalog.brew.methods.any { it.id == id } } }
    })
        private set
    /** Methods in the user's order; hide them after sorting so a method shown again keeps its place. */
    val gear get() = orderGear(catalog.brew.methods, gearOrder)
    fun updateGearOrder(v: List<String>?) {
        val ok = !blocked && runCatching { prefs.edit().apply { if (v == null) remove(GEAR_ORDER) else putString(GEAR_ORDER, json.encodeToString(v)) }.commit() }.getOrDefault(false)
        if (ok) gearOrder = v else storageError = true
    }
    var onboarded by mutableStateOf(setting("onboarded", false) { prefs.getBoolean("onboarded", false) })
        private set

    // What's new: changelog.json, shown once per version after an update (pref "whatsnew" turns it off).
    val changelog = parseChangelog(asset("changelog.json"))
    /** Running version without the debug suffix, as changelog.json names it. */
    val version: String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty().removeSuffix("-debug")
    var whatsNewEnabled by mutableStateOf(setting("whatsnew", true) { prefs.getBoolean("whatsnew", true) })
        private set
    private var seenVersion by mutableStateOf(setting("whatsnew.seen", null as String?) { prefs.getString("whatsnew.seen", null) })
    /** A first install sees onboarding instead, which marks the version seen. */
    val pendingWhatsNew get() = if (onboarded) whatsNew(changelog, version, seenVersion, whatsNewEnabled) else null
    fun updateWhatsNewEnabled(v: Boolean) {
        if (!blocked && runCatching { prefs.edit().putBoolean("whatsnew", v).commit() }.getOrDefault(false)) whatsNewEnabled = v else storageError = true
    }
    fun markWhatsNewSeen() { if (saveSetting("whatsnew.seen", version)) seenVersion = version }
    private val journalIo = JournalIoQueue()
    private val journalScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val journalStore = JournalStore(java.io.File(context.filesDir, "journal.json"))
    private val beanStore = BeanStore(java.io.File(context.filesDir, "beans.json"))
    private val importStore = ImportStore(java.io.File(context.filesDir, "import.json"))
    private val waterStore = app.coffeecalc.domain.WaterStore(java.io.File(context.filesDir, "water-profiles.json"))
    private val grinderStore = app.coffeecalc.domain.GrinderStore(java.io.File(context.filesDir, "grinders.json"))
    private fun applyImport(data: ImportedData) {
        require(data.recipes.all { it.valid(catalog.brew.methods) })
        require(data.journal.all(::validEntry))
        journalStore.writeRecords(data.journalRecords ?: app.coffeecalc.domain.journalRecords(journalStore.loadRecords().first, data.journal))
        beanStore.write(data.beans)
        data.water?.let(waterStore::write)
        data.grinders?.let(grinderStore::write)
        check(prefs.edit().putString("mine", json.encodeToString(data.recipes)).commit())
    }
    init {
        try { if (importStore.pending) runBlocking { journalIo.submit { importStore.recover(::applyImport) }.await() } }
        catch (_: Exception) { storageError = true; blocked = true }
    }
    val mine = mutableStateListOf<Recipe>().apply {
        setting("mine", null as String?) { prefs.getString("mine", null) }?.let { raw ->
            try {
                val parsed = json.decodeFromString<List<kotlinx.serialization.json.JsonElement>>(raw)
                val list = parsed.mapNotNull { runCatching { json.decodeFromString<Recipe>(it.toString()) }.getOrNull()?.takeIf { it.valid(catalog.brew.methods) } }.distinctBy { it.id }
                if (list.size != parsed.size) backup(raw, json.encodeToString(list))
                addAll(list)
            } catch (_: Exception) { backup(raw, null) }
        }
    }

    private var journalBlocked = true
    private var journalRecords = emptyList<app.coffeecalc.domain.JournalRecord>()
    val journal = mutableStateListOf<JournalEntry>()
    init {
        val loaded = journalIo.submit {
            val (records, damaged) = journalStore.loadRecords()
            Triple(records, sortJournal(records.mapNotNull { it.entry }), damaged)
        }
        journalScope.launch {
            try {
                val (records, entries, damaged) = loaded.await()
                journalRecords = records
                journal.addAll(entries)
                journalBlocked = importStore.pending
                if (damaged) storageError = true
            } catch (_: Exception) { storageError = true }
        }
    }
    /** Called when the activity stops: an acknowledged save reaches disk before Android may kill the cached process. */
    fun flushJournal(timeoutMs: Long = 2000) = journalIo.flush(timeoutMs)
    private fun replaceJournal(entries: List<JournalEntry>): Boolean {
        if (journalBlocked) { storageError = true; return false }
        val records = app.coffeecalc.domain.journalRecordsForValidatedEntries(journalRecords, entries)
        val written = journalIo.submit { journalStore.writeValidatedRecords(records) }
        journalRecords = records
        journal.clear(); journal.addAll(sortJournal(records.mapNotNull { it.entry }))
        journalScope.launch {
            try { written.await() } catch (_: Exception) { storageError = true }
        }
        return true
    }
    fun saveJournal(entry: JournalEntry): Boolean {
        if (journalRecords.any { it.id == entry.id && it.entry == null }) return false
        val bean = entry.beanId?.let(::bean)
        val before = bean?.let { beanLedger(it, journal.toList()) }
        // upsertJournal checks the entry it stores (an update keeps the stored snapshot), and refuses an invalid one.
        val ok = replaceJournal(runCatching { upsertJournal(journal.toList(), entry) }.getOrElse { return false })
        // A brew newly deducted from a tracked bean gets the notice with Undo (a skip event); nothing else changes the stock.
        if (ok && bean != null && before != null) {
            val after = beanLedger(bean, journal.toList())
            val saved = journal.firstOrNull { it.id == entry.id }
            if (saved != null && entry.id in after.counted && entry.id !in before.counted)
                deduction = Deduction(bean.id, bean.name, entry.id, saved.dose, after.remaining ?: 0.0, after.negative)
        }
        return ok
    }
    /** The last deduction, shown once after Save ("−15 g from Kenya · Undo"); null when dismissed. */
    var deduction by mutableStateOf<Deduction?>(null)
    fun deleteJournal(id: String) = replaceJournal(journal.filterNot { it.id == id })
    /** The dial-in record for [entry] (ENGINE-005): the same inputs on the journal card and on "Brew again with this change". */
    fun recommendationFor(entry: JournalEntry) = app.coffeecalc.domain.recommend(entry, journal.toList(),
        entry.brewSnapshot?.recipe ?: recipe(entry.recipeId), entry.beanId?.let(::bean), catalog.grind.grinders)
    /** What the card shows and Brew with this applies: the stored record while it stands, else [recommendationFor]. */
    fun currentRecommendationFor(entry: JournalEntry) = app.coffeecalc.domain.currentRecommendation(entry, recommendationFor(entry), journal.toList(), catalog.grind.grinders)
    /** Brew with this (accepted) or Dismiss (dismissed) on a recommendation card. */
    fun recordRecommendation(computed: app.coffeecalc.domain.Recommendation, status: String): Boolean = replaceJournal(
        runCatching { app.coffeecalc.domain.recordRecommendation(journal.toList(), computed, status, System.currentTimeMillis()) }.getOrElse { return false })

    private var beansBlocked = importStore.pending
    private var beanRecords = try {
        val (records, damaged) = beanStore.load()
        if (damaged) storageError = true
        records
    } catch (_: Exception) { storageError = true; beansBlocked = true; emptyList() }
    val beans = mutableStateListOf<Bean>().apply { addAll(beanRecords.mapNotNull { it.bean }) }
    val deletedBeanIds get() = beanRecords.filter { it.bean == null }.map { it.id }.toSet()
    private fun publishBeans(records: List<BeanRecord>) {
        beanRecords = records
        beans.clear(); beans.addAll(records.mapNotNull { it.bean })
    }
    fun saveBean(bean: Bean): Boolean {
        if (!validBean(bean)) return false
        return writeBean(bean.id, bean)
    }
    fun deleteBean(id: String): Boolean {
        val image = bean(id)?.image
        return writeBean(id, null).also { if (it && image != null) imageStore.delete(image.id) }
    }
    fun bean(id: String) = beans.firstOrNull { it.id == id }
    private val imageStore = BeanImageStore(java.io.File(context.filesDir, "bean-images"))
    fun imageBytes(id: String) = imageStore.read(id)
    val localImages get() = imageStore.ids()
    /** A new picture gets a new id; the old file goes only after the bean points at the new one. */
    fun saveBeanImage(id: String, bytes: ByteArray, type: String, width: Int?, height: Int?): Boolean {
        val bean = bean(id) ?: return false
        val image = BeanImage("img-${java.util.UUID.randomUUID()}", type, bytes.size.toLong(), width, height)
        if (runCatching { imageStore.write(image.id, bytes) }.isFailure) { storageError = true; return false }
        if (!saveBean(bean.copy(image = image))) { imageStore.delete(image.id); return false }
        bean.image?.let { imageStore.delete(it.id) }
        return true
    }
    fun removeBeanImage(id: String): Boolean {
        val bean = bean(id) ?: return false
        val image = bean.image ?: return true
        return saveBean(bean.copy(image = null)).also { if (it) imageStore.delete(image.id) }
    }
    /** Ledger events are appended, never edited: a correction is an undo plus a new event. */
    fun addStockEvent(id: String, event: StockEvent): Boolean {
        val bean = bean(id) ?: return false
        val stock = bean.stock ?: return false
        val next = bean.copy(stock = stock.copy(events = stock.events + event))
        return saveBean(if (event is BagEvent) next.copy(finished = null, archived = null) else next)
    }
    fun newEventId() = "ev-${java.util.UUID.randomUUID()}"
    private fun writeBean(id: String, bean: Bean?): Boolean {
        val previous = beanRecords.firstOrNull { it.id == id }
        val records = beanRecords.filterNot { it.id == id } + BeanRecord(id, (previous?.revision ?: 0) + 1, bean)
        val ok = !beansBlocked && runCatching { beanStore.write(records) }.isSuccess
        if (ok) publishBeans(records) else storageError = true
        return ok
    }

    // Water Lab (1.15.0): user profiles in filesDir/water-profiles.json; the built-ins of water.json are never stored.
    val lab = app.coffeecalc.domain.WaterLab(catalog.water.molarMass)
    private var waterBlocked = importStore.pending
    val waterProfiles = mutableStateListOf<app.coffeecalc.domain.WaterProfile>().apply {
        try {
            val (list, damaged) = waterStore.load()
            addAll(list)
            if (damaged) storageError = true
        } catch (_: Exception) { storageError = true; waterBlocked = true }
    }
    /** Adds or replaces one profile in place (list order is createdAt on screen); refuses an invalid one. */
    fun saveWaterProfile(p: app.coffeecalc.domain.WaterProfile): Boolean {
        if (!app.coffeecalc.domain.acceptWaterProfile(p)) return false
        val i = waterProfiles.indexOfFirst { it.id == p.id }
        val next = waterProfiles.toMutableList().apply { if (i < 0) add(p) else set(i, p) }
        val ok = !waterBlocked && runCatching { waterStore.write(next) }.isSuccess
        if (ok) { waterProfiles.clear(); waterProfiles.addAll(next) } else storageError = true
        return ok
    }
    fun newWaterId() = "water-${java.util.UUID.randomUUID()}"

    // Grinder Lab (1.16.0): the user's physical grinders in filesDir/grinders.json; catalog models are never stored.
    private var grindersBlocked = importStore.pending
    val grinderInstances = mutableStateListOf<GrinderInstance>().apply {
        try {
            val (list, damaged) = grinderStore.load()
            addAll(list)
            if (damaged) storageError = true
        } catch (_: Exception) { storageError = true; grindersBlocked = true }
    }
    /** Adds or replaces one grinder in place; refuses an invalid one. */
    fun saveGrinderInstance(i: GrinderInstance): Boolean {
        if (validGrinderInstance(i).isNotEmpty()) return false
        val at = grinderInstances.indexOfFirst { it.id == i.id }
        val next = grinderInstances.toMutableList().apply { if (at < 0) add(i) else set(at, i) }
        val ok = !grindersBlocked && runCatching { grinderStore.write(next) }.isSuccess
        if (ok) { grinderInstances.clear(); grinderInstances.addAll(next) } else storageError = true
        return ok
    }
    /** "Add as my grinder": legacy (older entries of the model count as its revision 1) when the model has none yet; owned at once. */
    fun addGrinderInstance(model: Grinder, name: String): GrinderInstance? {
        val legacy = grinderInstances.none { it.model == model.id && it.legacy == true }
        val i = newGrinderInstance("grinder-${java.util.UUID.randomUUID()}", model, name.trim(), System.currentTimeMillis(), legacy)
        if (!saveGrinderInstance(i)) return null
        updateGrinders(grinders + i.id)
        return i
    }
    fun grinderInstance(id: String?) = grinderInstances.firstOrNull { it.id == id }
    /** The model behind an owned id (catalog or instance). */
    fun grinderModel(id: String?) = modelOf(catalog.grind.grinders, grinderInstances, id)
    /** Display name (U+2011 hyphens), not for storing. */
    fun grinderName(id: String?) = (grinderInstance(id)?.name ?: catalog.grind.grinders.firstOrNull { it.id == id }?.name)?.showName()
    /** What a brew records for the picked grinder (journal revision 8). */
    fun grinderRef(id: String?) = grinderRef(catalog.grind.grinders, grinderInstances, id)
    /** Water screen selection (pref water.profile): a built-in or profile id; unknown or archived: the first built-in. */
    var waterPick by mutableStateOf(setting("water.profile", null as String?) { prefs.getString("water.profile", null) })
        private set
    val waterSelected get() = app.coffeecalc.domain.pickWater(waterPick, catalog.water.recipes, waterProfiles, catalog.water.recipes.first().id)!!
    fun updateWaterPick(id: String?) { if (saveSetting("water.profile", id.orEmpty())) waterPick = id?.ifEmpty { null } }
    /** Recipe screen water (pref water.brew): None by default; unknown or archived becomes None. */
    var brewWaterPick by mutableStateOf(setting("water.brew", null as String?) { prefs.getString("water.brew", null)?.ifEmpty { null } })
        private set
    val brewWater get() = app.coffeecalc.domain.pickWater(brewWaterPick, catalog.water.recipes, waterProfiles, null)
    fun updateBrewWater(id: String?) { if (saveSetting("water.brew", id.orEmpty())) brewWaterPick = id }
    /** The immutable copy a brew records; null = nothing picked (or the module is off). */
    fun waterSnapshot(id: String?): app.coffeecalc.domain.WaterSnapshot? = if (!waterEnabled || id == null) null else
        catalog.water.recipes.firstOrNull { it.id == id }?.let(lab::snapshot) ?: waterProfiles.firstOrNull { it.id == id && it.archived != true }?.let(lab::snapshot)
    /** Scale resolution in g (pref water.scale): 1, 0.1, 0.01 or 0.001; default 0.1. */
    var waterScale by mutableStateOf(setting("water.scale", 0.1) { (prefs.getString("water.scale", null)?.toDouble() ?: 0.1).also { require(it in app.coffeecalc.domain.SCALES) } })
        private set
    fun updateWaterScale(v: Double) { if (v in app.coffeecalc.domain.SCALES && saveSetting("water.scale", v.toString())) waterScale = v }
    /** "My machine's water spec" (pref water.machine), null by default, never exported. */
    var machineSpec by mutableStateOf(setting("water.machine", null as app.coffeecalc.domain.MachineSpec?) {
        prefs.getString("water.machine", null)?.ifEmpty { null }?.let { json.decodeFromString<app.coffeecalc.domain.MachineSpec>(it) }
    })
        private set
    fun updateMachineSpec(v: app.coffeecalc.domain.MachineSpec?) {
        val clean = v?.takeIf { listOfNotNull(it.gh?.min, it.gh?.max, it.kh?.min, it.kh?.max, it.chloride?.max).isNotEmpty() }
        if (saveSetting("water.machine", clean?.let { json.encodeToString(it) }.orEmpty())) machineSpec = clean
    }

    /** Publish only after every write succeeds; restore the previous files when a later write fails. */
    fun importData(recipes: List<Recipe>, entries: List<JournalEntry>, importedBeans: List<Bean> = beans.toList(), images: Map<String, String> = emptyMap(),
        water: List<app.coffeecalc.domain.WaterProfile> = waterProfiles.toList(), grinderList: List<GrinderInstance> = grinderInstances.toList()): Boolean {
        if (blocked || journalBlocked || beansBlocked || waterBlocked || grindersBlocked) { storageError = true; return false }
        val beforeGrinders = grinderInstances.toList()
        val beforeWater = waterProfiles.toList()
        val beforeJournal = journal.toList()
        val afterJournal = runCatching { app.coffeecalc.domain.journalRecords(journalRecords, entries) }.getOrElse { return false }
        val beforeBeans = beanRecords
        // Image files first: an unreferenced file after a failed import is harmless, a bean without its file is not.
        // One image that cannot be stored is skipped: its bean comes in without the picture, the rest of the import goes on.
        val failed = images.filter { (id, data) -> runCatching { imageStore.write(id, java.util.Base64.getDecoder().decode(data)) }.isFailure }.keys
        val importedBeans = importedBeans.map { b -> if (b.image?.id in failed) b.copy(image = null) else b }
        // A merged ledger changes an existing bean: a new revision. New beans start at 1; tombstones stay.
        val merged = importedBeans.associateBy { it.id }
        val records = beanRecords.map { r -> merged[r.id]?.takeIf { r.bean != null && it != r.bean }?.let { BeanRecord(r.id, r.revision + 1, it) } ?: r } +
            importedBeans.filter { bean -> beanRecords.none { it.id == bean.id } }.map { BeanRecord(it.id, 1, it) }
        val ok = runCatching {
            val before = ImportedData(mine.toList(), beforeJournal, beforeBeans, beforeWater, beforeGrinders, journalRecords)
            val after = ImportedData(recipes, afterJournal.mapNotNull { it.entry }, records, water, grinderList, afterJournal)
            // Wait behind queued saves so an older snapshot cannot overwrite the imported journal.
            runBlocking { journalIo.submit { importStore.commit(before, after, ::applyImport) }.await() }
        }.isSuccess
        if (!ok) {
            if (importStore.pending) { blocked = true; journalBlocked = true; beansBlocked = true; waterBlocked = true; grindersBlocked = true }
            storageError = true
            return false
        }
        mine.clear(); mine.addAll(recipes)
        journalRecords = afterJournal
        journal.clear(); journal.addAll(sortJournal(afterJournal.mapNotNull { it.entry }))
        publishBeans(records)
        waterProfiles.clear(); waterProfiles.addAll(water)
        grinderInstances.clear(); grinderInstances.addAll(grinderList)
        return true
    }

    fun updateUnits(v: Units) { if (saveSetting("units", v.name)) units = v }
    fun updateGrinder(v: String) { if (v in grinders && saveSetting("grinder", v)) grinder = v }
    fun updateGrinders(ids: List<String>) {
        val clean = ownedGrinders(catalog.grind.grinders, ids, grinderInstances)
        if (!saveSetting("grinders", clean.joinToString(","))) return
        ownedIds = clean
        // A removed default falls back to Last used for good, so re-adding the grinder never revives it.
        if (defaultId != null && defaultId !in clean && saveSetting("grinder.default", "")) defaultId = null
    }
    fun updateGrinderDefault(v: String?) {
        if ((v == null || v in grinders) && saveSetting("grinder.default", v.orEmpty())) {
            defaultId = v
            if (v != null) updateGrinder(v)
        }
    }
    fun updateHardness(v: Hardness) { if (saveSetting("hardness", v.name)) hardness = v }
    fun updatePalette(v: String) { if (saveSetting("palette", v)) palette = v }
    /** The system recreates the activity when the app night mode changes. */
    fun updateThemeMode(v: ThemeMode) {
        if (!saveSetting("theme", v.name)) return
        themeMode = v
        context.getSystemService(android.app.UiModeManager::class.java).setApplicationNightMode(v.night)
    }
    private fun saveSetting(key: String, value: String): Boolean {
        val ok = !blocked && runCatching { prefs.edit().putString(key, value).commit() }.getOrDefault(false)
        if (!ok) storageError = true
        return ok
    }
    fun updateDynamicColor(v: Boolean) {
        if (!blocked && runCatching { prefs.edit().putBoolean("dynamic", v).commit() }.getOrDefault(false)) dynamicColor = v else storageError = true
    }
    fun updateHidden(v: Set<String>) {
        if (!blocked && runCatching { prefs.edit().putStringSet("hidden", v).commit() }.getOrDefault(false)) hiddenMethods = v else storageError = true
    }
    fun setMethodHidden(id: String, hidden: Boolean) = updateHidden(if (hidden) hiddenMethods + id else hiddenMethods - id)
    /** Share sheet fields kept per device (pref share.fields, 1.18.0); missing or unreadable means the default. Note is off on open. */
    val shareFields: Set<String>? get() = runCatching { prefs.getStringSet("share.fields", null)?.toSet() }.getOrNull()
    fun updateShareFields(v: Set<String>) {
        if (blocked || !runCatching { prefs.edit().putStringSet("share.fields", v).commit() }.getOrDefault(false)) storageError = true
    }
    fun finishOnboarding() {
        markWhatsNewSeen()
        if (!blocked && runCatching { prefs.edit().putBoolean("onboarded", true).commit() }.getOrDefault(false)) onboarded = true else storageError = true
    }
    fun replaceMine(list: List<Recipe>): Boolean {
        val ok = !blocked && runCatching { prefs.edit().putString("mine", json.encodeToString(list)).commit() }.getOrDefault(false)
        if (ok) { mine.clear(); mine.addAll(list) } else storageError = true
        return ok
    }
    fun addMine(r: Recipe) = replaceMine(mine.toList() + r)
    fun removeMine(r: Recipe) = replaceMine(mine.toList() - r)

    /** Sound & vibration: five independent switches (prefs fb.*); a profile without them takes the phone defaults. */
    var feedback by mutableStateOf(setting("fb", FeedbackPrefs()) {
        val d = FeedbackPrefs()
        FeedbackPrefs(prefs.getBoolean("fb.touchHaptics", d.touchHaptics), prefs.getBoolean("fb.uiSounds", d.uiSounds),
            prefs.getBoolean("fb.dialClicks", d.dialClicks), prefs.getBoolean("fb.brewSounds", d.brewSounds), prefs.getBoolean("fb.brewVibration", d.brewVibration))
    })
        private set
    /** Stored first; the next signal (also in a running session) uses the new value. */
    fun updateFeedback(v: FeedbackPrefs): Boolean {
        val ok = !blocked && runCatching {
            prefs.edit().putBoolean("fb.touchHaptics", v.touchHaptics).putBoolean("fb.uiSounds", v.uiSounds).putBoolean("fb.dialClicks", v.dialClicks)
                .putBoolean("fb.brewSounds", v.brewSounds).putBoolean("fb.brewVibration", v.brewVibration).commit()
        }.getOrDefault(false)
        if (ok) feedback = v else storageError = true
        return ok
    }

    /** Numbers shown with each recipe in a list (pref list.fields); no key: coffee, water, ratio, time. */
    var listFields by mutableStateOf(setting("list.fields", ListField.DEFAULT) {
        prefs.getStringSet("list.fields", null)?.mapNotNull(ListField::of)?.toSet() ?: ListField.DEFAULT
    })
        private set
    fun updateListFields(v: Set<ListField>) {
        if (!blocked && runCatching { prefs.edit().putStringSet("list.fields", v.map { it.id }.toSet()).commit() }.getOrDefault(false)) listFields = v else storageError = true
    }

    // Community recipes: opt-in. The last good download is cached in filesDir and refreshed at most once a day.
    var communityEnabled by mutableStateOf(setting("community", false) { prefs.getBoolean("community", false) })
        private set
    val community = mutableStateListOf<Recipe>()
    var communityAt by mutableStateOf(prefs.getLong("community.at", 0L))
        private set
    var communityLoading by mutableStateOf(false)
        private set
    var communityError by mutableStateOf(false)
        private set
    private val communityCache get() = java.io.File(context.filesDir, "community.json")
    init {
        runCatching { community.addAll(parseCommunity(communityCache.readText(), catalog.brew.recipes, catalog.brew.methods)) }
    }
    /** Recipes visible right now: the cached list, or nothing when the option is off. */
    val communityVisible: List<Recipe> get() = if (communityEnabled) community else emptyList()

    fun updateCommunityEnabled(v: Boolean) {
        if (!blocked && runCatching { prefs.edit().putBoolean("community", v).commit() }.getOrDefault(false)) communityEnabled = v else storageError = true
    }

    suspend fun refreshCommunity(force: Boolean = false) {
        if (!communityEnabled || communityLoading) return
        if (!force && System.currentTimeMillis() - communityAt < 24 * 60 * 60 * 1000L) return
        communityLoading = true
        communityError = false
        try {
            val raw = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val c = java.net.URL(COMMUNITY_URL).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 10_000; c.readTimeout = 10_000; c.useCaches = false
                try { check(c.responseCode == 200); c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
            }
            val list = parseCommunity(raw, catalog.brew.recipes, catalog.brew.methods)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { communityCache.writeText(raw) }
            community.clear(); community.addAll(list)
            communityAt = System.currentTimeMillis()
            prefs.edit().putLong("community.at", communityAt).apply()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {
            communityError = true // keep the last good copy
        } finally {
            communityLoading = false
        }
    }

    fun recipe(id: String) = catalog.brew.recipes.firstOrNull { it.id == id } ?: mine.firstOrNull { it.id == id }
        ?: community.firstOrNull { it.id == id }

    /** Last opened recipe, shown by the home screen widget. Opening counts here; "Recent" on Home uses [last] (started). */
    var lastRecipeId: String?
        get() = prefs.getString("last", null)
        set(v) = prefs.edit { putString("last", v) }

    // Swiss Precision state in its own versioned key: damage here never touches "mine" or the settings.
    private val swissPrefs: SwissPrefs = run {
        val raw = prefs.getString("swiss.v1", null) ?: return@run SwissPrefs()
        runCatching { json.decodeFromString<SwissPrefs>(raw).takeIf { it.valid() } }.getOrNull() ?: run {
            storageError = true
            prefs.edit().putString("swiss.v1.damaged.${System.currentTimeMillis()}", raw).remove("swiss.v1").commit()
            SwissPrefs()
        }
    }
    var favorites by mutableStateOf(swissPrefs.favorites.distinct())
        private set
    var last by mutableStateOf(swissPrefs.last)
        private set
    private fun saveSwiss() {
        val ok = !blocked && runCatching { prefs.edit().putString("swiss.v1", json.encodeToString(SwissPrefs(1, favorites, last))).commit() }.getOrDefault(false)
        if (!ok) storageError = true // keeps working in memory
    }
    fun isFavorite(id: String) = id in favorites
    fun toggleFavorite(id: String) { favorites = if (id in favorites) favorites - id else favorites + id; saveSwiss() }
    fun recordStart(l: Last) { last = l; saveSwiss() }
    /** Recipes still available now (catalog, mine, community when on); a deleted copy is skipped, not shown as a dead link. */
    fun available(id: String) = catalog.brew.recipes.firstOrNull { it.id == id } ?: mine.firstOrNull { it.id == id } ?: communityVisible.firstOrNull { it.id == id }

    private val boot get() = android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 0)
    fun storeSession(s: Session?) {
        val ok = !blocked && runCatching {
            prefs.edit().apply { if (s == null) remove("swiss.v1.session") else putString("swiss.v1.session", json.encodeToString(StoredSession(s, boot))) }.commit()
        }.getOrDefault(false)
        if (!ok) storageError = true
    }

    init {
        // Restore a session that survived process death; after a reboot it comes back paused and the user decides.
        prefs.getString("swiss.v1.session", null)?.let { raw ->
            val stored = runCatching { json.decodeFromString<StoredSession>(raw).takeIf { it.session.valid(catalog.brew.methods) } }.getOrNull()
            if (stored == null) { storageError = true; prefs.edit().putString("swiss.v1.session.damaged.${System.currentTimeMillis()}", raw).remove("swiss.v1.session").commit() }
            else {
                val (s, recovered) = restoreSession(stored, boot, android.os.SystemClock.elapsedRealtime())
                TimerState.attach(context, s, recovered, ::storeSession)
            }
        }
        if (!TimerState.attached) TimerState.attach(context, null, false, ::storeSession)
    }

    companion object {
        @Volatile private var instance: AppState? = null
        fun get(context: Context): AppState {
            instance?.let { return it }
            var created = false
            val s = synchronized(this) { instance ?: AppState(context.applicationContext).also { instance = it; created = true } }
            if (created) TimerState.publish() // after init: the restored, settled session replaces the watch's last frame
            return s
        }
    }
}
