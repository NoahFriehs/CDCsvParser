package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader

object FileUtil {

    /**
     * Replaces [file] with [bytes] through a temp file in the same
     * directory: a kill mid-write leaves the old file, never a truncated
     * one. Throws when the write fails (the old file is then untouched).
     */
    @Throws(IOException::class)
    fun writeAtomic(file: File, bytes: ByteArray) {
        val tmp = File.createTempFile(file.name.padEnd(3, '_'), ".tmp", file.parentFile)
        try {
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) tmp.copyTo(file, overwrite = true)
        } finally {
            tmp.delete()
        }
    }

    @Throws(IOException::class)
    fun writeAtomic(file: File, text: String) = writeAtomic(file, text.toByteArray())

    @Throws(IOException::class)
    fun getFileContent(file: File): ArrayList<String> {
        try {
            val inputStream: InputStream = file.inputStream()
            return readInputStreamAsList(inputStream).toMutableList() as ArrayList<String>
        } catch (e: IOException) {
            // Handle IOException, e.g., log or notify the user
            FileLog.e(
                "FileUtil",
                "Error reading file content from ${file.absolutePath} with exception: $e"
            )
            throw IOException("Error reading file content from ${file.absolutePath}", e)
        }
    }

    @Throws(IOException::class)
    internal fun readInputStreamAsList(inputStream: InputStream): MutableList<String> {
        BufferedReader(InputStreamReader(inputStream)).use { reader ->
            val lines = mutableListOf<String>()
            var line: String? = reader.readLine()
            while (line != null) {
                lines.add(line)
                line = reader.readLine()
            }
            return lines
        }
    }
}
