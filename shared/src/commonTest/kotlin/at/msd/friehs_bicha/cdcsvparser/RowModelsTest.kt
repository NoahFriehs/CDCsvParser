package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.given_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.to_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transaction_type_credit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transaction_type_debit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_coin_swap
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_deposit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_purchase
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_sale
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_viban_exchange
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_savings_plan
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_security_buy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_security_sell
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_tax_withheld
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionData
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityFilter
import at.msd.friehs_bicha.cdcsvparser.ui.display.ProfitTrend
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionIcon
import at.msd.friehs_bicha.cdcsvparser.ui.display.UNKNOWN_VALUE
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletSortKey
import at.msd.friehs_bicha.cdcsvparser.ui.display.avatarLabel
import at.msd.friehs_bicha.cdcsvparser.ui.display.cashOnExchange
import at.msd.friehs_bicha.cdcsvparser.ui.display.donutSlices
import at.msd.friehs_bicha.cdcsvparser.ui.display.formatTransactionDate
import at.msd.friehs_bicha.cdcsvparser.ui.display.partSummaries
import at.msd.friehs_bicha.cdcsvparser.ui.display.positionShares
import at.msd.friehs_bicha.cdcsvparser.ui.display.sliceName
import at.msd.friehs_bicha.cdcsvparser.ui.display.priceRows
import at.msd.friehs_bicha.cdcsvparser.ui.display.rowKindLabel
import at.msd.friehs_bicha.cdcsvparser.ui.display.shownTransactionHash
import at.msd.friehs_bicha.cdcsvparser.ui.display.sortWalletRows
import at.msd.friehs_bicha.cdcsvparser.ui.display.toSideLabel
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionIcon
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionLabel
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionRows
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletRow
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDateTime

class RowModelsTest {

    @BeforeTest
    fun setUp() {
        // AssetValue is a process-wide singleton: reset the price state
        // and substitute a fake static baseline (the JVM cannot reach
        // the JNI canon; the rows must price at zero, not at a table).
        AssetValue.clearPriceCache()
        AssetValue.getInstance().staticLookup = { 0.0 }
        AssetValue.getInstance().recentCloseLookup = { null }
        AssetValue.getInstance().isConnected = true
        AssetValue.getInstance().isRunning = true
    }

    private fun tx(
        desc: String,
        amount: Double,
        currency: String,
        native: Double = amount,
        type: TransactionType = TransactionType.crypto_deposit,
    ): Transaction =
        Transaction(
            transactionId = 1,
            description = desc,
            walletId = 0,
            date = LocalDateTime(2022, 7, 20, 18, 19, 24),
            currencyType = currency,
            amount = amount,
            nativeAmount = native,
            amountBonus = 0.0,
            transactionType = type,
        )

    private fun cardWallet(name: String, amount: Double, txCount: Int, spent: Double = amount): Wallet {
        val card = Wallet(0, "EUR", amount, moneySpent = spent, isCard = true, typeString = name)
        repeat(txCount) { card.transactions.add(tx("t$it", 1.0, "EUR")) }
        return card
    }

    @Test
    fun transactionRowFormatsAllFields() {
        val row = transactionRow(tx("Card Cashback", 0.25, "EUR"))
        assertEquals("Card Cashback", row.description)
        assertTrue(row.assetAmount.contains("0.25"))
        assertTrue(row.date.length > 0)
    }

    @Test
    fun batchRowsMatchSingleRows() {
        val txs = listOf(tx("Card Cashback", 0.25, "EUR"), tx("CRO Stake", -993.0, "CRO", native = 350.07))
        assertEquals(txs.map { transactionRow(it) }, transactionRows(txs))
    }

    @Test
    fun eurAmountTakesTheSignOfTheTokenAmount() {
        // The export's EUR column is unsigned: a stake of 993 CRO reads
        // "-350.07 €" next to "-993 CRO", an inflow stays positive.
        val out = transactionRow(tx("CRO Stake", -993.0, "CRO", native = 350.07))
        assertEquals(-350.07, out.nativeSigned, 1e-9)
        assertTrue(out.nativeAmount.startsWith("-350"))
        val inflow = transactionRow(tx("Reward", 2.0, "CRO", native = 0.7))
        assertEquals(0.7, inflow.nativeSigned, 1e-9)
        // Below a cent: a neutral zero, never "-0 €".
        val dust = transactionRow(tx("Balance Conversion", -0.01323, "LUNA", native = 0.0001))
        assertEquals(0.0, dust.nativeSigned, 0.0)
        assertEquals("0.00 €", dust.nativeAmount)
        // No token amount: the EUR value keeps its own sign.
        assertEquals(-5.0, transactionRow(tx("Fee", 0.0, "EUR", native = -5.0)).nativeSigned, 1e-9)
    }

