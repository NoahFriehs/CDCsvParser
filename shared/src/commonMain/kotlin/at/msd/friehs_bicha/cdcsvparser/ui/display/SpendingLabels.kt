package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_dining
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_entertainment
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_groceries
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_health
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_housing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_insurance
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_loans
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_other
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_shopping
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_subscriptions
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_taxes
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_transport
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_travel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_utilities
import org.jetbrains.compose.resources.StringResource


/** The string resource of a core spending category token (an unknown token reads as "Other"). */
fun categoryLabelRes(token: String): StringResource = when (token) {
    "GROCERIES" -> Res.string.category_groceries
    "DINING" -> Res.string.category_dining
    "TRANSPORT" -> Res.string.category_transport
    "SHOPPING" -> Res.string.category_shopping
    "SUBSCRIPTIONS" -> Res.string.category_subscriptions
    "UTILITIES" -> Res.string.category_utilities
    "ENTERTAINMENT" -> Res.string.category_entertainment
    "TRAVEL" -> Res.string.category_travel
    "HEALTH" -> Res.string.category_health
    "HOUSING" -> Res.string.category_housing
    "INSURANCE" -> Res.string.category_insurance
    "LOANS" -> Res.string.category_loans
    "TAXES" -> Res.string.category_taxes
    "CASH" -> Res.string.category_cash
    else -> Res.string.category_other
}
