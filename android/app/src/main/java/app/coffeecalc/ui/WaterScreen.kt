@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.coffeecalc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.coffeecalc.AppState
import app.coffeecalc.Hardness
import app.coffeecalc.R
import app.coffeecalc.domain.BaseWater
import app.coffeecalc.domain.BlendSolve
import app.coffeecalc.domain.DEFAULT_CONC
import app.coffeecalc.domain.DEFAULT_SALTS
import app.coffeecalc.domain.DISTILLED
import app.coffeecalc.domain.WaterBlend
import app.coffeecalc.domain.WaterConcentrates
import app.coffeecalc.domain.WaterHardness
import app.coffeecalc.domain.WaterProfile
import app.coffeecalc.domain.WaterSalts
import app.coffeecalc.domain.activeProfiles
import app.coffeecalc.domain.archiveProfile
import app.coffeecalc.domain.archivedProfiles
import app.coffeecalc.domain.blendFor
import app.coffeecalc.domain.blendWater
import app.coffeecalc.domain.duplicateProfile
import app.coffeecalc.domain.editProfile
import app.coffeecalc.domain.hardnessToPpm
import app.coffeecalc.domain.json
import app.coffeecalc.domain.MachineRow
import app.coffeecalc.domain.machineCheck
import app.coffeecalc.domain.measure
import app.coffeecalc.domain.num
import app.coffeecalc.domain.ppmToDh
import app.coffeecalc.domain.ppmToGpg
import app.coffeecalc.domain.saltsFor
import app.coffeecalc.domain.validWaterProfile

/** Display unit of the hardness setting; inputs accept the same unit (ppm inside). */
private fun unitId(h: Hardness) = when (h) { Hardness.PPM -> "ppm"; Hardness.DH -> "dh"; Hardness.GPG -> "gpg" }
private fun unitLabel(h: Hardness) = when (h) { Hardness.PPM -> "ppm"; Hardness.DH -> "°dH"; Hardness.GPG -> "gpg" }
internal fun fromPpm(h: Hardness, ppm: Double) = when (h) { Hardness.PPM -> ppm; Hardness.DH -> ppmToDh(ppm); Hardness.GPG -> ppmToGpg(ppm) }
internal fun fmtHard(h: Hardness, ppm: Double) = if (h == Hardness.PPM) "${num(ppm, 1)} ppm" else "${num(fromPpm(h, ppm), 2)} ${unitLabel(h)}"

