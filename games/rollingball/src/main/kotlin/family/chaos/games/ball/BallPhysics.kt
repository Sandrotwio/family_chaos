package family.chaos.games.ball

import kotlin.math.hypot
import kotlin.math.min

/**
 * Moves the ball on the device that owns it. web/ball.js contains the same steps for browsers;
 * change both together.
 */
class BallPhysics(private val section: Section) {
    var x = section.startX
        private set
    var y = section.startY
        private set
    private var vx = 0f
    private var vy = 0f
    private var leftover = 0f

    var timeMs = 0L
        private set

    /** Impact speed of the hardest bump in the last [advance], for a soft knock sound. */
    var bump = 0f
        private set

    fun reset() {
        x = section.startX
        y = section.startY
        vx = 0f
        vy = 0f
    }

    /** [tiltX] and [tiltY] are gravity along the screen in m/s², right and down positive. */
    fun tilt(seconds: Float, tiltX: Float, tiltY: Float, closedGates: List<Box>) = advance(seconds, closedGates) {
        // A flat phone still jitters a little; ignore that.
        val ax = if (kotlin.math.abs(tiltX) < DEAD_ZONE) 0f else tiltX * TILT_GAIN
        val ay = if (kotlin.math.abs(tiltY) < DEAD_ZONE) 0f else tiltY * TILT_GAIN
        vx = (vx + ax * STEP) * FRICTION
        vy = (vy + ay * STEP) * FRICTION
    }

    /** The ball rolls towards the finger, but walls still stop it. Null means the finger is up. */
    fun drag(seconds: Float, fingerX: Float?, fingerY: Float?, closedGates: List<Box>) = advance(seconds, closedGates) {
        if (fingerX == null || fingerY == null) {
            vx *= 0.9f
            vy *= 0.9f
        } else {
            vx = (fingerX - x) * DRAG_GAIN
            vy = (fingerY - y) * DRAG_GAIN
        }
    }

    val atExit: Boolean get() = hypot(x - section.exitX, y - section.exitY) < section.exitRadius

    private inline fun advance(seconds: Float, closedGates: List<Box>, steer: () -> Unit) {
        bump = 0f
        leftover += min(seconds, 0.1f)
        while (leftover >= STEP) {
            leftover -= STEP
            timeMs += (STEP * 1000).toLong()
            steer()
            val speed = hypot(vx, vy)
            if (speed > section.maxSpeed) {
                vx *= section.maxSpeed / speed
                vy *= section.maxSpeed / speed
            }
            x += vx * STEP
            y += vy * STEP
            section.walls.forEach(::collide)
            closedGates.forEach(::collide)
            section.movers.forEach { collide(it.at(timeMs)) }
            edges()
        }
    }

    private fun collide(box: Box) {
        val r = section.radius
        val nearX = x.coerceIn(box.x, box.x + box.w)
        val nearY = y.coerceIn(box.y, box.y + box.h)
        val dx = x - nearX
        val dy = y - nearY
        val distance = hypot(dx, dy)
        if (distance >= r) return
        if (distance > 0.0001f) {
            push(dx / distance, dy / distance, r - distance)
        } else {
            // Centre inside the box: leave through the nearest long side.
            val up = y < box.y + box.h / 2
            push(0f, if (up) -1f else 1f, r + if (up) y - box.y else box.y + box.h - y)
        }
    }

    private fun push(nx: Float, ny: Float, depth: Float) {
        x += nx * depth
        y += ny * depth
        val into = vx * nx + vy * ny
        if (into < 0) {
            bump = maxOf(bump, -into)
            vx -= (1 + BOUNCE) * into * nx
            vy -= (1 + BOUNCE) * into * ny
        }
    }

    private fun edges() {
        val r = section.radius
        if (x < r) push(1f, 0f, r - x)
        if (x > WIDTH - r) push(-1f, 0f, x - WIDTH + r)
        if (y < r) push(0f, 1f, r - y)
        if (y > HEIGHT - r) push(0f, -1f, y - HEIGHT + r)
    }

    companion object {
        const val STEP = 0.008f
        const val FRICTION = 0.994f
        const val TILT_GAIN = 2.2f
        const val DRAG_GAIN = 6f
        const val BOUNCE = 0.3f
        const val DEAD_ZONE = 0.25f
    }
}