    @Test
    fun securityAndSaleRowsGetTheirOwnLabel() {
        val type = TransactionType.crypto_purchase
        assertEquals(Res.string.tx_kind_savings_plan, transactionLabel(type, "IE00B4L5Y983", 0.5, "Savings plan execution IE00B4L5Y983 X, quantity: 0.5"))
        assertEquals(Res.string.tx_kind_savings_plan, transactionLabel(type, "IE00B4L5Y983", 0.5, "Sparplanausführung IE00B4L5Y983 X, Menge: 0.5"))
        assertEquals(Res.string.tx_kind_security_buy, transactionLabel(type, "IE00B4L5Y983", 1.0, "Buy trade IE00B4L5Y983 X, quantity: 1"))
        assertEquals(Res.string.tx_kind_security_sell, transactionLabel(type, "IE00B4L5Y983", -1.0, "Sell trade"))
        assertEquals(Res.string.tx_kind_crypto_sale, transactionLabel(type, "BTC", -0.1, ""))
        assertEquals(Res.string.tx_kind_crypto_purchase, transactionLabel(type, "BTC", 0.1, ""))
    }

    @Test
    fun aFundsTaxRowShowsTheTaxAndNoUnits() {
        // As the core posts it: the app's own reading of the row is part of the check.
        fun row(hash: String) = Transaction.fromData(
            TransactionData().apply {
                transactionId = 7
                description = "flatex Thesaurierung AMUNDI PRIME IE00B4L5Y983"
                date = LocalDateTime(2026, 7, 18, 0, 0)
                currencyType = "IE00B4L5Y983"
                transactionType = TransactionType.STRING
                transHash = hash
                notes = "EUR | KESt: 68.75"
                source = "flatex"
            },
        )
        val shown = transactionRow(row("flx:tax:5000000001"))
        assertEquals(-68.75, shown.nativeSigned)
        assertTrue(shown.isCash && !shown.needsPrice)
        assertEquals(0.0, shown.tokenSigned)
        assertEquals(Res.string.tx_kind_tax_withheld, shown.kindLabel)
        assertEquals("5000000001", shownTransactionHash("flx:tax:5000000001"))
        // The same notes on another row are no tax row.
        assertEquals(0.0, row("bpa:1").fundTax)
    }

    @Test
    fun aRowWithoutAnEurValueShowsADashNotZero() {
        // A coin deposit without an EUR column: the value is unknown.
        val deposit = transactionRow(tx("Deposit", 0.1, "ETH", native = 0.0))
        assertEquals(UNKNOWN_VALUE, deposit.nativeAmount)
        assertEquals(0.0, deposit.nativeSigned, 0.0)
        // A EUR row is its own value, whatever the EUR column says.
        val cash = transactionRow(tx("Withdrawal", -50.0, "EUR", native = 0.0))
        assertEquals(-50.0, cash.nativeSigned, 1e-9)
        assertTrue(cash.nativeAmount.startsWith("-50"))
    }

    @Test
    fun aDepositIsPricedAtItsDayClose() {
        val row = transactionRow(tx("Deposit", 0.1, "ETH", native = 0.0))
        assertTrue(row.needsPrice)
        assertFalse(row.isCash)
        val day = row.day!!.toEpochDays()
        val history = mapOf("ETH" to listOf(day - 1 to 1000.0, day to 2000.0))
        val priced = priceRows(listOf(row), history, historyLoading = false, todayPrices = emptyMap()).single()
        assertEquals("200.00 €", priced.nativeAmount)
        assertEquals(200.0, priced.nativeSigned, 1e-9)
    }

    @Test
    fun aDepositBeforeTheHistoryIsEstimated() {
        val row = transactionRow(tx("Deposit", 0.1, "ETH", native = 0.0))
        val day = row.day!!.toEpochDays()
        val history = mapOf("ETH" to listOf(day + 10 to 3000.0))
        val priced = priceRows(listOf(row), history, historyLoading = false, todayPrices = emptyMap()).single()
        assertEquals("≈ 300.00 €", priced.nativeAmount)
        // A withdrawal keeps its outflow sign.
        val out = transactionRow(tx("Withdrawal", -0.1, "ETH", native = 0.0))
        assertEquals(-300.0, priceRows(listOf(out), history, false, emptyMap()).single().nativeSigned, 1e-9)
    }

    @Test
    fun aDepositStaysUnknownWhileTheHistoryLoads() {
        val row = transactionRow(tx("Deposit", 0.1, "ETH", native = 0.0))
        val pending = priceRows(listOf(row), emptyMap(), historyLoading = true, todayPrices = mapOf("ETH" to 3000.0))
        assertEquals(UNKNOWN_VALUE, pending.single().nativeAmount)
        // Once the pass is done without closes, today's price stands in (estimated).
        val done = priceRows(listOf(row), emptyMap(), historyLoading = false, todayPrices = mapOf("ETH" to 3000.0))
        assertEquals("≈ 300.00 €", done.single().nativeAmount)
        // Without any price it stays "–".
        assertEquals(UNKNOWN_VALUE, priceRows(listOf(row), emptyMap(), false, emptyMap()).single().nativeAmount)
    }

    @Test
    fun exportValuedAndCashRowsAreNotRepriced() {
        val bought = transactionRow(tx("Buy", 0.1, "ETH", native = 150.0))
        val cash = transactionRow(tx("Withdrawal", -50.0, "EUR", native = 0.0))
        assertFalse(bought.needsPrice)
        assertTrue(cash.isCash)
        assertFalse(cash.needsPrice)
        val history = mapOf("ETH" to listOf(bought.day!!.toEpochDays() to 9999.0))
        assertEquals(listOf(bought, cash), priceRows(listOf(bought, cash), history, false, emptyMap()))
    }