/** GH / KH pair typed in the display unit. */
@Composable
private fun HardnessFields(state: AppState, value: WaterHardness, onValue: (WaterHardness) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val h = state.hardness
    Row(modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        NumberField("GH", fromPpm(h, value.gh), { onValue(value.copy(gh = hardnessToPpm(unitId(h), it))) }, Modifier.weight(1f), enabled)
        NumberField("KH", fromPpm(h, value.kh), { onValue(value.copy(kh = hardnessToPpm(unitId(h), it))) }, Modifier.weight(1f), enabled)
    }
    Text("${stringResource(R.string.water_gh)} · ${stringResource(R.string.water_kh)}", style = Swiss.caption, color = LocalSwiss.current.secondary)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WaterScreen(state: AppState) {
    val l = lang()
    val c = LocalSwiss.current
    val recipes = state.catalog.water.recipes
    var custom by rememberSaveable { mutableStateOf(false) }
    val pick = state.waterSelected
    val builtin = recipes.firstOrNull { it.id == pick }
    val profile = state.waterProfiles.firstOrNull { it.id == pick }.takeIf { !custom }
    // The first recipe in water.json is the default (Holy Water, the app creator's pick).
    var gh by rememberSaveable { mutableDoubleStateOf(builtin?.gh ?: recipes.first().gh) }
    var kh by rememberSaveable { mutableDoubleStateOf(builtin?.kh ?: recipes.first().kh) }
    var liters by rememberSaveable { mutableDoubleStateOf(1.0) }
    var direct by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    // The profile being edited, as JSON so it survives rotation; isNew: not stored yet.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var editingNew by rememberSaveable { mutableStateOf(false) }
    fun edit(p: WaterProfile, new: Boolean) { editing = json.encodeToString(p); editingNew = new }
    val now = { System.currentTimeMillis() }

    val scroll = rememberScrollState()
    androidx.compose.runtime.LaunchedEffect(editing != null) { scroll.scrollTo(0) }
    TabScaffold { mod ->
    Column(mod.verticalScroll(scroll)) {
        ResumeRow()
        ScreenTitle(stringResource(R.string.water))
        Text(stringResource(R.string.water_potability), Modifier.padding(top = 8.dp), style = Swiss.caption, color = c.secondary)
        editing?.let { raw ->
            val p = remember(raw) { json.decodeFromString<WaterProfile>(raw) }
            ProfileEditor(state, p, onCancel = { editing = null }) { edited ->
                val saved = if (editingNew) edited.copy(createdAt = now(), updatedAt = now())
                    else editProfile(state.waterProfiles.first { it.id == p.id }, edited, now())
                if (state.saveWaterProfile(saved)) { state.updateWaterPick(saved.id); custom = false; editing = null }
            }
            return@Column
        }
        Section(stringResource(R.string.recipe_water), rule = false) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                recipes.forEach { r ->
                    FilterChip(selected = !custom && pick == r.id, onClick = { custom = false; state.updateWaterPick(r.id); gh = r.gh; kh = r.kh },
                        label = { Text(r.name + if (r.verified) "" else " *") }, modifier = Modifier.heightIn(min = Swiss.hit))
                }
                activeProfiles(state.waterProfiles).forEach { p ->
                    FilterChip(selected = profile?.id == p.id, onClick = { custom = false; state.updateWaterPick(p.id) },
                        label = { Text(p.name) }, modifier = Modifier.heightIn(min = Swiss.hit))
                }
                FilterChip(selected = custom, onClick = { custom = true }, label = { Text(stringResource(R.string.custom)) }, modifier = Modifier.heightIn(min = Swiss.hit))
            }
            if (!custom && builtin != null) {
                Text(listOf(builtin.note.of(l), "GH ${fmtHard(state.hardness, builtin.gh)}", "KH ${fmtHard(state.hardness, builtin.kh)}", builtin.source.author).filter { it.isNotEmpty() }.joinToString(" · "),
                    Modifier.padding(top = 8.dp), style = Swiss.caption, color = c.secondary)
                if (!builtin.verified) Row(Modifier.padding(top = 8.dp)) { Badge(stringResource(R.string.unverified)) }
            }
        }
        if (profile != null) {
            ProfileSummary(state, profile)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { edit(profile, false) }) { Text(stringResource(R.string.water_edit)) }
                OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), onClick = { edit(duplicateProfile(profile, state.newWaterId(), now(), l), true) }) { Text(stringResource(R.string.water_duplicate)) }
                TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = {
                    // The selection falls back to the first built-in; show its numbers.
                    if (state.saveWaterProfile(archiveProfile(profile, true, now()))) { gh = recipes.first().gh; kh = recipes.first().kh }
                }) { Text(stringResource(R.string.water_archive)) }
            }
            WaterPlanView(state, profile.base, profile.target, profile.method, profile.liters, profile.concentrates, profile.salts, profile.blend, more)
        } else {
            Section("${stringResource(R.string.water_target)} · ${unitLabel(state.hardness)} (CaCO3)") {
                HardnessFields(state, WaterHardness(gh, kh), { gh = it.gh; kh = it.kh; custom = true })
                NumberField(stringResource(R.string.volume), liters, { liters = it }, Modifier.padding(top = 8.dp))
                Choice(listOf(false to stringResource(R.string.concentrates), true to stringResource(R.string.direct_salts)), direct, { direct = it },
                    Modifier.padding(top = 16.dp))
                // A built-in is never edited: its Edit action is Duplicate (profileFromBuiltin); typed numbers become a distilled-base profile.
                OutlinedButton(colors = inkOutlined(), shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 16.dp), onClick = {
                    val id = state.newWaterId()
                    edit(if (!custom && builtin != null) state.lab.profileFromBuiltin(builtin, id, now(), l)
                        else WaterProfile(id, "", 1, now(), now(), base = DISTILLED, target = WaterHardness(gh, kh), method = if (direct) "direct" else "concentrate",
                            salts = DEFAULT_SALTS, concentrates = DEFAULT_CONC, liters = liters.takeIf { it.isFinite() } ?: 1.0), true)
                }) { Text(stringResource(R.string.water_save_profile)) }
            }
            WaterPlanView(state, DISTILLED, WaterHardness(gh, kh), if (direct) "direct" else "concentrate", liters, DEFAULT_CONC, DEFAULT_SALTS, null, more)
        }
        TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 16.dp),
            onClick = { edit(WaterProfile(state.newWaterId(), "", 1, now(), now(), base = BaseWater("filtered", gh = 0.0, kh = 0.0),
                target = WaterHardness(gh, kh), method = "concentrate", salts = DEFAULT_SALTS, concentrates = DEFAULT_CONC, liters = 1.0), true) }) {
            Text(stringResource(R.string.water_new))
        }
        val archived = archivedProfiles(state.waterProfiles)
        if (archived.isNotEmpty()) Section(stringResource(R.string.water_archived)) {
            archived.forEach { p ->
                Kv(p.name, "GH ${fmtHard(state.hardness, p.target.gh)} · KH ${fmtHard(state.hardness, p.target.kh)}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { state.saveWaterProfile(archiveProfile(p, false, now())) }) { Text(stringResource(R.string.water_restore)) }
                    TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { edit(duplicateProfile(p, state.newWaterId(), now(), l), true) }) { Text(stringResource(R.string.water_duplicate)) }
                }
            }
        }
        TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 16.dp), onClick = { more = !more }) {
            Text(stringResource(if (more) R.string.water_less else R.string.water_more))
        }
        if (more) {
            BlendTool(state, profile?.target ?: WaterHardness(gh, kh))
            LabelTool(state) { gh = it.gh; kh = it.kh; custom = true }
        }
        Text(stringResource(R.string.water_machine_copy), Modifier.padding(top = 24.dp, bottom = 48.dp), style = Swiss.caption, color = c.secondary)
    }
    }
}

