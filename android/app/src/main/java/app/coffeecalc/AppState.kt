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

enum class Hardness { PPM, DH, GPG }

/** Settings + custom recipes in SharedPreferences, exposed as Compose state. */
class AppState(private val context: Context) {
    private val prefs = context.getSharedPreferences("cc", Context.MODE_PRIVATE)
    private fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    val catalog = Catalog(asset("methods.json"), asset("grinders.json"), asset("water.json"))
    val water = WaterCalc(catalog.water.molarMass)

    var units by mutableStateOf(Units.valueOf(prefs.getString("units", "METRIC")!!))
        private set
    var grinder by mutableStateOf(prefs.getString("grinder", "c40")!!)
        private set
    var hardness by mutableStateOf(Hardness.valueOf(prefs.getString("hardness", "PPM")!!))
        private set
    var dynamicColor by mutableStateOf(prefs.getBoolean("dynamic", false))
        private set
    val mine = mutableStateListOf<Recipe>().apply {
        prefs.getString("mine", null)?.let { addAll(json.decodeFromString<List<Recipe>>(it)) }
    }

    fun updateUnits(v: Units) { units = v; prefs.edit { putString("units", v.name) } }
    fun updateGrinder(v: String) { grinder = v; prefs.edit { putString("grinder", v) } }
    fun updateHardness(v: Hardness) { hardness = v; prefs.edit { putString("hardness", v.name) } }
    fun updateDynamicColor(v: Boolean) { dynamicColor = v; prefs.edit { putBoolean("dynamic", v) } }
    fun addMine(r: Recipe) { mine.add(r); saveMine() }
    fun removeMine(r: Recipe) { mine.remove(r); saveMine() }
    private fun saveMine() = prefs.edit { putString("mine", json.encodeToString(mine.toList())) }

    fun recipe(id: String) = catalog.brew.recipes.firstOrNull { it.id == id } ?: mine.firstOrNull { it.id == id }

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
