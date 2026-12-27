package at.msd.friehs_bicha.cdcsvparser.util

// The platform implementations behind the util seams.

internal expect val platformFmt: PlatformFmt

internal expect val platformFs: PlatformFs

internal expect val platformThreads: PlatformThreads

internal expect val imageCodec: ImageCodec

/** null = the platform has none yet: what needs it is not offered. */
internal expect val passwordCipher: PasswordCipher?
