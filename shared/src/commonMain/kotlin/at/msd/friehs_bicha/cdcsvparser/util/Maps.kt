package at.msd.friehs_bicha.cdcsvparser.util

/** A copy iterating in ascending key order (the common stand-in for a sorted map). */
fun <K : Comparable<K>, V> Map<K, V>.sortedByKey(): Map<K, V> =
    entries.sortedBy { it.key }.associateTo(LinkedHashMap(size)) { it.key to it.value }
