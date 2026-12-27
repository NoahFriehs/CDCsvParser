package at.msd.friehs_bicha.cdcsvparser.util

internal actual val platformFmt: PlatformFmt = AndroidFmt

internal actual val platformFs: PlatformFs = AndroidFs

internal actual val platformThreads: PlatformThreads = AndroidThreads

internal actual val imageCodec: ImageCodec = AndroidImageCodec

internal actual val passwordCipher: PasswordCipher? = JcePasswordCipher
