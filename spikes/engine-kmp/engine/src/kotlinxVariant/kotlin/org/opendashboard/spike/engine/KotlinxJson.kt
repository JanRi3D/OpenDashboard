@file:OptIn(ExperimentalJsExport::class)

package org.opendashboard.spike.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

// Compiled only with -PwithKotlinx=true: what would kotlinx.serialization's JSON reader add to the bundle,
// and how fast is it next to the hand-written reader?

@JsExport
fun jsonValueCountKotlinx(json: String): Int = count(Json.parseToJsonElement(json))

private fun count(e: JsonElement): Int = when (e) {
    is JsonObject -> 1 + e.values.sumOf { count(it) }
    is JsonArray -> 1 + e.sumOf { count(it) }
    else -> 1
}
