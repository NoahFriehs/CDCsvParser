package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.annotation.StringRes
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.MappingTarget
import at.msd.friehs_bicha.cdcsvparser.app.RowKind
import at.msd.friehs_bicha.cdcsvparser.app.SignMode
import at.msd.friehs_bicha.cdcsvparser.util.Fmt

internal fun number(v: Double): String = Fmt.number(v, 0, 8)

@StringRes
internal fun targetLabel(target: MappingTarget): Int = when (target) {
    MappingTarget.CRYPTO -> R.string.mapping_target_crypto
    MappingTarget.SECURITIES -> R.string.mapping_target_securities
    MappingTarget.CARD -> R.string.mapping_target_card
    MappingTarget.CASH -> R.string.mapping_target_cash
    MappingTarget.BANK -> R.string.mapping_target_bank
}

@StringRes
internal fun signLabel(sign: SignMode): Int = when (sign) {
    SignMode.AS_IS -> R.string.mapping_sign_asis
    SignMode.NEGATE -> R.string.mapping_sign_negate
    SignMode.BY_KIND -> R.string.mapping_sign_bykind
}

@StringRes
internal fun kindLabel(kind: RowKind): Int = when (kind) {
    RowKind.BUY -> R.string.mapping_kind_buy
    RowKind.SELL -> R.string.mapping_kind_sell
    RowKind.DEPOSIT -> R.string.mapping_kind_deposit
    RowKind.WITHDRAWAL -> R.string.mapping_kind_withdrawal
    RowKind.DIVIDEND -> R.string.mapping_kind_dividend
    RowKind.INTEREST -> R.string.mapping_kind_interest
    RowKind.FEE -> R.string.mapping_kind_fee
    RowKind.TAX -> R.string.mapping_kind_tax
    RowKind.CARD -> R.string.mapping_kind_card
    RowKind.REWARD -> R.string.mapping_kind_reward
    RowKind.TRANSFER_IN -> R.string.mapping_kind_transfer_in
    RowKind.TRANSFER_OUT -> R.string.mapping_kind_transfer_out
    RowKind.IGNORE -> R.string.mapping_kind_ignore
}

@StringRes
internal fun fieldLabel(field: String): Int = when (field) {
    "date" -> R.string.mapping_field_date
    "amount" -> R.string.mapping_field_amount
    "kind" -> R.string.mapping_field_kind
    "asset" -> R.string.mapping_field_asset
    "isin" -> R.string.mapping_field_isin
    "name" -> R.string.mapping_field_name
    "quantity" -> R.string.mapping_field_quantity
    "price" -> R.string.mapping_field_price
    "fee" -> R.string.mapping_field_fee
    "tax" -> R.string.mapping_field_tax
    "currency" -> R.string.mapping_field_currency
    "description" -> R.string.mapping_field_description
    "iban" -> R.string.mapping_field_iban
    "mandate" -> R.string.mapping_field_mandate
    "creditor" -> R.string.mapping_field_creditor
    "account" -> R.string.mapping_field_account
    else -> R.string.mapping_field_id
}

@StringRes
internal fun reasonLabel(reason: String): Int = when (reason) {
    "date" -> R.string.mapping_reason_date
    "amount" -> R.string.mapping_reason_amount
    "quantity" -> R.string.mapping_reason_quantity
    else -> R.string.mapping_reason_columns
}
