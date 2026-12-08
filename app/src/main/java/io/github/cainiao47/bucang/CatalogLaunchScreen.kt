package io.github.cainiao47.bucang

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun CatalogLaunchScreen() {
    val colors = MaterialTheme.colorScheme
    val stitching = if (colors.background.luminance() < 0.35f) Color(0xFFFFD15B) else Color(0xFFA36B23)
    Surface(modifier = Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        BoxWithConstraints(modifier = Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
            val markSize = (maxHeight * 0.29f).coerceIn(64.dp, 156.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(painterResource(R.drawable.bucang_launch_swatches), contentDescription = null,
                    modifier = Modifier.size(markSize))
                Canvas(Modifier.size(width = 44.dp, height = 4.dp)) {
                    for (index in 0..2) {
                        val start = size.width * index / 3
                        drawLine(stitching, Offset(start + 2.dp.toPx(), center.y),
                            Offset(start + size.width / 3 - 2.dp.toPx(), center.y),
                            strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
                Text("布仓", style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold, letterSpacing = 4.sp)
            }
        }
    }
}
