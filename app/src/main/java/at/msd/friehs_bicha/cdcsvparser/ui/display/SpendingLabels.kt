package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.R

/** The string resource of a core spending category token (an unknown token reads as "Other"). */
fun categoryLabelRes(token: String): Int = when (token) {
    "GROCERIES" -> R.string.category_groceries
    "DINING" -> R.string.category_dining
    "TRANSPORT" -> R.string.category_transport
    "SHOPPING" -> R.string.category_shopping
    "SUBSCRIPTIONS" -> R.string.category_subscriptions
    "UTILITIES" -> R.string.category_utilities
    "ENTERTAINMENT" -> R.string.category_entertainment
    "TRAVEL" -> R.string.category_travel
    "HEALTH" -> R.string.category_health
    "HOUSING" -> R.string.category_housing
    "INSURANCE" -> R.string.category_insurance
    "LOANS" -> R.string.category_loans
    "TAXES" -> R.string.category_taxes
    "CASH" -> R.string.category_cash
    else -> R.string.category_other
}
