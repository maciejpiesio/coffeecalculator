package app.coffeecalc

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

/** A vector case marked pending: true is skipped, unless DIAL_PENDING=1 runs it (to see which pending cases already pass). */
fun JsonObject.skipPending() = this["pending"]?.jsonPrimitive?.booleanOrNull == true && System.getenv("DIAL_PENDING") != "1"