    @Test
    fun aRowWithoutAKindReadsByItsDirectionButACardRowByItsMerchant() {
        val str = TransactionType.STRING
        assertEquals(Res.string.transaction_type_debit, rowKindLabel(str, "EUR", -50.0, "Persist Wallet", isCard = false))
        assertEquals(Res.string.transaction_type_credit, rowKindLabel(str, "ETH", 0.1, "", isCard = false))
        assertNull(rowKindLabel(str, "EUR", -12.0, "Bakery", isCard = true))
        assertEquals(Res.string.tx_kind_crypto_deposit, rowKindLabel(TransactionType.crypto_deposit, "ETH", 0.1, "", isCard = false))
    }

    private fun swapRow(currency: String, amount: Double, toCurrency: String, toAmount: Double, type: TransactionType, isCard: Boolean = false) =
        Transaction(
            transactionId = 1,
            description = "Bitpanda swap",
            walletId = 0,
            date = LocalDateTime(2026, 10, 16, 15, 9, 10),
            currencyType = currency,
            amount = amount,
            nativeAmount = 0.0,
            transactionType = type,
            toCurrency = toCurrency,
            toAmount = toAmount,
            isCard = isCard,
        )

    @Test
    fun aCoinSwapReadsAsASwapAndNamesTheCoinGiven() {
        val swap = swapRow("VSN", 0.26, "XFI", 0.38, TransactionType.STRING)
        assertEquals("XFI", swap.swappedFrom)
        assertEquals(Res.string.tx_kind_coin_swap, transactionRow(swap).kindLabel)
        // Found by either coin, in the search and in the asset filter.
        assertTrue(ActivityFilter(query = "xfi").matches(transactionRow(swap)))
        assertTrue(ActivityFilter(assets = setOf("XFI")).matches(transactionRow(swap)))
        assertTrue(ActivityFilter(assets = setOf("VSN")).matches(transactionRow(swap)))
        assertFalse(ActivityFilter(query = "hippo").matches(transactionRow(swap)))
    }

    @Test
    fun aCoinBoughtFromCashIsFoundByTheAssetFilter() {
        val buy = transactionRow(swapRow("EUR", -99.0, "CRO", 282.0, TransactionType.viban_purchase))
        assertTrue(ActivityFilter(assets = setOf("CRO")).matches(buy))
        assertTrue(ActivityFilter(assets = setOf("EUR")).matches(buy))
        assertTrue(ActivityFilter(query = "cro").matches(buy))
        // Offered too: it may be the only way the coin was ever bought.
        assertEquals(listOf("EUR", "CRO"), ActivityFilter.options(listOf(buy)).assets)
        assertEquals("", transactionRow(swapRow("BTC", -0.1, "EUR", 500.0, TransactionType.crypto_purchase)).bought)
    }

    @Test
    fun aRowWithoutTwoCoinsIsNoSwap() {
        val str = TransactionType.STRING
        assertEquals("", swapRow("BTC", 0.1, "EUR", 500.0, TransactionType.crypto_purchase).swappedFrom)
        assertEquals("", swapRow("EUR", -99.0, "CRO", 282.0, TransactionType.viban_purchase).swappedFrom)
        assertEquals("", swapRow("ETH", 0.1, "", 0.0, str).swappedFrom)
        assertEquals("", swapRow("ETH", 0.1, "EUR", 5.0, str).swappedFrom)
        assertEquals("", swapRow("ETH", 0.1, "BTC", 0.01, str, isCard = true).swappedFrom)
    }

    @Test
    fun theToSideIsWhatWasGivenUnlessTheRowsOwnAmountLeft() {
        // A purchase or a swap: the row's coin arrived, the to-side paid for it.
        assertEquals(Res.string.given_amount, toSideLabel(0.26))
        // A sale, or cash turned into a coin: the row's amount left, the to-side came in.
        assertEquals(Res.string.to_amount, toSideLabel(-0.1))
    }

    @Test
    fun theCashSideOfATradeReadsAsTheTrade() {
        val type = TransactionType.crypto_purchase
        assertEquals(Res.string.tx_kind_crypto_purchase, transactionLabel(type, "EUR", -50.0, ""))
        assertEquals(Res.string.tx_kind_crypto_sale, transactionLabel(type, "EUR", 50.0, ""))
    }

    private fun bankRow(id: Int, currency: String, amount: Double, native: Double, notes: String): Transaction {
        val data = TransactionData()
        data.transactionId = id
        data.currencyType = currency
        data.amount = amount
        data.nativeAmount = native
        data.notes = notes
        data.source = "bank"
        return Transaction.fromData(data, isCard = true)
    }

    @Test
    fun aBankAccountCountsItsForeignRowsInEur() {
        val rows = listOf(
            bankRow(1, "EUR", 100.0, 100.0, "EUR"),
            bankRow(2, "USD", -20.0, -18.0, "EUR (USD -20)"),
            bankRow(3, "USD", -7.0, -7.0, "USD"),
        )
        val account = Wallet(0, "EUR", 73.0, isCard = true, typeString = "Girokonto")
        account.transactions.addAll(rows)
        val row = walletRow(account)
        assertEquals(82.0, row.assetValue, 1e-9)
        assertEquals(82.0, row.amountValue, 1e-9)
        // The converted row shows EUR; one without a rate no made-up EUR value.
        assertEquals(-18.0, transactionRow(rows[1]).nativeSigned, 1e-9)
        assertEquals("\u2013", transactionRow(rows[2]).nativeAmount)
        assertFalse(transactionRow(rows[2]).needsPrice)
    }

