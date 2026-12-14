package ca.saboor.larpdot.ui.overlay

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.LocalIslandStill
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class Cinder(val origin: Float, val drift: Float, val lift: Float, val phase: Float, val cycles: Int)
private val cinders = Random(71).run {
    List(16) { Cinder(nextFloat() * 16f - 8f, nextFloat() * 26f - 6f,
        28f + nextFloat() * 29f, nextFloat(), nextInt(5, 10)) }
}
private val stars = listOf(Offset(.06f, .32f), Offset(.18f, .15f), Offset(.27f, .47f),
    Offset(.37f, .08f), Offset(.51f, .26f), Offset(.72f, .12f), Offset(.84f, .42f),
    Offset(.94f, .22f), Offset(.88f, .65f))

@Composable
internal fun CampfireScene(modifier: Modifier = Modifier) {
    val phase = if (LocalIslandReducedMotion.current || LocalIslandStill.current) null else
        rememberInfiniteTransition(label = "campfire").animateFloat(0f, 1f,
            infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "fire and ash")
    Spacer(modifier.drawWithCache {
        // One scale for both axes keeps the fire's shape on narrow islands and at large font sizes.
        val unit = minOf(1.dp.toPx(), size.width / 68f, size.height / 84f)
        val path = Path()
        val outer = Brush.verticalGradient(listOf(Color(0xFFFFA640), Color(0xFFE45423)), startY = -43f, endY = 0f)
        val inner = Brush.verticalGradient(listOf(Color(0xFFFFE29B), Color(0xFFFF992C)), startY = -30f, endY = 0f)
        val coal = Color(0xFF633C31)
        val hot = Color(0xFFFFB05A)
        val ash = Color(0xFFA99E94)
        onDrawBehind {
            if (unit <= 0f) return@onDrawBehind
            val cycle = phase?.value ?: .28f
            val angle = cycle * (2 * PI).toFloat()
            stars.forEachIndexed { i, star ->
                val shimmer = .59f + .26f * sin(angle * (3 + i % 4) + i * 2.7f)
                val center = Offset(size.width * star.x, size.height * star.y)
                val r = unit * if (i % 3 == 1) 1.45f else .8f
                drawCircle(Color(0xFFFFE7BD), r, center, alpha = shimmer)
                if (i % 3 == 1) {
                    drawLine(Color.White, center - Offset(0f, r * 2), center + Offset(0f, r * 2), unit * .7f, alpha = shimmer)
                    drawLine(Color.White, center - Offset(r * 1.8f, 0f), center + Offset(r * 1.8f, 0f), unit * .7f, alpha = shimmer)
                }
            }
            withTransform({
                translate(size.width * .5f, size.height - 9f * unit)
                scale(unit, unit, Offset.Zero)
            }) {
                val sway = sin(angle * 17) * 2.4f + sin(angle * 29) * 1.1f
                val flicker = sin(angle * 21 + .7f) * 2.8f
                path.reset()
                path.moveTo(-14f, -3f)
                path.cubicTo(-21f, -13f, -8f, -23f, -13f + sway, -31f + flicker)
                path.cubicTo(-7f, -29f, -8f, -23f, -6f, -21f)
                path.cubicTo(-5f, -30f, 6f + sway, -34f, 1f + sway, -46f + flicker)
                path.cubicTo(13f + sway, -36f, 6f, -24f, 10f, -20f)
                path.cubicTo(13f, -22f, 15f, -26f, 14f - sway, -29f)
                path.cubicTo(24f, -12f, 15f, -1f, 6f, 0f)
                path.cubicTo(0f, 2f, -9f, 2f, -14f, -3f)
                path.close()
                drawPath(path, outer)
                path.reset()
                path.moveTo(-8f, -2f)
                path.cubicTo(-13f, -11f, -5f, -15f, -6f - sway, -22f)
                path.cubicTo(-2f, -20f, -3f, -15f, -1f, -13f)
                path.cubicTo(0f, -21f, 5f + sway, -24f, 4f + sway, -30f - flicker)
                path.cubicTo(12f, -18f, 6f, -14f, 10f, -10f)
                path.cubicTo(13f, -3f, 3f, 2f, -8f, -2f)
                path.close()
                drawPath(path, inner)
                drawLine(coal, Offset(-17f, 2f), Offset(16f, -4f), 5f, StrokeCap.Round)
                drawLine(Color(0xFF9E6646), Offset(-15f, -4f), Offset(15f, 3f), 5f, StrokeCap.Round)
                drawLine(hot, Offset(-9f, -3.5f), Offset(7f, .4f), 1f, StrokeCap.Round)

                for ((i, cinder) in cinders.withIndex()) {
                    val age = (cycle * cinder.cycles + cinder.phase) % 1f
                    val turn = age * 11f + cinder.phase * 6f
                    val x = cinder.origin + age * cinder.drift + sin(turn) * age * 5f
                    val y = -19f - cinder.lift * age
                    val edge = Offset(cos(turn) * 1.05f, sin(turn) * 1.6f)
                    val opacity = (age * 9f).coerceAtMost(1f) * (1f - age)
                    val color = androidx.compose.ui.graphics.lerp(hot, ash, (age * 1.7f).coerceAtMost(1f))
                    drawLine(color, Offset(x, y) - edge, Offset(x, y) + edge,
                        if (i % 3 == 0) 1.5f else .9f, StrokeCap.Round, alpha = opacity)
                }
            }
        }
    })
}
