package at.msd.friehs_bicha.cdcsvparser.util

// The iOS app brings these; until then a touch fails loudly.

internal actual val platformFmt: PlatformFmt get() = throw NotImplementedError("No iOS formatter yet")

internal actual val platformFs: PlatformFs get() = throw NotImplementedError("No iOS file attributes yet")

internal actual val platformThreads: PlatformThreads get() = throw NotImplementedError("No iOS threads yet")

internal actual val imageCodec: ImageCodec get() = throw NotImplementedError("No iOS image codec yet")