    /** The bank's own text often names nobody ("George-Transfer"): who got the money comes first. */
    @Test
    fun aBankRowNamesItsPartner() {
        fun shown(text: String, party: String, source: String = "bank"): String {
            val data = TransactionData()
            data.currencyType = "EUR"
            data.amount = -20.0
            data.description = text
            data.party = party
            data.source = source
            return transactionRow(Transaction.fromData(data, isCard = true)).description
        }
        assertEquals("Erika Muster \u00b7 George-Transfer", shown("George-Transfer", "iban=AT000000000000000011|name=Erika Muster"))
        assertEquals("Muster%Co; KG \u00b7 Miete", shown("Miete", "name=Muster%25Co%3B KG|iban=AT000000000000000011"))
        // Named already, no partner, or no bank row: the text as it is.
        assertEquals("\u00dcberweisung ERIKA  MUSTER", shown("\u00dcberweisung ERIKA  MUSTER", "name=Erika Muster"))
        assertEquals("Erika Muster", shown("Erika Muster", "name=Erika Muster"))
        assertEquals("Kontof\u00fchrung", shown("Kontof\u00fchrung", "account=AT000000000000000099"))
        assertEquals("Billa", shown("Billa", "name=Erika Muster", source = "card"))
    }

    /** The statement starts later than the account: its rows add up to less than the balance the user entered. */
    @Test
    fun aBankAccountShowsTheBalanceOfTheNetWorth() {
        val account = Wallet(0, "Girokonto", 73.0, isCard = true, bankBalanceEur = 5073.0)
        account.transactions.add(bankRow(1, "EUR", 73.0, 73.0, "EUR"))
        val row = walletRow(account)
        assertEquals(5073.0, row.assetValue, 1e-9)
        assertEquals(5073.0, row.amountValue, 1e-9)
        assertEquals(5073.0, partSummaries(listOf(row)).single().valueEur, 1e-9)
        // An overdrawn one stays a debt.
        val overdrawn = Wallet(0, "Girokonto", 73.0, isCard = true, bankBalanceEur = -20.0)
        overdrawn.transactions.add(bankRow(2, "EUR", 73.0, 73.0, "EUR"))
        assertEquals(-20.0, walletRow(overdrawn).assetValue, 1e-9)
    }

    @Test
    fun cardWalletRowUsesFiatValue() {
        val row = walletRow(cardWallet("CASHBACK", 100.0, 1))
        assertEquals("CASHBACK", row.name)
        assertEquals(100.0, row.assetValue, 0.0001)
        assertEquals(1, row.transactionCount)
    }

    @Test
    fun cashOnExchangeIsThePlainEurWalletAndNeverNegative() {
        val eur = Wallet(0, "EUR", 123.45, 0.0, 0.0)
        val btc = Wallet(0, "BTC", 1.0, 0.0, 0.0)
        assertEquals(123.45, cashOnExchange(listOf(eur, btc, cardWallet("CASHBACK", 50.0, 0))).eur, 1e-9)
        val overdrawn = Wallet(0, "EUR", -50.0, 0.0, 0.0)
        assertEquals(0.0, cashOnExchange(listOf(overdrawn)).eur, 0.0)
        assertEquals(0.0, cashOnExchange(listOf(btc)).eur, 0.0)
    }

    @Test
    fun walletRowEurValueHasAtMostTwoDecimals() {
        // Like the cards: grouped cents, never "1011.59294 €".
        val row = walletRow(cardWallet("CASHBACK", 1011.59294, 0))
        assertEquals(1011.59294, row.assetValue, 1e-9)
        assertTrue(row.assetValueText.matches(Regex("1[.,]011[.,]59 €")), row.assetValueText)
    }

    @Test
    fun fiatWalletRowsCarryNoPercent() {
        assertNull(walletRow(Wallet(0, "EUR", -200.0, 100.0, 0.0)).percentText)
        // No price known (no cache in a JVM run): the value is unknown, not
        // a total loss - no profit, no percent.
        val unpriced = walletRow(Wallet(0, "BTC", 1.0, 100.0, 50.0))
        assertTrue(unpriced.unpriced)
        assertNull(unpriced.pnlEur)
        assertNull(unpriced.percentText)
    }

    @Test
    fun aSoldOutPositionShowsItsResultAgainstWhatItsBuysCost() {
        // Bought for 200, sold for 198.17: 0 held, 1.83 net cost left.
        val xau = Wallet(0, "XAU", 0.0, moneySpent = 1.83)
        xau.transactions.add(tx("buy", 2.0, "XAU", 200.0, TransactionType.crypto_purchase))
        xau.transactions.add(tx("sell", -2.0, "XAU", -198.17, TransactionType.crypto_purchase))
        val row = walletRow(xau)
        assertEquals(-1.83, row.pnlEur!!, 1e-9)
        assertTrue(row.percentText!!.matches(Regex("-0[.,]92 ?%")), row.percentText)
        // A closed position with no known buy (only moved in) gets no percent.
        assertNull(walletRow(Wallet(0, "XAU", 0.0, moneySpent = 1.83)).percentText)
    }

