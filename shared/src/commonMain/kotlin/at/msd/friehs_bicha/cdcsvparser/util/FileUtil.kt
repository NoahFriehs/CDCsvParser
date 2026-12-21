package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.io.IOException
import kotlinx.io.files.Path

object FileUtil {

    @Throws(IOException::class)
    fun getFileContent(file: Path): ArrayList<String> {
        try {
            return ArrayList(file.readLines())
        } catch (e: IOException) {
            FileLog.e(
                "FileUtil",
                "Error reading file content from $file with exception: $e"
            )
            throw IOException("Error reading file content from $file", e)
        }
    }
}
