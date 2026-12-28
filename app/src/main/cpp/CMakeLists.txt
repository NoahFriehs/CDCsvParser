
cmake_minimum_required(VERSION 3.22.1)

project("cdcsvparser")

# The canonical Nf_Tx_Core builds its suite at C++20; pin the SAME standard
# here so the NDK build validates the language level core CI runs (the NDK
# default would compile the core at C++14, i.e. an untested config). This
# file stays the hand-maintained NDK variant — never sync it from canonical.
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Align all ELF PT_LOAD segments to 16KB so the native library loads on
# 16KB page-size devices (Android 15+). Also works on 4KB page-size devices.
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384")

add_library(${CMAKE_PROJECT_NAME} SHARED
        FileLog.h
        library.h
        library.cpp
        JniBridge.cpp
        nfcore.h
        nfcore.cpp
        Bank.h
        Bank.cpp
        BalanceSheet.h
        BalanceSheetTypes.h
        BalanceSheet.cpp
        BalanceSheetEval.cpp
        BalanceSheetLines.cpp
        SheetSerde.cpp
        Fire.h
        Fire.cpp
        Depot.h
        Depot.cpp
        FlowAnalysis.h
        FlowAnalysis.cpp
        MappedCsvDetail.h
        MappedCsvParse.cpp
        MappedCsvProfile.cpp
        ParseBudget.h
        ParseBudget.cpp
        Spending.h
        Spending.cpp
        SpendingCategorize.cpp
        SpendingRecurring.cpp
        Tax.h
        Tax.cpp
        TaxDetail.h
        TaxEvents.cpp
        TaxLots.cpp
        TaxKinds.cpp
        TradeRepublic.h
        TradeRepublic.cpp
        FlatexNote.h
        FlatexNote.cpp
        Wallet/Wallet.cpp
        Util/Util.h
        DataHolder.cpp
        DataHolderQueries.cpp
        E1kv.cpp
        Income.cpp
        LookThrough.cpp
        DataHolder.h
        ExportCsv.h
        ExportCsv.cpp
        ReturnMetrics.h
        ReturnMetrics.cpp
        TransactionParser.cpp
        TransactionParser.h
        TransactionManager.cpp
        TransactionManagerAppend.cpp
        TransactionManagerBrokers.cpp
        TransactionManagerMapped.cpp
        TransactionManagerLedger.cpp
        TransactionManagerRestore.cpp
        TransactionManagerSeries.cpp
        TransactionManagerState.cpp
        TransactionManager.h
        Transaction/BaseTransaction.cpp
        Transaction/ParseBitpanda.cpp
        Transaction/ParseBlockPit.cpp
        Transaction/ParseCDC.cpp
        Transaction/ParseCurve.cpp
        Transaction/ParseKraken.cpp
        Transaction/BaseTransaction.h
        Transaction/Bitpanda.h
        Enums.h
        FileLog.cpp
        TimeSpan.h
        Wallet/WalletBalance.h
        Price/PriceCache.cpp
        Price/PriceCache.h
        Price/Cache.cpp
        Price/Cache.h
        Price/AssetValue.cpp
        Price/AssetValue.h
        Price/StaticPrices.h
        Structs.h
        BinaryUtil.h
        BinaryIO.h
        BinaryCodec.h
        BinaryLegacyV2.h
        BinaryStore.cpp
        Transaction/TransactionStruct.h
        Wallet/WalletStruct.h
        Util/CharUtil.h
        Util/Util.cpp
        Util/CharUtil.cpp
        Util/Cents.h
        Util/Date.h
        Util/Files.h
        Util/Date.cpp
        Util/Text.h
        Util/Text.cpp
        Util/Ids.h
        SheetSerde.h)


include_directories(XML)

target_link_libraries(${CMAKE_PROJECT_NAME}
        android
        log)