    @Test
    fun aTransferredCoinCountsAtItsArrivalValueNotAsProfit() {
        AssetValue.getInstance().staticLookup = { 1500.0 }
        // 0.1 ETH deposited (no cost in the export), priced 150 EUR on arrival.
        val row = walletRow(Wallet(0, "ETH", 0.1, moneySpent = 0.0), TransferCost.Cost(150.0))
        assertEquals(150.0, row.costEur, 1e-9)
        assertEquals(0.0, row.pnlEur!!, 1e-9)
        assertFalse(row.costUnknown)
        // Without the movement priced the coins would read as pure profit.
        assertEquals(150.0, walletRow(Wallet(0, "ETH", 0.1, moneySpent = 0.0)).pnlEur!!, 1e-9)
    }

    @Test
    fun aLoadingHistoryLeavesCostAndProfitUnknown() {
        AssetValue.getInstance().staticLookup = { 1500.0 }
        val row = walletRow(Wallet(0, "ETH", 0.1, moneySpent = 20.0), TransferCost.Cost(0.0, pending = true))
        assertTrue(row.costUnknown)
        assertNull(row.pnlEur)
        assertNull(row.percentText)
        val summary = partSummaries(listOf(row)).single()
        assertTrue(summary.costUnknown)
        assertNull(summary.pnlEur)
    }

    @Test
    fun anEstimatedMovementKeepsTheFiguresMarkedApproximate() {
        AssetValue.getInstance().staticLookup = { 1500.0 }
        val row = walletRow(Wallet(0, "ETH", 0.1, moneySpent = 0.0), TransferCost.Cost(120.0, estimated = 1))
        assertTrue(row.costEstimated)
        assertEquals(30.0, row.pnlEur!!, 1e-9)
        assertTrue(partSummaries(listOf(row)).single().costEstimated)
    }

    @Test
    fun walletRowFlagsOnlyPlainEurWalletsAsFiatBuffer() {
        // The internal fiat buffer is a plain (non-card) EUR wallet; card
        // wallets are fiat-denominated but never the buffer.
        assertTrue(
            walletRow(Wallet(0, "EUR", 12453.14, 0.0, 0.0))
                .isFiatBuffer)
        assertEquals(false, walletRow(cardWallet("CASHBACK", 100.0, 1)).isFiatBuffer)
        assertEquals(
            false,
            walletRow(Wallet(0, "BTC", 1.0, 0.0, 0.0)).isFiatBuffer)
    }

    @Test
    fun donutSlicesExcludeOutsideZeroAndFiatBuffer() {
        fun row(name: String, value: Double, isFiatBuffer: Boolean = false, isOutside: Boolean = false) =
            WalletRow(
                walletId = 0, name = name, currencyType = name, isFiatBuffer = isFiatBuffer,
                amountText = "", assetValueText = "", percentText = "",
                trend = ProfitTrend.NEUTRAL, transactionCount = 0,
                amountValue = 0.0, assetValue = value, percentProfit = 0.0, isOutside = isOutside)
        val sliced = donutSlices(listOf(
            row("EUR", 12453.14, isFiatBuffer = true),
            row("CASHBACK", 100.0),
            row("BTC", 0.0),
            row("BANK", 500.0, isOutside = true),
        ))
        assertEquals(listOf("CASHBACK"), sliced.map { it.name })
    }

    @Test
    fun profitTrendBoundaries() {
        // Card wallet value == its amount (100 EUR); percent = 100/spent*100.
        val positive = walletRow(cardWallet("A", 100.0, 0, spent = 50.0))
        val neutralWallet = cardWallet("B", 100.0, 0, spent = 100.0)
        val negativeWallet = cardWallet("C", 100.0, 0, spent = 200.0)
        assertEquals(ProfitTrend.POSITIVE, positive.trend)
        assertEquals(ProfitTrend.NEUTRAL, walletRow(neutralWallet).trend)
        assertEquals(ProfitTrend.NEGATIVE, walletRow(negativeWallet).trend)
    }

    @Test
    fun cryptoWalletRowFallsBackToZeroWithoutPrices() {
        // No native price cache in JVM tests -> price 0 -> asset value 0.
        val w = Wallet(1, "BTC", 2.0)
        val row = walletRow(w)
        assertEquals("BTC", row.name)
        assertEquals(0.0, row.assetValue, 0.0001)
    }

    @Test
    fun transactionIconMapsFamilies() {
        assertEquals(TransactionIcon.CREDIT, transactionIcon("crypto_deposit"))
        assertEquals(TransactionIcon.CREDIT, transactionIcon("crypto_airdrop_credited"))
        assertEquals(TransactionIcon.PURCHASE, transactionIcon("crypto_purchase"))
        assertEquals(TransactionIcon.DEBIT, transactionIcon("crypto_withdrawal"))
        assertEquals(TransactionIcon.DEBIT, transactionIcon("crypto_wallet_swap_debited"))
        assertEquals(TransactionIcon.OTHER, transactionIcon("STRING"))
        assertEquals(TransactionIcon.OTHER, transactionIcon(null))
    }

