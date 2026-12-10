package com.shahzad.intelligentai

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CameraAttachmentEncoderInstrumentedTest {
    @Test
    fun encodesCameraBitmapAsJpegWithinConfiguredLimit() {
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        try {
            val bytes = CameraAttachmentEncoder.encodeJpeg(bitmap)
            assertTrue(bytes.size in 1..CameraAttachmentEncoder.MAX_ATTACHMENT_BYTES)
            assertEquals(0xFF, bytes[0].toInt() and 0xFF)
            assertEquals(0xD8, bytes[1].toInt() and 0xFF)
        } finally {
            bitmap.recycle()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEncodedImageThatExceedsConfiguredLimit() {
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        try {
            CameraAttachmentEncoder.encodeJpeg(bitmap, maxBytes = 1)
        } finally {
            bitmap.recycle()
        }
    }
}
