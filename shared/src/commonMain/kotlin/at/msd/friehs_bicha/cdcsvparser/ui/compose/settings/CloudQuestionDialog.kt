package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_question_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_question_later
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_question_replace
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_question_text
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_question_title
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import org.jetbrains.compose.resources.stringResource

/** The cloud holds a backup this device never loaded: which one counts? [onAdd] null = this device's files cannot be added. */
@Composable
fun CloudQuestionDialog(onAdd: (() -> Unit)?, onReplace: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(Res.string.cloud_question_title)) },
        text = { Text(stringResource(Res.string.cloud_question_text)) },
        confirmButton = {
            Column {
                onAdd?.let {
                    TextButton(onClick = it, modifier = Modifier.fillMaxWidth().a11yTarget()) {
                        Text(stringResource(Res.string.cloud_question_add))
                    }
                }
                TextButton(onClick = onReplace, modifier = Modifier.fillMaxWidth().a11yTarget()) {
                    Text(stringResource(Res.string.cloud_question_replace), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onLater, modifier = Modifier.fillMaxWidth().a11yTarget()) {
                    Text(stringResource(Res.string.cloud_question_later))
                }
            }
        },
    )
}