@Composable
private fun kindName(kind: String) = stringResource(when (kind) {
    "distilled" -> R.string.water_kind_distilled; "ro" -> R.string.water_kind_ro; "filtered" -> R.string.water_kind_filtered
    "bottled" -> R.string.water_kind_bottled; else -> R.string.water_kind_custom
})

@Composable
private fun basisName(basis: String?) = stringResource(when (basis) {
    "measured" -> R.string.water_basis_measured; "label" -> R.string.water_basis_label; "estimate" -> R.string.water_basis_estimate; else -> R.string.water_basis_none
})

internal fun saltFormula(id: String) = id.replace("_", "·")

@Composable
internal fun saltName(id: String) = stringResource(when (id) {
    "MgSO4_7H2O" -> R.string.water_salt_MgSO4_7H2O; "CaCl2_2H2O" -> R.string.water_salt_CaCl2_2H2O; "KHCO3" -> R.string.water_salt_KHCO3; else -> R.string.water_salt_NaHCO3
})

@Composable
private fun methodName(m: String) = stringResource(when (m) { "direct" -> R.string.direct_salts; "blend" -> R.string.water_method_blend; else -> R.string.concentrates })

/** A base water line: kind and name, GH/KH, and where the numbers come from (a label value is never shown as measured). */
@Composable
private fun sourceLine(state: AppState, s: BaseWater) = listOfNotNull(
    listOfNotNull(kindName(s.kind), s.name?.takeIf { it.isNotBlank() }).joinToString(" "),
    "GH ${fmtHard(state.hardness, s.gh)} · KH ${fmtHard(state.hardness, s.kh)}",
    s.basis?.let { basisName(it) },
    s.tds?.let { "${stringResource(R.string.water_tds)} ${num(it, 0)}" },
).joinToString(" · ")

