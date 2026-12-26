package app.coffeecalc.domain

import kotlinx.serialization.Serializable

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
