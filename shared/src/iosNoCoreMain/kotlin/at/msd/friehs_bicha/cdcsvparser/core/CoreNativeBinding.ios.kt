package at.msd.friehs_bicha.cdcsvparser.core

/** Stands in where the iOS code compiles without the Apple SDK; no app is ever built from it. */
internal actual val coreNative: CoreNative get() = throw NotImplementedError("The C++ core is only bound on a Mac")
