package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

@Composable
fun QrCodeCard(
    content: String,
    contentDescription: String,
    size: Dp = 176.dp,
    modifier: Modifier = Modifier,
) {
    val matrix = remember(content) {
        runCatching {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1,
            )
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
        }.getOrNull()
    }

    if (matrix != null) {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White)
                .padding(10.dp)
                .semantics { this.contentDescription = contentDescription },
        ) {
            Canvas(modifier = Modifier.size(size - 20.dp)) {
                val cols = matrix.width
                val rows = matrix.height
                val cellW = this.size.width / cols
                val cellH = this.size.height / rows
                val dark = Color(0xFF090E17)
                for (y in 0 until rows) {
                    for (x in 0 until cols) {
                        if (matrix.get(x, y)) {
                            drawRect(
                                color = dark,
                                topLeft = Offset(x * cellW, y * cellH),
                                size = Size(cellW + 0.6f, cellH + 0.6f),
                            )
                        }
                    }
                }
            }
        }
    }
}
