package com.shahzad.intelligentai

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

/**
 * Converts the bitmap returned by Android's camera preview contract into the
 * bounded JPEG payload consumed by the chat attachment pipeline.
 */
internal object CameraAttachmentEncoder {
    const val MAX_ATTACHMENT_BYTES = 15 * 1024 * 1024

    fun encodeJpeg(bitmap: Bitmap, maxBytes: Int = MAX_ATTACHMENT_BYTES): ByteArray {
        require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
            "Camera image is not available."
        }
        require(maxBytes > 0) { "Image size limit must be positive." }

        val output = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) {
            "Camera image encode nahi ho saki."
        }
        val bytes = output.toByteArray()
        require(bytes.isNotEmpty() && bytes.size <= maxBytes) {
            "Camera image 15 MB limit se bari hai. Dobara chhoti image capture karein."
        }
        return bytes
    }
}
