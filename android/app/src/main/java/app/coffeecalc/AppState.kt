package app.coffeecalc

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import app.coffeecalc.domain.Catalog
import app.coffeecalc.domain.Recipe
import app.coffeecalc.domain.Units
import app.coffeecalc.domain.WaterCalc
import app.coffeecalc.domain.json
import app.coffeecalc.domain.valid
import app.coffeecalc.domain.COMMUNITY_URL
import app.coffeecalc.domain.parseCommunity

enum class Hardness { PPM, DH, GPG }

/** Settings + custom recipes in SharedPreferences, exposed as Compose state. */
class AppState(private val context: Context) {
    private val prefs = context.getSharedPreferences("cc", Context.MODE_PRIVATE)
    private fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    val catalog = Catalog(asset("methods.json"), asset("grinders.json"), asset("water.json"))
    val water = WaterCalc(catalog.water.molarMass)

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
    var grinder by mutableStateOf(setting("grinder", "c40") { prefs.getString("grinder", "c40")!!.also { id -> require(catalog.grind.grinders.any { it.id == id }) } })
        private set
    var hardness by mutableStateOf(setting("hardness", Hardness.PPM) { Hardness.valueOf(prefs.getString("hardness", "PPM")!!) })
        private set
    var dynamicColor by mutableStateOf(setting("dynamic", false) { prefs.getBoolean("dynamic", false) })
        private set
    /** Method ids the user hid from the Brew list. Unknown ids (removed methods) are dropped. */
    var hiddenMethods by mutableStateOf(setting("hidden", emptySet<String>()) {
        prefs.getStringSet("hidden", emptySet())!!.filterTo(mutableSetOf()) { id -> catalog.brew.methods.any { it.id == id } }
    })
        private set
    var onboarded by mutableStateOf(setting("onboarded", false) { prefs.getBoolean("onboarded", false) })
        private set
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

    fun updateUnits(v: Units) { if (saveSetting("units", v.name)) units = v }
    fun updateGrinder(v: String) { if (saveSetting("grinder", v)) grinder = v }
    fun updateHardness(v: Hardness) { if (saveSetting("hardness", v.name)) hardness = v }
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
    fun finishOnboarding() {
        if (!blocked && runCatching { prefs.edit().putBoolean("onboarded", true).commit() }.getOrDefault(false)) onboarded = true else storageError = true
    }
    fun replaceMine(list: List<Recipe>): Boolean {
        val ok = !blocked && runCatching { prefs.edit().putString("mine", json.encodeToString(list)).commit() }.getOrDefault(false)
        if (ok) { mine.clear(); mine.addAll(list) } else storageError = true
        return ok
    }
    fun addMine(r: Recipe) = replaceMine(mine.toList() + r)
    fun removeMine(r: Recipe) = replaceMine(mine.toList() - r)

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

    /** Last opened recipe, shown by the home screen widget. */
    var lastRecipeId: String?
        get() = prefs.getString("last", null)
        set(v) = prefs.edit { putString("last", v) }

    companion object {
        @Volatile private var instance: AppState? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: AppState(context.applicationContext).also { instance = it }
        }
    }
}
