import subprocess, pathlib, json, hashlib, os, sys
repo = pathlib.Path('/Users/maciejpiesio/src/PERSONAL/coffeecalculator/.director/worktrees/c-legacyand')
out_root = pathlib.Path('/private/tmp/claude-501/s/804922286502/scratchpad/android-out')
env = dict(os.environ, JAVA_HOME='/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home')
sdk = (repo / 'android/local.properties').read_text()
tags = sys.argv[1:] or ['v1.11.0', 'v1.12.0', 'v1.12.2', 'v1.14.0', 'v1.15.0', 'v1.16.0', 'v1.17.0', 'v1.18.0', 'v1.19.0']

TEMPLATE = '''package app.coffeecalc

import app.coffeecalc.domain.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LegacyAndroidAuditTest {
    @Test fun writeWithThisVersionsDomainCode() {
        val out = File(OUTPUT).apply { mkdirs() }
        val catalog = Catalog(File("../../shared/data/methods.json").readText(), File("../../shared/data/grinders.json").readText(), File("../../shared/data/water.json").readText())
        val r = catalog.brew.recipes[0].copy(id = "mine-audit", name = Txt("Audyt", "Audit"))
        val m = catalog.brew.methods.first { it.id == r.method }
        val ratio = r.water / r.dose
        var e = journalSnapshot(r, r.water - r.dose * 2, ratio, "manual", 1766797200000L, "journal-audit").copy(note = "Synthetic audit", rating = 4)
        //SNAP e = e.copy(brewSnapshot = BrewSnapshot.capture(r, planBrew(r, Mode.DOSE, r.dose, ratio, m.absorption, catalog.brew.methods), ratio, Mode.DOSE, r.dose, m, null, null, null))
        assertTrue(validEntry(e))
        fun vec(n: String) = json.parseToJsonElement(File("../../shared/test-vectors/$n.json").readText()).jsonObject
        fun valid(o: JsonObject) = o["valid"]?.jsonPrimitive?.booleanOrNull == true
        //BEAN0 val beans = listOf(Bean("bean-audit", "Synthetic Kenya"))
        //BEANS val beans = vec("bean-profile").getValue("valid").jsonArray.map { it.jsonObject }.filter(::valid).mapNotNull { readBean(it.getValue("bean")) }.distinctBy { it.id }.take(4)
        //WATER val water = vec("water-profile").getValue("validation").jsonArray.map { it.jsonObject }.filter(::valid).mapNotNull { readWaterProfile(it.getValue("profile")) }.distinctBy { it.id }.take(2)
        //GRIND val grinders = vec("grinder-calibration").getValue("instances").jsonArray.mapNotNull { readGrinderInstance(it) }.distinctBy { it.id }.take(2)
        //BEANANY assertTrue(beans.isNotEmpty())
        //WATER assertTrue(water.isNotEmpty())
        //GRIND assertTrue(grinders.isNotEmpty())
        // The export exactly as this version's Settings screen wrote it.
        val raw = EXPORT
        File(out, "coffee-recipes.json").writeText(raw)
        // The internal files exactly as this version's stores wrote them to filesDir.
        JournalStore(File(out, "journal.json")).write(listOf(e))
        //BEANANY BeanStore(File(out, "beans.json")).write(beans.map { BeanRecord(it.id, 1, it) } + BeanRecord("bean-deleted-audit", 2))
        //WATER WaterStore(File(out, "water-profiles.json")).write(water)
        //GRIND GrinderStore(File(out, "grinders.json")).write(grinders)
    }
}
'''

def has(tag, path):
    return subprocess.run(['git', 'cat-file', '-e', f'{tag}:{path}'], cwd=repo, stderr=subprocess.DEVNULL).returncode == 0

manifest = []
for tag in tags:
    w = pathlib.Path('/private/tmp/dial-tags') / tag
    out = out_root / tag
    subprocess.run(['git', 'worktree', 'add', '--detach', str(w), tag], cwd=repo, check=True, capture_output=True)
    try:
        (w / 'android/local.properties').write_text(sdk)
        d = 'android/app/src/main/java/app/coffeecalc/domain/'
        snap, beans, profile = has(tag, d + 'Snapshot.kt'), has(tag, d + 'Beans.kt'), has(tag, 'shared/test-vectors/bean-profile.json')
        water, grind = has(tag, d + 'WaterLab.kt'), has(tag, d + 'GrinderLab.kt')
        newexp = 'fun exportFile' in subprocess.check_output(['git', 'show', f'{tag}:{d}Recipes.kt'], cwd=repo, text=True)
        src = TEMPLATE.replace('OUTPUT', json.dumps(str(out)))
        for flag, on in [('SNAP', snap), ('BEAN0', beans and not profile), ('BEANS', profile), ('BEANANY', beans), ('WATER', water), ('GRIND', grind)]:
            src = src.replace(f'//{flag} ', '' if on else f'// off {flag}: ')
        if newexp:
            args = 'listOf(r), listOf(e), beans, null' + (', water' if water else '') + (', grinders' if grind else '')
            export = f'json.encodeToString(RecipeFile.serializer(), exportFile({args}))'
        else:
            export = 'json.encodeToString(RecipeFile.serializer(), RecipeFile(FILE_VERSION, listOf(r), sortJournal(listOf(e))' + (', beans' if beans else '') + '))'
        src = src.replace('EXPORT', export)
        (w / 'android/app/src/test/java/app/coffeecalc/LegacyAndroidAuditTest.kt').write_text(src)
        task = ':app:testPlayDebugUnitTest' if 'productFlavors' in subprocess.check_output(['git', 'show', f'{tag}:android/app/build.gradle.kts'], cwd=repo, text=True) else ':app:testDebugUnitTest'
        command = ['./gradlew', '--no-configuration-cache', task, '--tests', 'app.coffeecalc.LegacyAndroidAuditTest']
        result = subprocess.run(command, cwd=w / 'android', env=env, capture_output=True, text=True)
        out_root.mkdir(parents=True, exist_ok=True)
        (out_root / f'{tag}-generation.log').write_text(result.stdout + result.stderr)
        (out_root / f'{tag}-LegacyAndroidAuditTest.kt').write_text(src)
        print(tag, result.returncode, (result.stdout + result.stderr)[-300:], flush=True)
        files = sorted(p.name for p in out.iterdir()) if out.exists() else []
        manifest.append({'tag': tag, 'commit': subprocess.check_output(['git', 'rev-parse', tag + '^{commit}'], cwd=repo, text=True).strip(),
                         'command': f'cd /private/tmp/dial-tags/{tag}/android && ' + ' '.join(command), 'exit': result.returncode,
                         'files': {f: hashlib.sha256((out / f).read_bytes()).hexdigest() for f in files}})
    finally:
        subprocess.run(['git', 'worktree', 'remove', '--force', str(w)], cwd=repo, check=True)
(out_root / ('manifest-' + '_'.join(tags) + '.json')).write_text(json.dumps(manifest, indent=2) + '\n')
