package at.msd.friehs_bicha.cdcsvparser.util

import javax.crypto.SecretKey

/** The device-bound cloud key; null = no key right now. */
interface DeviceKeys {
    /** For writing: made on first use. */
    fun getOrCreateKeystoreKey(): SecretKey?

    /** For reading: never makes one. */
    fun existingKeystoreKey(): SecretKey?
}
