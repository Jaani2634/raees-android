package com.raees.assistant

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Jarvis HUD, Jetpack Compose Canvas se bana hua hai.
 * CSS ya static drawable nahi, har frame Canvas par draw hota hai:
 * arc reactor, particles aur waveform, sab state ke hisab se.
 * View system wale ReactorView aur WaveformView abhi bhi maujood hain,
 * ye Compose wala HUD un ka naya design engine hai.
 */
enum class HudState {
    IDLE, LISTENING, SPEAKING, THINKING, STANDBY, EXECUTING;

    /** ReactorView ke ReactorState se map (STANDBY aur IDLE ek hi halat hain).
     * Step 7 (v0.1.9): EXECUTING ("Kar raha hun") ReactorView mein
     * THINKING jesa dikhta hai, kyunke ReactorState mein EXECUTING
     * nahi hai. */
    fun toReactorState(): ReactorView.ReactorState = when (this) {
        IDLE, STANDBY -> ReactorView.ReactorState.IDLE
        LISTENING -> ReactorView.ReactorState.LISTENING
        THINKING, EXECUTING -> ReactorView.ReactorState.THINKING
        SPEAKING -> ReactorView.ReactorState.SPEAKING
    }

    companion object {
        fun fromReactorState(state: ReactorView.ReactorState): HudState = when (state) {
            ReactorView.ReactorState.IDLE -> IDLE
            ReactorView.ReactorState.LISTENING -> LISTENING
            ReactorView.ReactorState.THINKING -> THINKING
            ReactorView.ReactorState.SPEAKING -> SPEAKING
        }
    }
}

private data class HudStyle(val speed: Float, val color: Color, val alt: Color, val amp: Float)

private fun styleFor(state: HudState): HudStyle = when (state) {
    HudState.IDLE, HudState.STANDBY -> HudStyle(0.25f, Color(0xFF00E5FF), Color(0xFFFFB300), 0.15f)
    HudState.LISTENING -> HudStyle(1.6f, Color(0xFFFFB300), Color(0xFF00E5FF), 0.55f)
    HudState.SPEAKING -> HudStyle(0.9f, Color(0xFF00E5FF), Color(0xFF22E584), 0.95f)
    HudState.THINKING -> HudStyle(2.4f, Color(0xFF7DD3FC), Color(0xFF00E5FF), 0.35f)
    HudState.EXECUTING -> HudStyle(2.0f, Color(0xFFFFB300), Color(0xFF22E584), 0.7f)
}

@Composable
fun RaeesReactorCanvas(state: HudState, modifier: Modifier = Modifier) {
    var timeMs by remember { mutableStateOf(0L) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { frame ->
                timeMs = frame / 1_000_000L
            }
        }
    }
    val style = styleFor(state)
    Canvas(modifier = modifier.size(220.dp)) {
        val t = timeMs / 1000f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = min(size.width, size.height) / 2f
        // Bahar wala dashed ring, ghoomta hua.
        rotate(degrees = t * 20f * style.speed, pivot = Offset(cx, cy)) {
            drawArc(
                color = style.color,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(cx - r + 4f, cy - r + 4f),
                size = androidx.compose.ui.geometry.Size((r - 4f) * 2f, (r - 4f) * 2f),
                style = Stroke(width = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(20f, 14f), 0f))
            )
        }
        // Tick ring, ulta ghoomta hua.
        rotate(degrees = -t * 40f * style.speed, pivot = Offset(cx, cy)) {
            for (i in 0 until 24) {
                val a = (i / 24f) * 2f * PI.toFloat()
                val r1 = r * 0.78f
                val r2 = r * 0.86f
                drawLine(
                    color = style.alt,
                    start = Offset(cx + cos(a) * r1, cy + sin(a) * r1),
                    end = Offset(cx + cos(a) * r2, cy + sin(a) * r2),
                    strokeWidth = 4f
                )
            }
        }
        // Core glow, radial gradient se.
        val pulse = 1f + sin(t * 2.4f) * 0.08f * (if (state == HudState.SPEAKING) 2f else 1f)
        val cr = r * 0.34f * pulse
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White, Color(0xFFA5F3FC), style.color, Color.Transparent),
                center = Offset(cx, cy),
                radius = cr
            ),
            radius = cr,
            center = Offset(cx, cy)
        )
    }
}

private data class Particle(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    var r: Float, var o: Float, var tw: Float
)

@Composable
fun RaeesParticlesCanvas(modifier: Modifier = Modifier) {
    var timeMs by remember { mutableStateOf(0L) }
    val parts = remember {
        List(70) {
            Particle(
                x = Random.nextFloat(), y = Random.nextFloat(),
                vx = (Random.nextFloat() - 0.5f) * 0.001f,
                vy = -(Random.nextFloat() * 0.0012f + 0.0003f),
                r = Random.nextFloat() * 3f + 1f,
                o = Random.nextFloat() * 0.5f + 0.15f,
                tw = Random.nextFloat() * 2f * PI.toFloat()
            )
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { frame ->
                timeMs = frame / 1_000_000L
            }
        }
    }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        for (p in parts) {
            p.x += p.vx
            p.y += p.vy
            p.tw += 0.02f
            if (p.y < 0f) { p.y = 1f; p.x = Random.nextFloat() }
            if (p.x < 0f) p.x = 1f
            if (p.x > 1f) p.x = 0f
            val alpha = (p.o * (0.7f + 0.3f * sin(p.tw))).coerceIn(0f, 1f)
            drawCircle(
                color = Color(0xFF00E5FF).copy(alpha = alpha),
                radius = p.r,
                center = Offset(p.x * w, p.y * h)
            )
        }
        for (a in parts.indices) {
            for (b in a + 1 until parts.size) {
                val pa = parts[a]
                val pb = parts[b]
                val dx = (pa.x - pb.x) * w
                val dy = (pa.y - pb.y) * h
                if (dx * dx + dy * dy < 100f * 100f) {
                    drawLine(
                        color = Color(0xFF00E5FF).copy(alpha = 0.08f),
                        start = Offset(pa.x * w, pa.y * h),
                        end = Offset(pb.x * w, pb.y * h),
                        strokeWidth = 1f
                    )
                }
            }
        }
    }
}

@Composable
fun RaeesWaveformCanvas(state: HudState, modifier: Modifier = Modifier) {
    var timeMs by remember { mutableStateOf(0L) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { frame ->
                timeMs = frame / 1_000_000L
            }
        }
    }
    val style = styleFor(state)
    Canvas(modifier = modifier) {
        val t = timeMs / 1000f
        val bars = 24
        val bw = size.width / bars
        for (i in 0 until bars) {
            val n = abs(sin(i * 0.9f + t * (2f + style.speed * 3f)) * 0.6f + sin(i * 0.37f - t * 1.7f) * 0.4f)
            val h = maxOf(6f, n * style.amp * size.height)
            val x = i * bw + 3f
            drawRect(
                color = if (i % 4 == 0) style.alt else style.color,
                topLeft = Offset(x, (size.height - h) / 2f),
                size = androidx.compose.ui.geometry.Size(bw - 6f, h)
            )
        }
    }
}
