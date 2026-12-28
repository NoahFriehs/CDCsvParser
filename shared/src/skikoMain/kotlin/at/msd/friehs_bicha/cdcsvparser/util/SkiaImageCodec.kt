package at.msd.friehs_bicha.cdcsvparser.util

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

/** [ImageCodec] over Skia, which Compose draws with here. */
object SkiaImageCodec : ImageCodec {

    // Skia throws on bytes that are no image.
    private fun image(bytes: ByteArray): Image? = runCatching { Image.makeFromEncoded(bytes) }.getOrNull()

    override fun decode(bytes: ByteArray): ImageBitmap? =
        image(bytes)?.let { runCatching { it.toComposeImageBitmap() }.getOrNull() }

    override fun scaledPng(bytes: ByteArray, sizePx: Int): ByteArray? {
        val image = image(bytes) ?: return null
        val surface = Surface.makeRasterN32Premul(sizePx, sizePx)
        surface.canvas.drawImageRect(
            image,
            Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
            Rect.makeWH(sizePx.toFloat(), sizePx.toFloat()),
            FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
            null,
            true,
        )
        return surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)?.bytes
    }
}
