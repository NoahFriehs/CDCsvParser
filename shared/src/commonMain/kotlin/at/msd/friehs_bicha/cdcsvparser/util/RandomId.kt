package at.msd.friehs_bicha.cdcsvparser.util

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A new random id (a version 4 UUID) for an entry the user adds. */
@OptIn(ExperimentalUuidApi::class)
fun randomId(): String = Uuid.random().toString()
