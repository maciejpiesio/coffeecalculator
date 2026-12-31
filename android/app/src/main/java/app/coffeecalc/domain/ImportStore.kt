package app.coffeecalc.domain

import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream

@Serializable
data class ImportedData(val recipes: List<Recipe>, val journal: List<JournalEntry>, val beans: List<BeanRecord>,
    /** null: a commit staged before 1.15.0, which leaves the water profiles alone. */
    val water: List<WaterProfile>? = null,
    /** null: a commit staged before 1.16.0, which leaves the user's grinders alone. */
    val grinders: List<GrinderInstance>? = null,
    /** Local journal state for atomic replay/rollback, absent in pre-tombstone staged imports. */
    val journalRecords: List<JournalRecord>? = null)

/** One durable commit point for imports spanning preferences and two files; replay before reading any of them. */
class ImportStore(private val file: File) {
    private fun stage(data: ImportedData) {
        val temp = File(file.parentFile, "${file.name}.tmp")
        try {
            FileOutputStream(temp).use { out ->
                out.write(json.encodeToString(data).toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            check(temp.renameTo(file)) { "Import rename failed" }
        } finally { temp.delete() }
    }

    fun recover(apply: (ImportedData) -> Unit) {
        if (!file.exists()) return
        apply(json.decodeFromString<ImportedData>(file.readText()))
        check(file.delete()) { "Import cleanup failed" }
    }

    fun commit(before: ImportedData, after: ImportedData, apply: (ImportedData) -> Unit) {
        stage(after)
        try {
            apply(after)
        } catch (failure: Exception) {
            // Persist rollback before attempting it, so a failed rollback can finish after process death.
            stage(before)
            recover(apply)
            throw failure
        }
        check(file.delete()) { "Import cleanup failed" }
    }

    val pending get() = file.exists()
}
