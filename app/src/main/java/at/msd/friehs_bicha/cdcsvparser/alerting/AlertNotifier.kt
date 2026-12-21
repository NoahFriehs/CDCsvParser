package at.msd.friehs_bicha.cdcsvparser.alerting

/** Delivers the core's FIRED alert lines to the user. */
fun interface AlertNotifier {
    /** Returns the number of notifications posted (0 while the user blocks them). */
    fun send(firedLines: List<String>): Int
}

object Alerts : AlertNotifier by Notifier
