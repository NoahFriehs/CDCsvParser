package at.msd.friehs_bicha.cdcsvparser.util

import androidx.compose.ui.graphics.ImageBitmap

/** Image bytes to pixels and back. */
interface ImageCodec {
    /** The decoded image; null for bytes that are not one. */
    fun decode(bytes: ByteArray): ImageBitmap?

    /** [bytes] decoded, scaled to a [sizePx] square and encoded as PNG; null for bytes that are not an image. */
    fun scaledPng(bytes: ByteArray, sizePx: Int): ByteArray?
}
