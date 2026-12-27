package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.HudSnapshot
import com.example.engine.WorldMap
import com.example.ui.theme.ApexCrimson
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.MutedText
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.NitroCyanDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SolarAmber
import kotlin.math.cos
import kotlin.math.sin

/**
 * Multi-touch safe press-and-hold control pad/pedal using awaitEachGesture
 * so steering + throttle + nitro work simultaneously with zero lag.
 */
@Composable
fun TouchHoldControl(
    modifier: Modifier = Modifier,
    testTag: String,
    activeColor: Color,
    idleColor: Color = CarbonSurface,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(18.dp),
    onPressedChange: (Boolean) -> Unit,
    content: @Composable (isPressed: Boolean) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .testTag(testTag)
            .clip(shape)
            .background(
                if (pressed) {
                    Brush.verticalGradient(listOf(activeColor.copy(alpha = 0.86f), activeColor.copy(alpha = 0.56f)))
                } else {
                    Brush.verticalGradient(listOf(idleColor.copy(alpha = 0.72f), idleColor.copy(alpha = 0.50f)))
                }
            )
            .border(
                width = if (pressed) 2.dp else 1.dp,
                color = if (pressed) PureWhite.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.28f),
                shape = shape
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onPressedChange(true)
                    waitForUpOrCancellation()
                    pressed = false
                    onPressedChange(false)
                }
            }
    ) {
        content(pressed)
    }
}

/**
 * Sleek curved analog/digital speedometer with live RPM arc, redline glow,
 * gear readout, and integrated Nitro Boost charge bar.
 */
@Composable
fun SpeedometerGauge(
    hud: HudSnapshot,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(134.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(Color(0xD80A111D), Color(0xB8060A12))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            val stroke = 9.dp.toPx()
            val inset = stroke * 0.5f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val startAngle = 140f
            val sweepTotal = 260f

            // Background RPM track
            drawArc(
                color = Color.White.copy(alpha = 0.12f),
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )

            // Active RPM sweep
            val rpmSweep = sweepTotal * hud.rpmNormalized.coerceIn(0f, 1f)
            val rpmColor = when {
                hud.isNitroActive -> NitroCyan
                hud.rpmNormalized > 0.82f -> ApexCrimson
                hud.rpmNormalized > 0.62f -> SolarAmber
                else -> Color(0xFF4CD9FF)
            }
            drawArc(
                color = rpmColor,
                startAngle = startAngle,
                sweepAngle = rpmSweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )

            // Inner Nitro Arc along the bottom
            val nStroke = 4.dp.toPx()
            val nInset = stroke + 6.dp.toPx()
            val nSize = Size(size.width - nInset * 2f, size.height - nInset * 2f)
            drawArc(
                color = Color.White.copy(alpha = 0.12f),
                startAngle = 42f,
                sweepAngle = 96f,
                useCenter = false,
                topLeft = Offset(nInset, nInset),
                size = nSize,
                style = Stroke(width = nStroke, cap = StrokeCap.Round)
            )
            drawArc(
                brush = Brush.horizontalGradient(listOf(NitroCyanDeep, NitroCyan)),
                startAngle = 138f - (96f * hud.nitro.coerceIn(0f, 1f)),
                sweepAngle = 96f * hud.nitro.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(nInset, nInset),
                size = nSize,
                style = Stroke(width = nStroke, cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "G${hud.gear}",
                style = MaterialTheme.typography.labelSmall,
                color = if (hud.isNitroActive) NitroCyan else SolarAmber,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${hud.speedKmh}",
                style = MaterialTheme.typography.displayMedium.copy(fontSize = 38.sp, lineHeight = 36.sp),
                color = if (hud.isNitroActive) NitroCyan else PureWhite
            )
            Text(
                text = stringResource(R.string.label_kmh),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = MutedText
            )
        }
    }
}

/**
 * Live top-down minimap plotting the open-world city & mountain circuit,
 * nearby traffic cars, and player direction indicator.
 */
@Composable
fun WorldMinimap(
    worldMap: WorldMap,
    hud: HudSnapshot,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 104.dp
) {
    val roadPathPoints = remember(worldMap) {
        val w = (worldMap.maxX - worldMap.minX).coerceAtLeast(1f)
        val h = (worldMap.maxZ - worldMap.minZ).coerceAtLeast(1f)
        worldMap.roadSamples.filterIndexed { idx, _ -> idx % 2 == 0 }.map {
            Pair((it.x - worldMap.minX) / w, (it.z - worldMap.minZ) / h)
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xAA070C16))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(modifier = Modifier.size(sizeDp)) {
            val pad = 8f
            val uw = size.width - pad * 2f
            val uh = size.height - pad * 2f
            val path = Path()
            roadPathPoints.forEachIndexed { i, pt ->
                val sx = pad + pt.first * uw
                val sy = pad + (1f - pt.second) * uh
                if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
            }
            path.close()
            drawPath(path, color = Color.White.copy(alpha = 0.28f), style = Stroke(width = 7f, cap = StrokeCap.Round))
            drawPath(path, color = Color(0xFF94A3B8), style = Stroke(width = 3f, cap = StrokeCap.Round))

            val w = (worldMap.maxX - worldMap.minX).coerceAtLeast(1f)
            val h = (worldMap.maxZ - worldMap.minZ).coerceAtLeast(1f)

            // Traffic dots
            for (dot in hud.trafficDots) {
                val tx = pad + ((dot.x - worldMap.minX) / w) * uw
                val ty = pad + (1f - (dot.z - worldMap.minZ) / h) * uh
                drawCircle(color = SolarAmber.copy(alpha = 0.85f), radius = 3.2f, center = Offset(tx, ty))
            }

            // Player directional chevron
            val px = pad + ((hud.playerX - worldMap.minX) / w) * uw
            val py = pad + (1f - (hud.playerZ - worldMap.minZ) / h) * uh
            val deg = (hud.playerHeadingRad * 57.29578f)
            rotate(degrees = deg, pivot = Offset(px, py)) {
                val tri = Path().apply {
                    moveTo(px, py - 8f)
                    lineTo(px + 5.5f, py + 6f)
                    lineTo(px, py + 3f)
                    lineTo(px - 5.5f, py + 6f)
                    close()
                }
                drawPath(tri, color = if (hud.isNitroActive) NitroCyan else ApexCrimson)
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = hud.activeZone,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = PureWhite
        )
    }
}

@Composable
fun StatBarRow(label: String, value: Float, color: Color) {
    Column(modifier = Modifier.padding(vertical = 3.dp)) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.width(220.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MutedText)
            Text("${(value * 100).toInt()}", style = MaterialTheme.typography.labelSmall, color = PureWhite)
        }
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .width(220.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.14f))
        ) {
            Box(
                modifier = Modifier
                    .width(220.dp * value.coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.7f), color)))
            )
        }
    }
}
