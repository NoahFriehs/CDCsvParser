package at.msd.friehs_bicha.cdcsvparser.ui.platform

import org.jetbrains.compose.resources.StringResource

/** What the settings show on a PC only; [dataFolder] = where everything the app stores lies, [notifies] = the system shows notifications for it. */
class PcSettings(val dataFolder: String, val notifies: Boolean = false)

/** Set by the desktop app before its window opens; null = a phone, which has a sandbox, a language per app and screens to protect. */
var pcSettings: PcSettings? = null

/** A text that says how to open something: a finger taps, a mouse clicks. */
fun tapText(phone: StringResource, pc: StringResource): StringResource = if (pcSettings == null) phone else pc
