package app.sarau.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.sarau.model.QrMatrix

@Composable
fun QrCodeCanvas(
    matrix: QrMatrix,
    size: Dp = 200.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White),
    ) {
        if (matrix.size <= 0 || matrix.rows.isEmpty()) return@Canvas
        val quiet = 2f
        val total = matrix.size + quiet * 2f
        val cell = this.size.minDimension / total
        val dark = Color(0xFF111114)

        for (y in matrix.rows.indices) {
            val row = matrix.rows[y]
            for (x in row.indices) {
                if (row[x] == '1') {
                    drawRect(
                        color = dark,
                        topLeft = Offset((x + quiet) * cell, (y + quiet) * cell),
                        size = Size(cell + 0.35f, cell + 0.35f),
                    )
                }
            }
        }
    }
}
