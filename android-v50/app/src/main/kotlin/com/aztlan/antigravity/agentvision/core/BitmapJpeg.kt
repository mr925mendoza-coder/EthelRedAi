package com.aztlan.antigravity.agentvision.core

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

object BitmapJpeg {
    fun encode(bitmap: Bitmap, quality: Int = 60): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }
}