    @Test
    fun sortWalletRowsAmountKeySortsByEurValue() {
        // 1 BTC worth of EUR vs. a million SHIB worth of cents: the two sort
        // keys must disagree, in line with the UI labels "amount €" and
        // "amount Asset".
        val btc = WalletRow(
            walletId = 1, name = "BTC", currencyType = "BTC", isFiatBuffer = false,
            amountText = "1 BTC", assetValueText = "100.00 €", percentText = "+10 %",
            trend = ProfitTrend.POSITIVE, transactionCount = 5,
            amountValue = 1.0, assetValue = 100.0, percentProfit = 10.0, isOutside = false)
        val shib = WalletRow(
            walletId = 2, name = "SHIB", currencyType = "SHIB", isFiatBuffer = false,
            amountText = "1000000 SHIB", assetValueText = "5.10 €", percentText = "+5 %",
            trend = ProfitTrend.POSITIVE, transactionCount = 5,
            amountValue = 1_000_000.0, assetValue = 5.1, percentProfit = 5.0, isOutside = false)
        val byEur = sortWalletRows(listOf(shib, btc), WalletSortKey.AMOUNT, false)
        assertEquals("BTC", byEur.first().name) // 100 € > 5.10 € although 1 < 1,000,000 units
        val byUnits = sortWalletRows(listOf(shib, btc), WalletSortKey.ASSET_VALUE, false)
        assertEquals("SHIB", byUnits.first().name) // 1,000,000 units > 1 unit
    }

    @Test
    fun sortingByPercentFollowsTheShownPercent() {
        AssetValue.getInstance().staticLookup = { 1500.0 }
        // Open: 150 EUR worth for 100 EUR = +50 %.
        val open = walletRow(Wallet(0, "ETH", 0.1, moneySpent = 100.0))
        // Sold out: bought for 100, sold for 200 = +100 % against its buys.
        val soldWallet = Wallet(0, "XAU", 0.0, moneySpent = -100.0)
        soldWallet.transactions.add(tx("buy", 2.0, "XAU", 100.0, TransactionType.crypto_purchase))
        soldWallet.transactions.add(tx("sell", -2.0, "XAU", -200.0, TransactionType.crypto_purchase))
        val sold = walletRow(soldWallet)
        // A gift: no cost, so no percent at all.
        val gift = walletRow(Wallet(0, "SOL", 1.0, moneySpent = 0.0))
        assertTrue(sold.percentText!!.startsWith("+100"), sold.percentText)
        assertTrue(open.percentText!!.startsWith("+50"), open.percentText)
        assertNull(gift.percentText)
        val rows = listOf(gift, open, sold)
        assertEquals(listOf("XAU", "ETH", "SOL"), sortWalletRows(rows, WalletSortKey.PERCENT, false).map { it.currencyType })
        // A row without a percent stays last in both directions.
        assertEquals(listOf("ETH", "XAU", "SOL"), sortWalletRows(rows, WalletSortKey.PERCENT, true).map { it.currencyType })
    }

    @Test
    fun sortWalletRowsByTransactionCount() {
        val a = walletRow(cardWallet("A", 10.0, 3))
        val b = walletRow(cardWallet("B", 10.0, 1))
        val c = walletRow(cardWallet("C", 10.0, 7))
        val desc = sortWalletRows(listOf(a, b, c), WalletSortKey.TRANSACTIONS, false)
        assertEquals(listOf(c.transactionCount, a.transactionCount, b.transactionCount),
            desc.map { it.transactionCount })
        val asc = sortWalletRows(listOf(a, b, c), WalletSortKey.TRANSACTIONS, true)
        assertEquals(listOf(1, 3, 7), asc.map { it.transactionCount })
    }

    @Test
    fun avatarLabelIsAtMostThreeUpperCaseSymbolCharacters() {
        assertEquals("BTC", avatarLabel("BTC"))
        assertEquals("USD", avatarLabel("USDC"))
        assertEquals("ETH", avatarLabel("eth"))
        assertEquals("EUR", avatarLabel("EUR -> EUR"))
        assertEquals("1IN", avatarLabel("1INCH"))
        assertEquals("?", avatarLabel(""))
        assertEquals("?", avatarLabel(" -> "))
    }

    @Test
    fun aSecurityRowReadsByItsFundName() {
        val row = transactionRow(
            tx("Buy trade IE00BK5BQT80 Vanguard FTSE All-World UCITS ETF, quantity: 2.5", 2.5, "IE00BK5BQT80", 300.0),
        )
        assertTrue(row.assetAmount.endsWith("Vanguard FTSE…"), row.assetAmount)
        assertEquals("IE00BK5BQT80", row.currency)   // the filter key stays the ISIN
    }

    @Test
    fun aSecurityRowWithoutANameKeepsTheIsin() {
        val row = transactionRow(tx("Dividend", 1.0, "IE00BK5BQT80"))
        assertTrue(row.assetAmount.endsWith("IE00BK5BQT80"), row.assetAmount)
    }

    @Test
    fun securityLabelsFallBackToTheSymbol() {
        val names = mapOf("LU0908500753" to "Amundi Core Stoxx Europe 600")
        assertEquals("Amundi Core Stoxx…", Securities.label("LU0908500753", names))
        assertEquals("BTC", Securities.label("BTC", names))
    }