@Composable
private fun ProfileSummary(state: AppState, p: WaterProfile) {
    Section(p.name) {
        Kv(stringResource(R.string.water_base), sourceLine(state, p.base))
        Kv(stringResource(R.string.water_target), "GH ${fmtHard(state.hardness, p.target.gh)} · KH ${fmtHard(state.hardness, p.target.kh)}")
        Kv(stringResource(R.string.water_method), methodName(p.method))
        if (p.method != "blend") Kv(stringResource(R.string.water_salt_hardness), saltName(p.salts.hardness))
        if (p.method != "blend") Kv(stringResource(R.string.water_salt_buffer), saltName(p.salts.buffer))
        p.blend?.let { Kv(stringResource(R.string.water_blend_with), sourceLine(state, it.with)) }
        Kv(stringResource(R.string.water_batch), "${num(p.liters, 2)} L")
        p.notes?.takeIf { it.isNotBlank() }?.let { Text(it, Modifier.padding(top = 8.dp), style = Swiss.body) }
    }
}

@Composable
private fun levelNote(level: String, scale: Double) = when (level) {
    "unmeasurable" -> stringResource(R.string.water_unmeasurable, num(scale, 3))
    "coarse" -> stringResource(R.string.water_coarse, num(scale, 3))
    else -> null
}

@Composable
private fun errorText(codes: List<String>) = codes.map { stringResource(when (it) {
    "name" -> R.string.water_err_name; "ppm" -> R.string.water_err_ppm; "distilledNotZero" -> R.string.water_err_distilledNotZero
    "batch" -> R.string.water_err_batch; "concentrate" -> R.string.water_err_concentrate; "concentrateFull" -> R.string.water_err_concentrateFull
    "blendMissing" -> R.string.water_err_blendMissing; "blendUnexpected" -> R.string.water_err_blendUnexpected; else -> R.string.water_err_fraction
}) }.joinToString(" ")

