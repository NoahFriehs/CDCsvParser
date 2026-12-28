package at.msd.friehs_bicha.cdcsvparser.ui.platform

/** What the settings show on a PC only; [dataFolder] = where everything the app stores lies. */
class PcSettings(val dataFolder: String)

/** Set by the desktop app before its window opens; null = a phone, which has a sandbox, a language per app and screens to protect. */
var pcSettings: PcSettings? = null
