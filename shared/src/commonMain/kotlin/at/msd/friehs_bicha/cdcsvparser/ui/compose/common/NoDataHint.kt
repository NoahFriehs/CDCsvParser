package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_file_open_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_add_link
import at.msd.friehs_bicha.cdcsvparser.shared.resources.no_data_yet
import at.msd.friehs_bicha.cdcsvparser.shared.resources.upload_file
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_empty_title
import org.jetbrains.compose.resources.stringResource

/** Shown by the data tabs until the core has posted a model in this process; a null action is not offered. */
@Composable
fun NoDataHint(onImport: (() -> Unit)? = null, onAddManual: (() -> Unit)? = null) {
    EmptyState(
        icon = Res.drawable.ic_file_open_24,
        title = stringResource(Res.string.wrapup_empty_title),
        text = stringResource(Res.string.no_data_yet),
        modifier = Modifier.pcVerticalScroll(rememberScrollState()),
        action = if (onImport != null) stringResource(Res.string.upload_file) else null,
        onAction = onImport ?: {},
        link = if (onAddManual != null) stringResource(Res.string.manual_add_link) else null,
        onLink = onAddManual ?: {},
    )
}
