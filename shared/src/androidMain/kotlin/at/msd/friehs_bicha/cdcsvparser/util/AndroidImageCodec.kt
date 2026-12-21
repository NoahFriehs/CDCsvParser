package at.msd.friehs_bicha.cdcsvparser.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream

/** [ImageCodec] over BitmapFactory. */
object AndroidImageCodec : ImageCodec {
    override fun decode(bytes: ByteArray): ImageBitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()

    override fun scaledPng(bytes: ByteArray, sizePx: Int): ByteArray? {
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val out = ByteArrayOutputStream()
        if (!Bitmap.createScaledBitmap(raw, sizePx, sizePx, true).compress(Bitmap.CompressFormat.PNG, 100, out)) return null
        return out.toByteArray()
    }
}