/** Plan of one water: amounts, dilution in words, scale levels, the salts' ions, bottles and the optional machine check. */
@Composable
private fun WaterPlanView(state: AppState, base: BaseWater, target: WaterHardness, method: String, liters: Double, conc: WaterConcentrates, salts: WaterSalts, blend: WaterBlend?, more: Boolean) {
    val c = LocalSwiss.current
    val lab = state.lab
    val scale = state.waterScale
    if (method == "blend") {
        if (blend == null) return
        Section(stringResource(R.string.water_result)) {
            val f = blend.fractionBase
            val solve = if (f == null) blendFor(base, blend.with, target, liters) else null
            val mix = solve?.blend ?: blendWater(base, blend.with, f!!, liters)
            Big(stringResource(R.string.water_water_a), "${num(mix.aG, 1)} g")
            Big(stringResource(R.string.water_water_b), "${num(mix.bG, 1)} g")
            Text(stringResource(R.string.water_blend_weighing), style = Swiss.caption, color = c.secondary)
            Text(solve?.let { blendText(state, it, target) } ?: stringResource(R.string.water_blend_ok, num(mix.aG, 1), num(mix.bG, 1), fmtHard(state.hardness, mix.gh), fmtHard(state.hardness, mix.kh)),
                Modifier.padding(top = 12.dp), style = Swiss.body, color = c.ink)
            MachineRows(state, WaterHardness(mix.gh, mix.kh), emptyMap())
        }
        return
    }
    val plan = lab.prepareWater(base, target, method, liters.takeIf { it.isFinite() }, conc, salts)
    Section {
        if (plan.status == "invalid") {
            Big(stringResource(R.string.water_result), "—")
            Text(errorText(plan.errors), Modifier.padding(top = 8.dp), style = Swiss.body, color = c.accent)
            return@Section
        }
        val w = liters * 1000
        plan.dilution?.let { d ->
            val axis = if (d.axis == "kh") "KH" else "GH"
            val (have, want) = if (d.axis == "kh") base.kh to target.kh else base.gh to target.gh
            val rest = stringResource(when { d.axis == "both" -> R.string.water_dilute_none; d.axis == "gh" -> R.string.water_dilute_buffer; else -> R.string.water_dilute_hardness })
            Text(stringResource(R.string.water_dilute, axis, fmtHard(state.hardness, have), fmtHard(state.hardness, want), num(plan.baseG, 0), num(plan.distilledG, 0), rest),
                Modifier.padding(bottom = 8.dp), style = Swiss.body, color = c.ink)
        }
        val grams = plan.concentrateG ?: plan.saltG!!
        val names = if (plan.concentrateG != null) stringResource(R.string.hardness_conc).substringBefore(" (") to stringResource(R.string.buffer_conc).substringBefore(" (")
            else saltName(salts.hardness) to saltName(salts.buffer)
        val digits = if (plan.concentrateG != null) 1 else 3
        for ((name, g) in listOf(names.first to grams.hardness, names.second to grams.buffer)) {
            val m = measure(g, scale)
            val ml = if (plan.concentrateG != null) "≈ ${num(g, 1)} ml" else null
            Big(name, "${num(g, digits)} g", note = listOfNotNull(ml, levelNote(m.level, scale)).joinToString(" · ").ifEmpty { null })
        }
        if (base.kind == "distilled") Big(stringResource(R.string.distilled), "${num(plan.baseG + plan.distilledG, 0)} g", accent = true)
        else {
            Big(stringResource(R.string.water_base_g), "${num(plan.baseG, 0)} g", accent = true)
            if (plan.distilledG > 0) Big(stringResource(R.string.water_kind_distilled), "${num(plan.distilledG, 0)} g")
        }
        plan.result?.let { Kv(stringResource(R.string.water_result), "GH ${fmtHard(state.hardness, it.gh)} · KH ${fmtHard(state.hardness, it.kh)}") }
        if (method == "direct") lab.advice(base, target, liters, scale, salts)?.takeIf { it.offerConcentrate }?.let { advice ->
            val alt = lab.prepareWater(base, target, "concentrate", liters, DEFAULT_CONC, salts).concentrateG
            Text(stringResource(R.string.water_offer_conc), Modifier.padding(top = 12.dp), style = Swiss.body, color = c.accent)
            if (alt != null) {
                Kv(stringResource(R.string.hardness_conc).substringBefore(" ("), "${num(alt.hardness, 1)} g", note = levelNote(advice.concentrate!!.first, scale))
                Kv(stringResource(R.string.buffer_conc).substringBefore(" ("), "${num(alt.buffer, 1)} g", note = levelNote(advice.concentrate.second, scale))
            }
        }
        // Only what the salts add; never the composition of the whole water (the base's own ions are unknown).
        val addedGh = target.gh - plan.baseG * base.gh / w
        val addedKh = target.kh - plan.baseG * base.kh / w
        val ions = lab.addedIons(addedGh, addedKh, salts)
        // Progressive disclosure: on demand, except the chloride of a calcium chloride profile, which is always shown.
        if (more || salts.hardness == "CaCl2_2H2O") {
            Label(stringResource(R.string.water_added_ions), Modifier.padding(top = 16.dp, bottom = 4.dp))
            Text(ions.entries.joinToString(" · ") { (k, v) -> "$k ${num(v, 1)}" }, style = Swiss.body, color = c.ink)
            Text(stringResource(R.string.water_added_ions_note), style = Swiss.caption, color = c.secondary)
        }
        MachineRows(state, plan.result ?: target, ions)
    }
    Bottles(state, method, conc, salts)
}

/** One concentrate bottle per salt; calcium and bicarbonate never share one. */
@Composable
private fun Bottles(state: AppState, method: String, conc: WaterConcentrates, salts: WaterSalts) {
    val c = LocalSwiss.current
    val scale = state.waterScale
    Section(stringResource(R.string.water_one_bottle)) {
        for ((id, ppm) in listOf(salts.hardness to conc.hardness, salts.buffer to conc.buffer)) {
            val g = state.lab.concentrateSalt(id, ppm, 1.0)
            val m = measure(g, scale)
            Text(stringResource(R.string.water_bottle_line, saltName(id), num(g, 3), "1000", num(ppm, 0)), style = Swiss.body, color = c.ink)
            levelNote(m.level, scale)?.let {
                Text("$it ${stringResource(R.string.water_min_bottle, saltName(id), num(state.lab.minConcentrateL(id, ppm, scale), 1))}", style = Swiss.caption, color = c.accent)
            }
        }
        Text(stringResource(R.string.water_mass_model), Modifier.padding(top = 8.dp), style = Swiss.caption, color = c.secondary)
        if (salts.hardness == "CaCl2_2H2O") Text(stringResource(R.string.water_cacl2_note), Modifier.padding(top = 8.dp), style = Swiss.caption, color = c.secondary)
        Text(stringResource(R.string.water_bicarb_note), Modifier.padding(top = 8.dp), style = Swiss.caption, color = c.secondary)
        if (method == "concentrate") Text(stringResource(R.string.water_never_mix), Modifier.padding(top = 8.dp), style = Swiss.caption, color = c.accent)
    }
}