    @Test
    fun twoFundsOfOneIssuerKeepDistinctShortNames() {
        val a = Securities.shortName("Amundi Index Solutions - Amundi Core Stoxx Europe 600 UCITS ETF Acc")
        val b = Securities.shortName("Amundi Index Solutions - Amundi MSCI World UCITS ETF - EUR (C)")
        assertEquals("Amundi Core Stoxx…", a)
        assertEquals("Amundi MSCI World…", b)
    }

    @Test
    fun tradeRepublicSourceTagsAreNotShownAsAHash() {
        assertEquals(null, shownTransactionHash("trs:"))
        assertEquals("1a2b-3c", shownTransactionHash("trc:1a2b-3c"))
        assertEquals("351573328/1", shownTransactionHash("flx:351573328/1"))
        assertEquals(null, shownTransactionHash("trc:"))
        assertEquals(null, shownTransactionHash(null))
        assertEquals("0xabc", shownTransactionHash("0xabc"))
        assertEquals("manual:x", shownTransactionHash("manual:x"))
        assertEquals("LABC-1", shownTransactionHash("krl:LABC-1"))
        assertEquals("T1", shownTransactionHash("bpa:T1"))
        assertEquals("REF9", shownTransactionHash("mp:broker:BUY:REF9"))
        assertEquals(null, shownTransactionHash("mpd:bank:CARD"))
        assertEquals(null, shownTransactionHash("Curve Blue1111", isCard = true))
    }

    @Test
    fun aDateOnlyRowShowsNoTime() {
        // Midnight on the dot is the core's "no time held" marker (bank
        // statements, TR statements and a flatex note without an execution
        // time carry only a day).
        assertEquals("02.01.2023", formatTransactionDate(LocalDateTime(2023, 1, 2, 0, 0), "de-DE"))
        val timed = formatTransactionDate(LocalDateTime(2023, 1, 2, 0, 1), "de-DE")
        assertTrue(timed.startsWith("02.01.2023") && timed.endsWith("00:01"), timed)
    }

    @Test
    fun aBankRowWithoutARateShowsItsOwnAmount() {
        val row = transactionRow(bankRow(3, "USD", -7.0, -7.0, "USD"))
        // Not a cash row: its own amount leads, coloured by its sign.
        assertFalse(row.isCash)
        assertEquals(-7.0, row.tokenSigned, 0.0)
        assertTrue("USD" in row.assetAmount || "$" in row.assetAmount, row.assetAmount)
        assertFalse(row.needsPrice)
    }

    @Test
    fun theCardPartSortsByTheAmountSpent() {
        val rows = listOf(cardWallet("Small", -5.0, 1), cardWallet("Big", -500.0, 1), cardWallet("Mid", -50.0, 1)).map(::walletRow)
        for (key in listOf(WalletSortKey.AMOUNT, WalletSortKey.ASSET_VALUE)) {
            assertEquals(listOf("Big", "Mid", "Small"), sortWalletRows(rows, key, false).map { it.name })
            assertEquals(listOf("Small", "Mid", "Big"), sortWalletRows(rows, key, true).map { it.name })
        }
    }

    @Test
    fun aFundIsListedByNameAndIsin() {
        val names = mapOf("IE00B4L5Y983" to "iShares Core MSCI World")
        val label = Securities.listLabel("IE00B4L5Y983", names)
        assertTrue("MSCI" in label && "IE00B4L5Y983" in label, label)
        assertEquals("BTC", Securities.listLabel("BTC", names))
    }

    /** A closed position: what its buys cost is the base, whatever left it. */
    @Test
    fun aWithdrawalDoesNotShrinkWhatTheBuysCost() {
        val wallet = Wallet(0, "ETH", 0.0, moneySpent = 1000.0)
        wallet.transactions.add(tx("buy", 1.0, "ETH", 1000.0, TransactionType.crypto_purchase))
        // Withdrawn on a day it was worth 900: a loss of 100 on 1000.
        assertEquals(-10.0, walletRow(wallet, TransferCost.Cost(-900.0)).percentProfit!!, 1e-9)
        // Another 500 came in from outside and left again.
        val moved = walletRow(wallet, TransferCost.Cost(-900.0, inEur = 1000.0)).percentProfit!!
        assertEquals(-5.0, moved, 1e-9)
    }

    /** A coin that came by a swap and was sold: the cost it brought along is the base. */
    @Test
    fun theCostASwapBroughtIsPartOfTheBase() {
        val swapped = Wallet(0, "ETH", 0.0, moneySpent = -50.0, swappedInEur = 100.0)
        assertEquals(50.0, walletRow(swapped).percentProfit!!, 1e-9)
        val both = Wallet(0, "ETH", 0.0, moneySpent = -50.0, swappedInEur = 100.0)
        both.transactions.add(tx("buy", 1.0, "ETH", 400.0, TransactionType.crypto_purchase))
        assertEquals(10.0, walletRow(both).percentProfit!!, 1e-9)
    }

