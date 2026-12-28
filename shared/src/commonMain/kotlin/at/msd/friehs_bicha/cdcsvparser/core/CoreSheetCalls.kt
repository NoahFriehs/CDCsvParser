package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.app.ManualTxLine
import at.msd.friehs_bicha.cdcsvparser.app.MappingPreview
import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.launch

/**
 * The user-owned balance sheet (liabilities): user-maintained
 * entries whose current balance the CORE computes (closed-form
 * amortization) and which the CORE persists in its own save
 * (the additive v5 section - the app has no separate store for
 * it). The serde line is the contract (see the core's
 * BalanceSheet.h); [LiabilityLine] builds and parses it on the
 * JVM. The core triggers its own (atomic) save on a mutation
 * when a save dir is known, so an entry survives the next cold
 * start without any extra save here. Runs on the cpp-core
 * thread; a rejected line is reported as false (the sheet stays
 * untouched).
 */
// The sheet calls load the stored core first when it is not live yet
// (a launch that showed the persisted snapshot only): otherwise the
// core has no sheet and every edit is refused.
fun CoreService.Companion.sheetUpsert(line: String): Boolean = onCoreThread {
    if (!isCoreInitialized) return@onCoreThread false
    instance.ensureLiveCore()
    codec.sheetSet(line).also {
        if (it) {
            instance.storeFirstEntry()
            instance.backUpSoon()
            afterSheetChange(line.substringBefore(';'))
        }
    }
}

/**
 * The sheet kinds a posted figure (tile, chart line, widget) reads: bank
 * balances, loans, assets, flow marks and own accounts. The one place that
 * knows them: a screen only writes its entry.
 */
private val POSTED_KINDS = setOf("BK", "L", "A", "FL", "OA", "DP")

/** The two-letter kinds that begin with a one-letter posted kind. */
private val UNPOSTED_LONG_KINDS = setOf("AL", "AK")

/** The kind of a delete key (kind + id) when a posted figure reads it. */
private fun postedKindOf(kindId: String): String? =
    if (kindId.take(2) in UNPOSTED_LONG_KINDS) null else POSTED_KINDS.firstOrNull { kindId.startsWith(it) }

private val repostQueued = atomic(false)

/** Queues one post for the writes that land before it runs. */
private fun CoreService.Companion.afterSheetChange(kind: String?) {
    if (kind !in POSTED_KINDS || !repostQueued.compareAndSet(false, true)) return
    submitToCore {
        repostQueued.value = false
        repost()
    }
}

/** [sheetUpsert] into the core an import just built: no stored state is loaded over it. */
internal fun CoreService.Companion.sheetUpsertBuilt(line: String): Boolean = onCoreThread { codec.sheetSet(line) }

/** Deletes an entry and notes that: an older copy does not offer it again. */
private fun CoreService.Companion.deleteAndNote(kindId: String): Boolean {
    val entry = EntryMerge.entryOf(codec.query("SHEETOF").orEmpty(), kindId)
    return codec.sheetDelete(kindId).also { if (it && entry != null) noteUnwanted(entry) }
}

internal fun CoreService.Companion.noteUnwanted(entry: EntryMerge.Entry) {
    codec.query("SHEETNOT;${nowMs()};${EntryMerge.noteOf(entry)}")
}

fun CoreService.Companion.sheetDeleteEntry(kindId: String): Boolean = onCoreThread {
    if (!isCoreInitialized) return@onCoreThread false
    instance.ensureLiveCore()
    deleteAndNote(kindId).also {
        if (it) {
            instance.backUpSoon()
            afterSheetChange(postedKindOf(kindId))
        }
    }
}

fun CoreService.Companion.sheetLines(kind: String): List<String> = onCoreThread {
    if (!isCoreInitialized) return@onCoreThread emptyList()
    instance.ensureLiveCore()
    codec.sheetList(kind) ?: emptyList()
}

/** The manual transaction lines (the stored core is loaded first when not live). */
fun CoreService.Companion.manualLines(): List<String> = onCoreThread {
    if (!isCoreInitialized) return@onCoreThread emptyList()
    instance.ensureLiveCore()
    codec.sheetList(ManualTxLine.KIND) ?: emptyList()
}

/**
 * Adds or replaces a manual transaction ([ManualTxLine]). The core
 * re-mirrors the entry into its ledger, so the whole model is
 * stored and re-posted afterwards like after an import. false = the
 * core rejected the line (nothing changed).
 */
fun CoreService.Companion.manualUpsert(line: String): Boolean = onCoreThread {
    if (!isCoreInitialized) return@onCoreThread false
    instance.ensureLiveCore()
    codec.sheetSet(line).also { if (it) instance.afterManualChange() }
}

/** Deletes the manual transaction [id]; see [manualUpsert]. */
fun CoreService.Companion.manualDelete(id: String): Boolean = onCoreThread {
    if (!isCoreInitialized) return@onCoreThread false
    instance.ensureLiveCore()
    deleteAndNote(ManualTxLine.KIND + id).also { if (it) instance.afterManualChange() }
}

/**
 * The net-worth snapshot line(s) of the core's balance sheet (the
 * read-only contract the net-worth screen shows; [NetWorthSnapshot]
 * parses the NW line on the JVM). The values are CORE-computed -
 * the core's own current EUR wallet value (the internal EUR cash
 * buffer INCLUDED), the declared asset sum and the current
 * liability balances - so the display cannot drift from the core.
 * Runs on the cpp-core thread; EMPTY when no live core (the
 * not-ready window, the screen hides its card then).
 */
fun CoreService.Companion.netWorthSnapshot(): List<String> = onCoreThread {
    if (!isCoreInitialized) return@onCoreThread emptyList()
    codec.sheetSnapshot() ?: emptyList()
}

/** [lines] read through [profile] as the core would import them; null = the core rejected the profile. */
fun CoreService.Companion.mappingPreview(lines: List<String>, profile: MappingProfile): MappingPreview? = onCoreThread {
    if (!isCoreInitialized) return@onCoreThread null
    MappingPreview.parse(codec.previewMapped(lines, profile.toLine()).orEmpty())
}

/** The core's built-in mapping profiles. */
fun CoreService.Companion.builtinProfiles(): List<MappingProfile> = onCoreThread {
    if (!isCoreInitialized) return@onCoreThread emptyList()
    codec.mappedBuiltins()?.mapNotNull { MappingProfile.fromLine(it) }.orEmpty()
}

/** The user's saved mapping profiles (the core's sheet). */
fun CoreService.Companion.userProfiles(): List<MappingProfile> =
    if (isCoreInitialized) sheetLines("MP").mapNotNull { MappingProfile.fromLine(it) } else emptyList()

/** Deletes the saved mapping profile [id]; the files imported with it keep reading through it. */
fun CoreService.Companion.deleteProfile(id: String): Boolean = onCoreThread {
    if (!isCoreInitialized) return@onCoreThread false
    instance.ensureLiveCore()
    MappedImport.keepForModelFiles(id)
    deleteAndNote("MP$id").also { if (it) instance.backUpSoon() }
}