/** A row counted from the salts only (basis added: chloride, also for blends) is never shown as the water's total. */
internal fun machineQualifier(r: MachineRow): Int? = if (r.basis == "added") R.string.water_salts_only else null

/** Plain arithmetic against the numbers the user typed from their manual; never a verdict. */
@Composable
private fun MachineRows(state: AppState, water: WaterHardness, ions: Map<String, Double>) {
    val spec = state.machineSpec ?: return
    val rows = machineCheck(water, ions, spec)
    if (rows.isEmpty()) return
    Label(stringResource(R.string.water_machine), Modifier.padding(top = 16.dp, bottom = 4.dp))
    for (r in rows) {
        val name = if (r.param == "chloride") stringResource(R.string.water_chloride) else r.param.uppercase()
        val value = if (r.param == "chloride") "${num(r.value, 1)} mg/L" else fmtHard(state.hardness, r.value)
        val limit = { x: Double -> if (r.param == "chloride") "${num(x, 1)} mg/L" else fmtHard(state.hardness, x) }
        val text = when (r.status) {
            "below" -> stringResource(R.string.water_cmp_below, name, value, limit(r.min!!))
            "above" -> stringResource(R.string.water_cmp_above, name, value, limit(r.max!!))
            else -> stringResource(R.string.water_cmp_in, name, value)
        }
        Text(machineQualifier(r)?.let { stringResource(it, text) } ?: text, style = Swiss.body, color = LocalSwiss.current.ink)
    }
    Text(stringResource(R.string.water_machine_copy), style = Swiss.caption, color = LocalSwiss.current.secondary)
}

@Composable
private fun blendText(state: AppState, r: BlendSolve, target: WaterHardness): String {
    val h = state.hardness
    fun pct(x: Double?) = x?.let { num(it * 100, 0) } ?: "—"
    return when (r.status) {
        "ok" -> stringResource(R.string.water_blend_ok, num(r.blend.aG, 1), num(r.blend.bG, 1), fmtHard(h, r.blend.gh), fmtHard(h, r.blend.kh))
        "conflict" -> stringResource(R.string.water_blend_conflict, pct(r.perAxis.first), pct(r.perAxis.second), pct(r.blend.aG / (r.blend.aG + r.blend.bG)), num(fromPpm(h, r.blend.gh), 0), num(fromPpm(h, r.blend.kh), 0))
        else -> {
            val (axis, side) = r.outOfRange.first()
            val t = fmtHard(h, if (axis == "gh") target.gh else target.kh)
            if (side == "above") stringResource(R.string.water_blend_above, axis.uppercase(), t) else stringResource(R.string.water_blend_below, axis.uppercase(), t)
        }
    }
}

/** WATER-003 on demand: two known waters and the current target. */
@Composable
private fun BlendTool(state: AppState, target: WaterHardness) {
    var a by rememberSaveable { mutableStateOf(listOf(150.0, 120.0)) }
    var b by rememberSaveable { mutableStateOf(listOf(0.0, 0.0)) }
    var liters by rememberSaveable { mutableDoubleStateOf(1.0) }
    Section(stringResource(R.string.water_blend_title)) {
        Label(stringResource(R.string.water_water_a))
        HardnessFields(state, WaterHardness(a[0], a[1]), { a = listOf(it.gh, it.kh) })
        Label(stringResource(R.string.water_water_b), Modifier.padding(top = 8.dp))
        HardnessFields(state, WaterHardness(b[0], b[1]), { b = listOf(it.gh, it.kh) })
        NumberField(stringResource(R.string.volume), liters, { liters = it }, Modifier.padding(top = 8.dp))
        val ok = (a + b + target.gh + target.kh).all { it.isFinite() && it >= 0 } && liters in 0.05..100.0
        if (!ok) { Text("—", style = Swiss.body); return@Section }
        val r = blendFor(BaseWater("custom", gh = a[0], kh = a[1]), BaseWater("custom", gh = b[0], kh = b[1]), target, liters)
        Kv("${stringResource(R.string.water_target)}", "GH ${fmtHard(state.hardness, target.gh)} · KH ${fmtHard(state.hardness, target.kh)}")
        Big(stringResource(R.string.water_water_a), "${num(r.blend.aG, 1)} g")
        Big(stringResource(R.string.water_water_b), "${num(r.blend.bG, 1)} g")
        Text(stringResource(R.string.water_blend_weighing), style = Swiss.caption, color = LocalSwiss.current.secondary)
        Text(blendText(state, r, target), Modifier.padding(top = 8.dp), style = Swiss.body, color = LocalSwiss.current.ink)
    }
}

