package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.exists
import kotlinx.io.files.Path

/** The open question in the settings; one whose file is gone is none. */
object StoredOpenPick : OpenPick {
    override fun load(): PickQuestion? =
        ImportPrefs.openPick?.let { decode(it, AppDirs.filesDir) }?.takeIf { it.file.exists() }

    override fun save(question: PickQuestion?) {
        ImportPrefs.openPick = question?.let(::encode)
    }

    internal fun encode(q: PickQuestion): String = listOf(q.file.name, q.dedup, q.askType, q.draftId).joinToString("\t")

    internal fun decode(text: String, dir: Path): PickQuestion? {
        val f = text.split('\t')
        if (f.size != 4 || f[0].isEmpty()) return null
        return PickQuestion(Path(dir, f[0]), f[1].toBoolean(), f[2].toBoolean(), f[3])
    }
}
