package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.Json

@Serializable
data class Txt(val pl: String, val en: String) {
    fun of(lang: String) = if (lang == "pl") pl else en
}

@Serializable
data class Step(val at: Int, val to: Double? = null, val text: Txt,
    val tempC: Double? = null, val valve: String? = null, val durationSec: Int? = null)

@Serializable
data class Source(val author: String, val title: String = "", val url: String = "")

@Serializable
data class Recipe(
    val id: String,
    val method: String,
    val verified: Boolean,
    val name: Txt,
    val dose: Double,
    val water: Double,
    val ice: Double? = null,
    val tempC: Double,
    val grindUm: List<Int>,
    val timeSec: Int,
    val steps: List<Step>,
    val source: Source,
    @Serializable(with = VerificationSerializer::class) val verification: String? = null,
    val scalingPolicy: String? = null,
    /** Community only: who sent the issue (the recipe's own author stays in source.author). */
    val submittedBy: String? = null,
    val bypass: Double? = null,
    val targetYield: Double? = null,
    val minDose: Double? = null,
    val maxDose: Double? = null,
    val maxWater: Double? = null,
    val inverted: Boolean? = null,
)

@Serializable
data class Method(val id: String, val group: String, val name: Txt, val icon: String, val absorption: Double, val yieldBased: Boolean = false)

@Serializable
data class Group(val id: String, val name: Txt)

@Serializable
data class MethodsFile(val groups: List<Group>, val methods: List<Method>, val recipes: List<Recipe>)

@Serializable
data class UnitForms(val pl: List<String>, val en: List<String>)

/** A grinder model (grinders.schema.json revision 5). Notation (mechanism) and calibration (umPerStep or points) are separate; neither = notation only. */
@Serializable
data class Grinder(val id: String, val name: String, val umPerStep: Double? = null, val unit: Txt, val verified: Boolean,
    /** Revision 5: plural forms of a counted unit (pl one/few/many, en one/other); null = unit shown as is. */
    val unitCount: UnitForms? = null,
    val firstUm: Double? = null, val numbers: Int? = null, val subLabels: List<String>? = null,
    val manufacturer: String? = null, val model: String? = null, val variant: String? = null,
    val mechanism: String? = null, val adjustment: String? = null, val maxStep: Int? = null, val zero: String? = null,
    val basis: String? = null, val confidence: String? = null, val measure: String? = null,
    val stepsPerRotation: Int? = null, val marks: Int? = null, val firstRotation: Int? = null,
    val increment: Double? = null, val scaleMin: Double? = null, val points: List<CalPoint>? = null)

/** One calibration point: a step (a reading, for a personal point) and its approximate µm of burr travel. */
@Serializable
data class CalPoint(val step: Int, val um: Double, val note: String? = null)

@Serializable
data class Descriptor(val maxUm: Int, val text: Txt)

@Serializable
data class GrindersFile(val grinders: List<Grinder>, val descriptors: List<Descriptor>)

@Serializable
data class Concentrate(val salt: String, val name: Txt, val ppm: Double)

@Serializable
data class WaterSource(val author: String, val url: String)

@Serializable
data class WaterRecipe(
    val id: String, val name: String, val gh: Double, val kh: Double,
    val verified: Boolean, val note: Txt, val source: WaterSource,
)

@Serializable
data class WaterFile(
    val molarMass: Map<String, Double>,
    val concentrates: Map<String, Concentrate>,
    val recipes: List<WaterRecipe>,
)

val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** All shared data, parsed from the JSON files in /shared/data. */
class Catalog(methodsJson: String, grindersJson: String, waterJson: String) {
    val brew = json.decodeFromString<MethodsFile>(methodsJson)
    val grind = json.decodeFromString<GrindersFile>(grindersJson)
    val water = json.decodeFromString<WaterFile>(waterJson)

    fun method(id: String) = brew.methods.first { it.id == id }
    fun descriptor(um: Int) = grind.descriptors.first { um <= it.maxUm }
}

val RECIPE_VERIFICATIONS = setOf("primary", "verified-core", "secondary", "adapted", "generic", "experimental", "unverified")
object VerificationSerializer : JsonTransformingSerializer<String>(String.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonPrimitive && element.isString && element.content !in RECIPE_VERIFICATIONS) JsonPrimitive("unverified") else element
}
fun verificationOf(r: Recipe): String = when {
    r.id.startsWith("community-") -> "community"
    r.verification == null -> if (r.verified) "primary" else "unverified"
    r.verification in RECIPE_VERIFICATIONS -> r.verification
    else -> "unverified"
}
