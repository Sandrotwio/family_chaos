package family.chaos.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import family.chaos.R
import family.chaos.audio.Sound
import family.chaos.games.ball.BallAction
import family.chaos.games.ball.BallPhysics
import family.chaos.games.ball.BallView
import family.chaos.games.ball.Box as Wall
import family.chaos.games.ball.HEIGHT
import family.chaos.games.ball.Section
import family.chaos.games.ball.WIDTH
import family.chaos.platform.Tilt
import family.chaos.ui.BigButton
import family.chaos.ui.Body
import family.chaos.ui.CardBox
import family.chaos.ui.Emoji
import family.chaos.ui.Page
import family.chaos.ui.Palette
import family.chaos.ui.QuietButton
import family.chaos.ui.Title
import kotlin.math.min

@Composable
fun GameScope.BallScreen(v: BallView) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Way(v)
    val section = v.section
    if (v.mine && section != null) Playing(v, section, Modifier.weight(1f)) else Waiting(v)
}

/** All phones in the order the ball visits them. */
@Composable
private fun GameScope.Way(v: BallView) = Row(
    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    v.route.forEachIndexed { i, id ->
        Surface(
            shape = RoundedCornerShape(14.dp), color = if (i == v.index) Palette.sun else Palette.card,
            border = if (i == v.index) BorderStroke(4.dp, Palette.ink) else null,
            modifier = Modifier.size(48.dp).alpha(if (i < v.index) 0.45f else 1f),
        ) { Box(contentAlignment = Alignment.Center) { Emoji(device(id)?.avatar ?: "·", 26.dp) } }
    }
    Emoji("🏁", 30.dp, Modifier.align(Alignment.CenterVertically))
}

@Composable
private fun GameScope.Waiting(v: BallView) = Page(centered = true) {
    val you = snapshot.you
    val gate = v.gates.indexOfFirst { it.helper == you && it.taps > 0 }
    val opened = gate < 0 && v.gates.any { it.helper == you }
    Title(stringResource(R.string.ball_at, label(v.owner)))
    if (gate < 0) Emoji(if (opened) "🔓" else "👀", 96.dp)
    if (opened) Body(stringResource(R.string.gate_open))
    if (v.route.getOrNull(v.index + 1) == you) CardBox { Body("➡️ " + stringResource(R.string.coming_next), Modifier.fillMaxWidth()) }
    if (gate >= 0) {
        val taps = v.gates[gate].taps
        BigButton(stringResource(R.string.open_gate) + if (taps > 1) " ×$taps" else "", Modifier.heightIn(min = 160.dp), "🔑") {
            send(BallAction.serializer(), BallAction.TapGate(v.index, gate))
        }
    }
}

