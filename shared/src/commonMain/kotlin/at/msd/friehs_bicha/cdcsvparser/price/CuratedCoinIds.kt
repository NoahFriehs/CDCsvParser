package at.msd.friehs_bicha.cdcsvparser.price

/**
 * Hand-checked CoinGecko ids: the majors (skips a search) and the
 * small coins whose ticker CoinGecko shares with a namesake.
 */
internal object CuratedCoinIds {
    private val IDS = mapOf(
        "BTC" to "bitcoin", "ETH" to "ethereum", "DOGE" to "dogecoin",
        "CRO" to "crypto-com-chain", "EUR" to "eur", "ETHW" to "ethereum-pow-iou",
        "LUNA2" to "terra-luna-2", "LUNC" to "terra-luna", "ALGO" to "algorand",
        "XRP" to "ripple", "SOL" to "solana", "BNB" to "binancecoin",
        "DOT" to "polkadot", "ADA" to "cardano", "LTC" to "litecoin",
        "TRX" to "tron", "SHIB" to "shiba-inu", "XMR" to "monero",
        "USDT" to "tether", "BCH" to "bitcoin-cash", "MATIC" to "polygon-ecosystem-token",
        "LINK" to "chainlink", "UNI" to "uniswap", "ATOM" to "cosmos",
        "AVAX" to "avalanche-2", "FIL" to "filecoin", "APT" to "aptos",
        "ARB" to "arbitrum", "OP" to "optimism", "SUI" to "sui",
        "PEPE" to "pepe", "WIF" to "dogwifcoin", "BONK" to "bonk",
        "CAKE" to "pancakeswap-token", "VET" to "vechain", "ICP" to "internet-computer",
        "ETC" to "ethereum-classic", "XLM" to "stellar", "NEAR" to "near",
        "FTM" to "fantom", "HBAR" to "hedera-hashgraph", "FLOW" to "flow",
        "IMX" to "immutable-x", "MANA" to "decentraland", "SAND" to "the-sandbox",
        "AAVE" to "aave", "GRT" to "the-graph", "ENJ" to "enjincoin",
        "CHZ" to "chiliz", "THETA" to "theta-token", "AXS" to "axie-infinity",
        "XTZ" to "tezos", "EGLD" to "elrond-erd-2", "ZEC" to "zcash",
        "DASH" to "dash", "RUNE" to "thorchain", "KSM" to "kusama",
        "CELO" to "celo", "MINA" to "mina-protocol", "ZIL" to "zilliqa",
        "WAVES" to "waves", "ROSE" to "oasis-network", "KLAY" to "klay-token",
        "ONE" to "harmony", "BAT" to "basic-attention-token",
        // Held small coins whose ticker CoinGecko shares with namesakes, each
        // checked against the user's exports and the coin list (2026-12-11).
        "VVS" to "vvs-finance", "AGENT" to "talos", "APP" to "rwax",
        "HAPPY" to "happycat-2", "HIPPO" to "sudeng",
        "MRSOON" to "tonstation", "OOB" to "oobit-2",
        "RVV" to "astra-nova", "SDM" to "shieldeum", "SQD" to "subsquid",
        "NFT" to "apenft", "CAT" to "simon-s-cat", "FOMO" to "fomo-3",
        // Bitpanda airdrops whose search hit is a namesake or none at all
        // (2026-12-16; airdrop dates + trade prices in the export).
        "XFI" to "crossfi-2", "TREE" to "treehouse", "MPC" to "partisia-blockchain",
        "BLAZE" to "storyfire", "HAI" to "hackenai", "LL" to "lightlink",
        // Named by Bitpanda's own list, its price within 6 % (2026-12-27).
        "AI" to "sleepless-ai", "NIGHT" to "midnight-3", "NPC" to "non-playable-coin", "TAI" to "tars-protocol",
        "EMT" to "email-token", "NEIRO" to "neiro-2",
        // Alkimi's ADS was swapped 1:1 into ALKIMI (August 2025); the search finds Adshares.
        "ADS" to "alkimi-2",
        // One troy ounce of gold: the quote behind XAU (grams, PriceUnits).
        "PAXG" to "pax-gold",
    )

    /** The curated id of [upper]; null = resolved by search. */
    fun of(upper: String): String? = IDS[upper]
}