/** A bottled-water label in mg/L of the ions: the only ion input; the result is ppm with basis label. */
@Composable
private fun LabelTool(state: AppState, onApply: (WaterHardness) -> Unit) {
    var ions by rememberSaveable { mutableStateOf(listOf(Double.NaN, Double.NaN, Double.NaN, Double.NaN)) }
    Section(stringResource(R.string.water_label_title)) {
        val names = listOf("Ca", "Mg", "HCO3", "CO3")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            names.forEachIndexed { i, n -> NumberField(n, ions[i], { v -> ions = ions.toMutableList().also { it[i] = v } }, Modifier.weight(1f)) }
        }
        Text(stringResource(R.string.water_label_note), style = Swiss.caption, color = LocalSwiss.current.secondary)
        // An empty field is a missing ion (0); typed text that is not a number is invalid.
        val v = ions.map { if (it.isNaN()) 0.0 else it }
        val r = state.lab.ionsToPpm(v[0], v[1], v[2], v[3])
        if (r == null) Text(stringResource(R.string.water_label_invalid), style = Swiss.body, color = LocalSwiss.current.accent)
        else {
            Kv(stringResource(R.string.water_result), "GH ${fmtHard(state.hardness, r.gh)} · KH ${fmtHard(state.hardness, r.kh)}", note = stringResource(R.string.water_basis_label))
            TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { onApply(r) }) { Text(stringResource(R.string.water_label_apply)) }
        }
    }
}