@Composable
private fun GameScope.Playing(v: BallView, section: Section, fieldModifier: Modifier) {
    val context = LocalContext.current
    val view = LocalView.current
    val tilt = remember { Tilt(context) { view.display?.rotation ?: 0 } }
    val touch = touchBall || !tilt.available
    val ball = remember(snapshot.stage, v.index) { BallPhysics(section) }
    var frame by remember { mutableLongStateOf(0) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    val closed = v.gates.filter { it.taps > 0 }
    val nowClosed by rememberUpdatedState(closed.map { it.box })
    val nowFrozen by rememberUpdatedState(frozen)
    val nowTouch by rememberUpdatedState(touch)

    val turn = stringResource(R.string.your_turn) + " " + stringResource(if (touch) R.string.drag_ball else R.string.tilt_ball)
    LaunchedEffect(v.index) { say(turn) }

    if (!touch && !frozen) {
        DisposableEffect(v.index) {
            tilt.start()
            onDispose { tilt.stop() }
        }
    }
    LaunchedEffect(ball) {
        var last = 0L
        var askedAt = 0L
        while (true) withFrameNanos { now ->
            val seconds = if (last == 0L) 0f else (now - last) / 1e9f
            last = now
            if (!nowFrozen) {
                if (nowTouch) ball.drag(seconds, finger?.x, finger?.y, nowClosed) else ball.tilt(seconds, tilt.right, tilt.down, nowClosed)
                if (ball.bump > 2.5f) play(Sound.KNOCK, (ball.bump / 10f).coerceAtMost(1f))
                // Repeats every second until the host has moved the ball on. The host counts it once.
                if (ball.atExit && nowClosed.isEmpty() && now - askedAt > 1_000_000_000L) {
                    askedAt = now
                    send(BallAction.serializer(), BallAction.Exit(v.index))
                }
            }
            frame = now
        }
    }

    Body(stringResource(if (closed.isNotEmpty()) R.string.wait_gate else if (touch) R.string.drag_ball else R.string.tilt_ball), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    val measurer = rememberTextMeasurer()
    val label = stringResource(if (touch) R.string.drag_ball else R.string.tilt_ball)
    Box(fieldModifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Canvas(
            Modifier.fillMaxSize().semantics { contentDescription = label }.pointerInput(Unit) {
                fun course(at: Offset): Offset {
                    val k = min(size.width / WIDTH, size.height / HEIGHT)
                    return Offset((at.x - (size.width - WIDTH * k) / 2) / k, (at.y - (size.height - HEIGHT * k) / 2) / k)
                }
                awaitEachGesture {
                    finger = course(awaitFirstDown().position)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.firstOrNull { it.pressed }?.let { finger = course(it.position); it.consume() }
                    } while (event.changes.any { it.pressed })
                    finger = null
                }
            },
        ) {
            frame // Reading it here redraws the canvas every frame without recomposing the screen.
            drawCourse(section, ball, closed.map { it.box to device(it.helper)?.avatar.orEmpty() }, measurer)
        }
    }
    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton(stringResource(R.string.reset_ball), Modifier.weight(1f), "🔄") {
            ball.reset()
            tilt.level()
        }
        if (tilt.available) {
            QuietButton(stringResource(if (touch) R.string.use_tilt else R.string.use_finger), Modifier.weight(1f), if (touch) "📱" else "👆") { setTouchBall(!touch) }
        }
    }
}

private fun DrawScope.drawCourse(section: Section, ball: BallPhysics, closed: List<Pair<Wall, String>>, measurer: TextMeasurer) {
    val k = min(size.width / WIDTH, size.height / HEIGHT)
    translate((size.width - WIDTH * k) / 2, (size.height - HEIGHT * k) / 2) {
        scale(k, Offset.Zero) {
            fun wall(b: Wall, color: Color, round: Float = 0.22f) = drawRoundRect(color, Offset(b.x, b.y), Size(b.w, b.h), CornerRadius(round))
            wall(Wall(0f, 0f, WIDTH, HEIGHT), Palette.card, 0.7f)
            val exit = Offset(section.exitX, section.exitY)
            drawCircle(Palette.leaf, section.exitRadius, exit)
            drawCircle(Palette.deepLeaf, section.exitRadius * 0.72f, exit)
            section.walls.forEach { wall(it, Palette.ink) }
            section.movers.forEach { wall(it.at(ball.timeMs), Palette.soft) }
            closed.forEach { wall(it.first, Palette.berry) }
            val at = Offset(ball.x, ball.y)
            drawCircle(Palette.ink, section.radius, at)
            drawCircle(Palette.sun, section.radius * 0.86f, at)
            drawCircle(Color.White, section.radius * 0.2f, at - Offset(section.radius * 0.3f, section.radius * 0.3f))
        }
        // Text is measured in pixels, so it stays outside the scaled part.
        closed.forEach { (box, helper) ->
            val text = measurer.measure("🔒$helper", TextStyle(fontSize = 22.sp))
            drawText(text, topLeft = Offset((box.x + box.w / 2) * k - text.size.width / 2f, box.y * k - text.size.height))
        }
    }
}
