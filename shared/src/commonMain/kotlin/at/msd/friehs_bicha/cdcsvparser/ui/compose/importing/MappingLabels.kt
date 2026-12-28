package at.msd.friehs_bicha.cdcsvparser.ui.compose.importing

import at.msd.friehs_bicha.cdcsvparser.app.MappingTarget
import at.msd.friehs_bicha.cdcsvparser.app.RowKind
import at.msd.friehs_bicha.cdcsvparser.app.SignMode
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_account
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_asset
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_creditor
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_currency
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_date
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_description
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_fee
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_iban
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_id
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_isin
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_kind
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_mandate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_name
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_quantity
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_field_tax
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_buy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_deposit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_dividend
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_fee
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_ignore
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_interest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_reward
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_sell
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_tax
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_transfer_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_transfer_out
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_withdrawal
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_reason_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_reason_columns
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_reason_date
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_reason_quantity
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_sign_asis
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_sign_bykind
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_sign_negate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_target_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_target_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_target_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_target_crypto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_target_securities
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import org.jetbrains.compose.resources.StringResource

internal fun number(v: Double): String = Fmt.number(v, 0, 8)

internal fun targetLabel(target: MappingTarget): StringResource = when (target) {
    MappingTarget.CRYPTO -> Res.string.mapping_target_crypto
    MappingTarget.SECURITIES -> Res.string.mapping_target_securities
    MappingTarget.CARD -> Res.string.mapping_target_card
    MappingTarget.CASH -> Res.string.mapping_target_cash
    MappingTarget.BANK -> Res.string.mapping_target_bank
}

internal fun signLabel(sign: SignMode): StringResource = when (sign) {
    SignMode.AS_IS -> Res.string.mapping_sign_asis
    SignMode.NEGATE -> Res.string.mapping_sign_negate
    SignMode.BY_KIND -> Res.string.mapping_sign_bykind
}

internal fun kindLabel(kind: RowKind): StringResource = when (kind) {
    RowKind.BUY -> Res.string.mapping_kind_buy
    RowKind.SELL -> Res.string.mapping_kind_sell
    RowKind.DEPOSIT -> Res.string.mapping_kind_deposit
    RowKind.WITHDRAWAL -> Res.string.mapping_kind_withdrawal
    RowKind.DIVIDEND -> Res.string.mapping_kind_dividend
    RowKind.INTEREST -> Res.string.mapping_kind_interest
    RowKind.FEE -> Res.string.mapping_kind_fee
    RowKind.TAX -> Res.string.mapping_kind_tax
    RowKind.CARD -> Res.string.mapping_kind_card
    RowKind.REWARD -> Res.string.mapping_kind_reward
    RowKind.TRANSFER_IN -> Res.string.mapping_kind_transfer_in
    RowKind.TRANSFER_OUT -> Res.string.mapping_kind_transfer_out
    RowKind.IGNORE -> Res.string.mapping_kind_ignore
}

internal fun fieldLabel(field: String): StringResource = when (field) {
    "date" -> Res.string.mapping_field_date
    "amount" -> Res.string.mapping_field_amount
    "kind" -> Res.string.mapping_field_kind
    "asset" -> Res.string.mapping_field_asset
    "isin" -> Res.string.mapping_field_isin
    "name" -> Res.string.mapping_field_name
    "quantity" -> Res.string.mapping_field_quantity
    "price" -> Res.string.mapping_field_price
    "fee" -> Res.string.mapping_field_fee
    "tax" -> Res.string.mapping_field_tax
    "currency" -> Res.string.mapping_field_currency
    "description" -> Res.string.mapping_field_description
    "iban" -> Res.string.mapping_field_iban
    "mandate" -> Res.string.mapping_field_mandate
    "creditor" -> Res.string.mapping_field_creditor
    "account" -> Res.string.mapping_field_account
    else -> Res.string.mapping_field_id
}

internal fun reasonLabel(reason: String): StringResource = when (reason) {
    "date" -> Res.string.mapping_reason_date
    "amount" -> Res.string.mapping_reason_amount
    "quantity" -> Res.string.mapping_reason_quantity
    else -> Res.string.mapping_reason_columns
}
