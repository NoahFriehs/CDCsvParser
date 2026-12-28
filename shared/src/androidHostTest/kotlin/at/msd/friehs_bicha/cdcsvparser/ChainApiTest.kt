package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.sync.ChainApi
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.isValidAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The explorers' replies (shaped as recorded 2026-12-08) rendered as on-chain rows. */
class ChainApiTest {

    private val own = setOf("bc1qown1", "bc1qown2")

    @Test
    fun mempoolNetPerTransactionWithTheFeeInsideTheSend() {
        val page = """
            [
             {"txid":"t2","status":{"confirmed":true,"block_time":1709900000},"fee":200,
              "vin":[{"prevout":{"scriptpubkey_address":"bc1qown1","value":20000}}],
              "vout":[{"scriptpubkey_address":"bc1qother","value":4800},{"scriptpubkey_address":"bc1qown2","value":15000}]},
             {"txid":"t1","status":{"confirmed":true,"block_time":1709800000},
              "vin":[{"prevout":{"scriptpubkey_address":"bc1qexchange","value":50000}}],
              "vout":[{"scriptpubkey_address":"bc1qown1","value":20000},{"scriptpubkey_address":"bc1qexchange","value":29800}]},
             {"txid":"t0","status":{"confirmed":false},"vin":[],"vout":[{"scriptpubkey_address":"bc1qown1","value":1}]}
            ]
        """.trimIndent()
        val txs = ChainApi.mempoolTxs(page)!!
        assertEquals(2, txs.size)                     // the pending one waits
        val rows = ChainApi.renderUtxo(txs, own, "BTC", "Ledger")
        // 20000 in; then 20000 out of own1, 15000 back to own2: 5000 left (4800 sent + 200 fee).
        assertEquals("2024-03-08 12:13:20,out,BTC,0.00005,t2,Ledger send incl. fee", rows[0])
        assertEquals("2024-03-07 08:26:40,in,BTC,0.0002,t1,Ledger receive", rows[1])
        assertEquals("t2", ChainApi.idOf(rows[0]))
        assertEquals(3, ChainApi.mempoolTxCount("""{"chain_stats":{"tx_count":2},"mempool_stats":{"tx_count":1}}"""))
    }

    @Test
    fun blockchairTransactionsAndCounts() {
        val counts = ChainApi.blockchairCounts(
            """{"data":{"set":{},"addresses":{"qa":{"transaction_count":3},"qb":{"transaction_count":0}}}}""",
        )
        assertEquals(mapOf("qa" to 3, "qb" to 0), counts)
        val txs = ChainApi.blockchairTxs(
            """
            {"data":{"h1":{"transaction":{"hash":"h1","time":"2026-11-20 22:50:46","fee":225,"block_id":978217},
              "inputs":[{"recipient":"qz3k","value":2886079}],
              "outputs":[{"recipient":"qa","value":10238},{"recipient":"qr8g","value":2875616}]}}}
            """.trimIndent(),
        )!!
        assertEquals("2026-11-20 22:50:46,in,BCH,0.00010238,h1,Paper receive", ChainApi.renderUtxo(txs, setOf("qa"), "BCH", "Paper").single())
        assertEquals("qpm2qsznhks23z7629mms6s4cwef74vcwvy22gdx6a", ChainApi.bchKey("1BpEi6DfDAUFd7GtittLSdBeYJvcoaVggu"))
        assertEquals("qpm2qsznhks23z7629mms6s4cwef74vcwvy22gdx6a", ChainApi.bchKey("bitcoincash:qpm2qsznhks23z7629mms6s4cwef74vcwvy22gdx6a"))
    }

    @Test
    fun ethereumInternalTransfersAreRowsOfTheirOwn() {
        val me = "0x00000000000000000000000000000000000000aa"
        val internal = ChainApi.blockscoutRows(
            """
            {"message":"OK","result":[
             {"hash":"0x9","timeStamp":"1709800000","from":"0x00000000000000000000000000000000000000dd","to":"$me","value":"250000000000000000","isError":"0","traceId":"0_1","blockNumber":"100"},
             {"hash":"0x9","timeStamp":"1709800000","from":"0x00000000000000000000000000000000000000dd","to":"$me","value":"1","isError":"1","traceId":"0_2","blockNumber":"100"},
             {"hash":"0xa","timeStamp":"1709800000","from":"0x00000000000000000000000000000000000000dd","to":"0x00000000000000000000000000000000000000ee","value":"5","isError":"0","traceId":"0","blockNumber":"100"}
            ]}
            """.trimIndent(),
        )!!
        val rows = ChainApi.renderInternal(internal, me)
        // A failed trace moved nothing; another address's trace is not ours; the id never collides with the outer hash.
        assertEquals(listOf("2024-03-07 08:26:40,in,ETH,0.25,0x9:internal:0_1,internal"), rows)
        assertEquals("0x9:internal:0_1", ChainApi.idOf(rows.single()))
    }

    @Test
    fun ethereumInternalTransfersUnderTheExplorersOwnFieldName() {
        val me = "0x00000000000000000000000000000000000000aa"
        val internal = ChainApi.blockscoutRows(
            """
            {"message":"OK","result":[
             {"transactionHash":"0x9","index":"3","timeStamp":"1709800000","from":"0x00000000000000000000000000000000000000dd","to":"$me","value":"250000000000000000","isError":"0","blockNumber":"100"}
            ]}
            """.trimIndent(),
        )!!
        assertEquals(listOf("2024-03-07 08:26:40,in,ETH,0.25,0x9:internal:3,internal"), ChainApi.renderInternal(internal, me))
    }

