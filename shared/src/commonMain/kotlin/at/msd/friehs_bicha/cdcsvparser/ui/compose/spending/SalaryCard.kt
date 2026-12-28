package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_jump
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_salaries
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_salaries_past
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_salary_detail
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_salary_until
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxNote
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.datetime.yearMonth
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Per employer the last 12 months up to the latest payment and the typical
 * month; those that no longer pay stand folded below, with their last month.
 */
@Composable
internal fun SalaryCard(salaries: FlowLines.Salaries, note: String, jumps: List<FlowLines.Jump> = emptyList()) {
    if (salaries.isEmpty) return
    var showPast by remember { mutableStateOf(false) }
    TaxCard(stringResource(Res.string.flows_salaries)) {
        salaries.current.forEach { s ->
            TaxRow("${s.partner}\n${detailOf(s)}", StringHelper.formatAmountToString(s.last12mEur))
            JumpNotes(s, jumps)
        }
        if (salaries.current.isNotEmpty()) TaxNote(note)
        if (salaries.past.isEmpty()) return@TaxCard
        // Nothing else to show: the past ones stand open.
        if (showPast || salaries.current.isEmpty()) {
            TaxNote(stringResource(Res.string.flows_salaries_past, salaries.past.size)) { showPast = false }
            salaries.past.forEach { s ->
                TaxRow(
                    "${s.partner}\n${detailOf(s)}",
                    stringResource(Res.string.flows_salary_until, DateFormats.month(s.lastDay.yearMonth)),
                )
                JumpNotes(s, jumps)
            }
        } else {
            TaxNote(stringResource(Res.string.flows_salaries_past, salaries.past.size)) { showPast = true }
        }
    }
}

@Composable
private fun detailOf(s: FlowLines.Salary): String =
    pluralStringResource(Res.plurals.flows_salary_detail, s.payments, StringHelper.formatAmountToString(s.typicalEur), s.payments)

@Composable
private fun JumpNotes(s: FlowLines.Salary, jumps: List<FlowLines.Jump>) {
    jumps.filter { it.partnerKey == s.partnerKey }.forEach { j ->
        TaxNote(
            stringResource(
                Res.string.flows_jump, DateFormats.day(j.day),
                StringHelper.formatAmountToString(j.beforeEur), StringHelper.formatAmountToString(j.afterEur),
            ),
        )
    }
}
