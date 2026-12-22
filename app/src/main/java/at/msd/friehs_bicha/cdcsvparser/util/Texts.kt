package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

/**
 * A shared text for code that neither composes nor suspends and runs off the
 * main thread (widget content, notifications, builders on a worker): the
 * resource read blocks.
 */
fun blockingText(res: StringResource, vararg args: Any): String = runBlocking { getString(res, *args) }

/** The plural twin of [blockingText]. */
fun blockingPlural(res: PluralStringResource, quantity: Int, vararg args: Any): String =
    runBlocking { getPluralString(res, quantity, *args) }

private val POSITIONAL_ARG = Regex("""%(\d+)\$[ds]""")

/**
 * Fills a template read in composition (`stringResource(res)` without args)
 * later, outside it - the same positional `%N$s` / `%N$d` substitution the
 * resource library applies.
 */
fun String.fillArgs(vararg args: Any): String =
    POSITIONAL_ARG.replace(this) { args[it.groupValues[1].toInt() - 1].toString() }
