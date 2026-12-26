package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The text of the plain value under [key] (a number as written); null when it is missing, null or not a plain value. */
fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