/** Name, base water and target first; method, salts, concentrates, batch and notes after. A refused profile is never saved. */
@Composable
private fun ProfileEditor(state: AppState, initial: WaterProfile, onCancel: () -> Unit, onSave: (WaterProfile) -> Unit) {
    val c = LocalSwiss.current
    var p by remember(initial.id) { mutableStateOf(initial) }
    var tried by remember(initial.id) { mutableStateOf(false) }
    var label by remember(initial.id) { mutableStateOf(false) }
    val saltNames = app.coffeecalc.domain.SALTS.associate { it.id to saltName(it.id) }
    Section(stringResource(R.string.water_name), rule = false) {
        OutlinedTextField(p.name, { p = p.copy(name = it) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.water_name)) }, textStyle = Swiss.row)
    }
    Section(stringResource(R.string.water_base)) {
        SourceEditor(state, p.base) { p = p.copy(base = it) }
        if (p.base.kind == "bottled") TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = { label = !label }) { Text(stringResource(R.string.water_label_title)) }
        if (label) LabelTool(state) { p = p.copy(base = p.base.copy(gh = it.gh, kh = it.kh, basis = "label")); label = false }
    }
    Section("${stringResource(R.string.water_target)} · ${unitLabel(state.hardness)} (CaCO3)") {
        HardnessFields(state, p.target, { p = p.copy(target = it) })
    }
    Section(stringResource(R.string.water_method)) {
        Choice(listOf("concentrate" to stringResource(R.string.concentrate), "direct" to stringResource(R.string.water_method_direct), "blend" to stringResource(R.string.water_method_blend)),
            p.method, { m -> p = p.copy(method = m, blend = if (m == "blend") p.blend ?: WaterBlend(DISTILLED, null) else null) })
        if (p.method == "blend") {
            Label(stringResource(R.string.water_blend_with), Modifier.padding(top = 16.dp))
            val with = p.blend!!.with
            SourceEditor(state, with) { p = p.copy(blend = p.blend!!.copy(with = it)) }
            NumberField(stringResource(R.string.water_fraction), p.blend!!.fractionBase ?: Double.NaN,
                { p = p.copy(blend = p.blend!!.copy(fractionBase = it.takeUnless { v -> v.isNaN() })) }, Modifier.padding(top = 8.dp))
        } else {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Dropdown(stringResource(R.string.water_salt_hardness), saltsFor("hardness"), p.salts.hardness, { saltFormula(it) }, { p = p.copy(salts = p.salts.copy(hardness = it)) }, detail = { saltNames.getValue(it) })
                if (p.salts.hardness == "CaCl2_2H2O") Text(stringResource(R.string.water_cacl2_note), style = Swiss.caption, color = c.secondary)
                Dropdown(stringResource(R.string.water_salt_buffer), saltsFor("buffer"), p.salts.buffer, { saltFormula(it) }, { p = p.copy(salts = p.salts.copy(buffer = it)) }, detail = { saltNames.getValue(it) })
                if (p.method == "concentrate") Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    NumberField(stringResource(R.string.water_conc_hardness), p.concentrates.hardness, { p = p.copy(concentrates = p.concentrates.copy(hardness = it)) }, Modifier.weight(1f))
                    NumberField(stringResource(R.string.water_conc_buffer), p.concentrates.buffer, { p = p.copy(concentrates = p.concentrates.copy(buffer = it)) }, Modifier.weight(1f))
                }
            }
        }
        NumberField(stringResource(R.string.water_batch), p.liters, { p = p.copy(liters = it) }, Modifier.padding(top = 8.dp))
        OutlinedTextField(p.notes.orEmpty(), { p = p.copy(notes = it.ifEmpty { null }) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(stringResource(R.string.water_notes)) }, textStyle = Swiss.row)
    }
    val errors = validWaterProfile(p)
    if (tried && errors.isNotEmpty()) Text(errorText(errors), Modifier.padding(top = 16.dp), style = Swiss.body, color = c.accent)
    Row(Modifier.padding(top = 16.dp, bottom = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.Button(shapes = ButtonDefaults.shapes(), onClick = { tried = true; if (errors.isEmpty()) onSave(p.copy(name = p.name.trim())) }) { Text(stringResource(R.string.water_save)) }
        TextButton(colors = inkText(), shapes = ButtonDefaults.shapes(), onClick = onCancel) { Text(stringResource(R.string.water_cancel)) }
    }
}

/** Kind, name, GH/KH, where they come from and TDS (shown only). No defaults are invented. */
@Composable
private fun SourceEditor(state: AppState, s: BaseWater, onValue: (BaseWater) -> Unit) {
    val c = LocalSwiss.current
    val kinds = app.coffeecalc.domain.BASE_KINDS.associateWith { kindName(it) }
    val bases = (listOf(null) + app.coffeecalc.domain.BASES).associateWith { basisName(it) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Dropdown(null, app.coffeecalc.domain.BASE_KINDS, s.kind, { kinds.getValue(it) }, { k -> onValue(if (k == "distilled") DISTILLED else s.copy(kind = k)) })
        if (s.kind == "ro") Text(stringResource(R.string.water_ro_hint), style = Swiss.caption, color = c.secondary)
        if (s.kind != "distilled") {
            OutlinedTextField(s.name.orEmpty(), { onValue(s.copy(name = it.ifEmpty { null })) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.water_base_name)) }, textStyle = Swiss.row)
            HardnessFields(state, WaterHardness(s.gh, s.kh), { onValue(s.copy(gh = it.gh, kh = it.kh)) })
            Dropdown(stringResource(R.string.water_basis), listOf(null) + app.coffeecalc.domain.BASES, s.basis, { bases.getValue(it) }, { onValue(s.copy(basis = it)) })
            NumberField(stringResource(R.string.water_tds), s.tds ?: Double.NaN, { onValue(s.copy(tds = it.takeUnless { v -> v.isNaN() })) })
            Text(stringResource(R.string.water_tds_note), style = Swiss.caption, color = c.secondary)
        }
    }
}

/** Name left, value right in stronger type (no dial per field). */
@Composable
private fun Big(label: String, value: String, note: String? = null, accent: Boolean = false) {
    Kv(label, value, valueStyle = Swiss.action.copy(color = if (accent) LocalSwiss.current.accent else LocalSwiss.current.ink), note = note)
}