    @Test
    fun aBuyFromTheFiatAccountIsABuy() {
        val wallet = Wallet(0, "CRO", 0.0, moneySpent = -90.0)
        wallet.transactions.add(tx("card", 100.0, "CRO", 10.0, TransactionType.crypto_purchase))
        // Its own amount is the EUR paid.
        wallet.transactions.add(
            Transaction(
                transactionId = 2, description = "EUR -> CRO", walletId = 0, date = LocalDateTime(2022, 7, 20, 18, 19, 24),
                currencyType = "EUR", amount = -1000.0, nativeAmount = 1000.0, transactionType = TransactionType.viban_purchase,
                toCurrency = "CRO", toAmount = 10_000.0,
            ),
        )
        assertEquals(90.0 / 1010.0 * 100, walletRow(wallet).percentProfit!!, 1e-9)
    }

    @Test
    fun aBrokersSaleOfASecurityIsASale() {
        val sale = TransactionType.crypto_viban_exchange
        assertEquals(Res.string.tx_kind_security_sell, transactionLabel(sale, "IE00B4L5Y983", -1.0, "Sell trade"))
        assertEquals(Res.string.tx_kind_crypto_viban_exchange, transactionLabel(sale, "BTC", -1.0, ""))
    }

    private fun cardRow(source: String, amount: Double): Transaction {
        val data = TransactionData()
        data.transactionId = 1
        data.currencyType = "EUR"
        data.amount = amount
        data.nativeAmount = amount
        data.source = source
        return Transaction.fromData(data, isCard = true)
    }

    @Test
    fun aCurvePaymentIsSpentLikeAnyCards() {
        assertEquals(-42.5, transactionRow(cardRow("curve", 42.5)).nativeSigned, 1e-9)
        assertEquals(-42.5, transactionRow(cardRow("card", -42.5)).nativeSigned, 1e-9)
        val curve = Wallet(0, "EUR", 100.0, isCard = true, typeString = "Shop").apply { transactions.add(cardRow("curve", 100.0)) }
        val card = Wallet(1, "EUR", -100.0, isCard = true, typeString = "Shop").apply { transactions.add(cardRow("card", -100.0)) }
        assertEquals(listOf(-100.0, -100.0), listOf(curve, card).map { walletRow(it).assetValue })
    }

    @Test
    fun thePositionSharesAreTheDonutsSlicesBiggestFirst() {
        val rows = listOf(
            walletRow(Wallet(1, "EUR", 100.0)),
            walletRow(Wallet(2, "BTC", 0.0)).copy(assetValue = 25.0),
            walletRow(Wallet(3, "ETH", 0.0)).copy(assetValue = 75.0),
            walletRow(Wallet(4, "DOGE", 0.0)).copy(assetValue = 50.0, isOutside = true),
            walletRow(giro(3000.0)),
        )
        val shares = positionShares(rows)
        assertEquals(listOf(3, 2), shares.map { it.walletId })
        assertEquals(listOf(75.0, 25.0), shares.map { it.percent })
        assertTrue(positionShares(emptyList()).isEmpty())
    }

    @Test
    fun theDonutNamesAFundNotItsIsin() {
        val fund = walletRow(Wallet(1, "IE0003XJA0J9", 1.0)).copy(title = "Amundi Prime All Country World UCITS ETF Acc", assetValue = 10.0)
        assertTrue(fund.sliceName.startsWith("Amundi Prime"), fund.sliceName)
        assertEquals(fund.sliceName, positionShares(listOf(fund)).single().name)
        assertEquals("BTC", walletRow(Wallet(2, "BTC", 1.0)).sliceName)
    }

    private fun giro(eur: Double) =
        Wallet(0, "EUR", eur, isCard = true, typeString = "Giro").apply { transactions.add(bankRow(1, "EUR", eur, eur, "EUR")) }

    @Test
    fun aBankAccountIsCashAndAMerchantIsNoHolding() {
        val summary = partSummaries(listOf(giro(3000.0), cardWallet("Shop", -500.0, 1)).map(::walletRow)).single()
        assertEquals(WalletPart.CASH, summary.part)
        assertEquals(3000.0, summary.valueEur, 1e-9)
        assertEquals(1, summary.wallets)
        // Card payments alone hold nothing.
        assertTrue(partSummaries(listOf(walletRow(cardWallet("Shop", -500.0, 1)))).isEmpty())
    }

    @Test
    fun anOverdrawnAccountIsDebtTheAppsCashBelowZeroIsNot() {
        // As in the net worth: the account counts with its sign, the cash nobody saw arriving as 0.
        val overdrawn = partSummaries(listOf(walletRow(giro(-20.0)))).single()
        assertEquals(-20.0, overdrawn.valueEur, 1e-9)
        assertFalse(overdrawn.negativeLeftOut)
        val both = partSummaries(listOf(giro(3000.0), Wallet(1, "EUR", -47.32)).map(::walletRow)).single()
        assertEquals(3000.0, both.valueEur, 1e-9)
        assertTrue(both.negativeLeftOut)
    }

    @Test
    fun aHoldingWithoutAPriceIsUnknownNotZero() {
        AssetValue.getInstance().staticLookup = { 0.0 }
        val row = walletRow(Wallet(0, "IE00B4L5Y983", 3.0, moneySpent = 240.0))
        assertTrue(row.unpriced)
        assertEquals("\u2013", row.assetValueText)
        assertEquals(1, partSummaries(listOf(row)).single().unpriced)
    }
}
