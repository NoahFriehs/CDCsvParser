package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.sync.ChainKeys
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Watch-only derivation against the published vectors (BIP32, BIP84, CashAddr spec). */
class ChainKeysTest {

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test
    fun ripemd160Vectors() {
        assertEquals("9c1185a5c5e9fc54612808977ee8f548b2258d31", hex(ChainKeys.Ripemd160.digest(ByteArray(0))))
        assertEquals("8eb208f7e05d987a9b044a8e98c6b087f15a0bfc", hex(ChainKeys.Ripemd160.digest("abc".toByteArray())))
        assertEquals(
            "12a053384a9c0c88e405a06c27dcf49ada62eb2b",
            hex(ChainKeys.Ripemd160.digest("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".toByteArray())),
        )
    }

    @Test
    fun bip84ZpubAddresses() {
        val account = ChainKeys.parseExtended(
            "zpub6rFR7y4Q2AijBEqTUquhVz398htDFrtymD9xYYfG1m4wAcvPhXNfE3EfH1r1ADqtfSdVCToUG868RvUUkgDKf31mGDtKsAYz2oz2AGutZYs",
        )
        assertEquals("bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu", ChainKeys.address(account, 0, 0))
        assertEquals("bc1qnjg0jd8228aq7egyzacy8cys3knf9xvrerkf9g", ChainKeys.address(account, 0, 1))
        assertEquals("bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el", ChainKeys.address(account, 1, 0))
    }

    @Test
    fun bip32PublicDerivationAndLegacyAddress() {
        // Test vector 1: the master key's address, and m/0H/1/2H -> m/0H/1/2H/2 by public derivation.
        val master = ChainKeys.parseExtended(
            "xpub661MyMwAqRbcFtXgS5sYJABqqG9YLmC4Q1Rdap9gSE8NqtwybGhePY2gZ29ESFjqJoCu1Rupje8YtGqsefD265TMg7usUDFdp6W1EGMcet8",
        )
        assertEquals("15mKKb2eos1hWa6tisdPwwDC1a5J1y9nma", ChainKeys.addressOf(master))
        val parent = ChainKeys.parseExtended(
            "xpub6D4BDPcP2GT577Vvch3R8wDkScZWzQzMMUm3PWbmWvVJrZwQY4VUNgqFJPMM3No2dFDFGTsxxpG5uJh7n7epu4trkrX7x7DogT5Uv6fcLW5",
        )
        val expected = ChainKeys.parseExtended(
            "xpub6FHa3pjLCk84BayeJxFW2SP4XRrFd1JYnxeLeU8EqN3vDfZmbqBqaGJAyiLjTAwm6ZLRQUMv1ZACTj37sR62cfN7fe5JnJ7dh8zL4fiyLHV",
        )
        val child = ChainKeys.child(parent, 2)
        assertArrayEquals(expected.publicKey, child.publicKey)
        assertArrayEquals(expected.chainCode, child.chainCode)
    }

    @Test
    fun cashAddrOfTheSpecsExample() {
        assertEquals("qpm2qsznhks23z7629mms6s4cwef74vcwvy22gdx6a", ChainKeys.legacyToCashAddr("1BpEi6DfDAUFd7GtittLSdBeYJvcoaVggu"))
    }

    @Test
    fun badKeysAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { ChainKeys.parseExtended("xpub123") }
        assertThrows(IllegalArgumentException::class.java) {
            ChainKeys.parseExtended(
                "zpub6rFR7y4Q2AijBEqTUquhVz398htDFrtymD9xYYfG1m4wAcvPhXNfE3EfH1r1ADqtfSdVCToUG868RvUUkgDKf31mGDtKsAYz2oz2AGutZYs",
                cashAddr = true,
            )
        }
    }
}