    @Test
    fun ethereumNativeTokensGasAndFailedCalls() {
        val me = "0x00000000000000000000000000000000000000aa"
        val native = ChainApi.blockscoutRows(
            """
            {"message":"OK","result":[
             {"hash":"0x1","timeStamp":"1709800000","from":"0x00000000000000000000000000000000000000bb","to":"$me","value":"500000000000000000","gasUsed":"21000","gasPrice":"1000000000","isError":"0","blockNumber":"100"},
             {"hash":"0x2","timeStamp":"1709900000","from":"$me","to":"0x00000000000000000000000000000000000000cc","value":"100000000000000000","gasUsed":"21000","gasPrice":"1000000000","isError":"0","blockNumber":"101"},
             {"hash":"0x3","timeStamp":"1709950000","from":"$me","to":"0x00000000000000000000000000000000000000cc","value":"100000000000000000","gasUsed":"30000","gasPrice":"1000000000","isError":"1","blockNumber":"102"}
            ]}
            """.trimIndent(),
        )!!
        val rows = ChainApi.renderEth(native, me)
        assertEquals("2024-03-07 08:26:40,in,ETH,0.5,0x1,ethereum", rows[0])
        assertEquals("2024-03-08 12:13:20,out,ETH,0.100021,0x2,ethereum", rows[1])     // value + 21000 gwei gas
        assertEquals("2024-03-09 02:06:40,out,ETH,0.00003,0x3,failed call  gas", rows[2])  // only the gas
        val tokens = ChainApi.blockscoutRows(
            """
            {"message":"OK","result":[
             {"hash":"0x2","timeStamp":"1709900000","from":"0x00000000000000000000000000000000000000cc","to":"$me","value":"2500000","tokenSymbol":"USDC","tokenDecimal":"6","logIndex":"7","contractAddress":"0xA0b86991c6218b36c1d19d4a2e9eB0cE3606eB48"}
            ]}
            """.trimIndent(),
        )!!
        assertEquals("2024-03-08 12:13:20,in,USDC,2.5,0x2:USDC:7,token", ChainApi.renderTokens(tokens, me).single())
        val fake = ChainApi.blockscoutRows(
            """
            {"message":"OK","result":[
             {"hash":"0x4","timeStamp":"1709900000","from":"0x00000000000000000000000000000000000000cc","to":"$me","value":"1000000000","tokenSymbol":"USDT","tokenDecimal":"6","logIndex":"1","contractAddress":"0x1234567890abcdef1234567890abcdef12345678"},
             {"hash":"0x5","timeStamp":"1709900000","from":"0x00000000000000000000000000000000000000cc","to":"$me","value":"1","tokenSymbol":"USDT","tokenDecimal":"6","logIndex":"2"}
            ]}
            """.trimIndent(),
        )!!
        // A "USDT" from another contract never takes the real coin's price;
        // a row without a contract is not booked at all.
        assertEquals(listOf("2024-03-08 12:13:20,in,USDT@123456,1000,0x4:USDT:1,token"), ChainApi.renderTokens(fake, me))
        assertEquals(emptyList<Any>(), ChainApi.blockscoutRows("""{"message":"No transactions found","result":[]}"""))
        assertNull(ChainApi.blockscoutRows("""{"message":"NOTOK","result":"Invalid address format"}"""))
        assertTrue(ChainApi.HEADER.startsWith("chain_time,direction"))
    }

    /** The decimals come from the token's contract, and anybody can send a token. */
    @Test
    fun aTokenWithImpossibleDecimalsCostsOnlyItsOwnRow() {
        val me = "0x00000000000000000000000000000000000000aa"
        fun transfer(hash: String, decimals: String) =
            """{"hash":"$hash","timeStamp":"1709900000","from":"0x00000000000000000000000000000000000000cc","to":"$me","value":"1000","tokenSymbol":"SPAM","tokenDecimal":"$decimals","logIndex":"1","contractAddress":"0x1234567890abcdef1234567890abcdef12345678"}"""
        val rows = ChainApi.blockscoutRows(
            listOf(
                transfer("0x1", "2147483647"), transfer("0x2", "1000000"), transfer("0x3", "78"),
                transfer("0x4", "-1"), transfer("0x5", "77"), transfer("0x6", "3"), transfer("0x7", "0"),
            ).joinToString(",", """{"message":"OK","result":[""", "]}"),
        )!!
        assertEquals(listOf("0x5:SPAM:1", "0x6:SPAM:1", "0x7:SPAM:1"), ChainApi.renderTokens(rows, me).map(ChainApi::idOf))
    }

    @Test
    fun upperCaseBech32IsAcceptedAndStoredAsTheExplorerListsIt() {
        val lower = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
        assertEquals(lower, ChainApi.btcKey(" ${lower.uppercase()} "))
        assertEquals(lower, ChainApi.btcKey(lower))
        // Mixed case is no bech32 address: left as typed, so the check rejects it.
        assertEquals("bc1Qcr8", ChainApi.btcKey("bc1Qcr8"))
        assertEquals("1BoatSLRHtKNngkdXEeobR76b53LETtpyT", ChainApi.btcKey("1BoatSLRHtKNngkdXEeobR76b53LETtpyT"))
        assertTrue(isValidAddress(SyncStore.Kind.BTC, lower.uppercase()))
        assertFalse(isValidAddress(SyncStore.Kind.BTC, "bc1Q" + lower.drop(4)))
    }
}
