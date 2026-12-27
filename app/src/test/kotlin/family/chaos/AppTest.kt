package family.chaos

import android.view.Surface
import family.chaos.platform.Tilt
import family.chaos.ui.games.gameUis
import org.junit.Assert.assertEquals
import org.junit.Test

class AppTest {
    @Test
    fun `every registered minigame has a screen`() {
        assertEquals(minigames.all.map { it.id }.toSet(), gameUis.keys)
    }

    /** Lowering an edge of the phone must roll the ball towards that edge, however the phone is turned. */
    @Test
    fun `ball rolls towards the lowered edge in every rotation`() {
        val right = 3f to 0f
        val down = 0f to 3f
        fun same(expected: Pair<Float, Float>, x: Float, y: Float, rotation: Int) {
            val (r, d) = Tilt.onScreen(x, y, rotation)
            assertEquals(expected.first, r, 0.001f)
            assertEquals(expected.second, d, 0.001f)
        }
        // Upright: right edge down pushes against -x, bottom edge down against +y.
        same(right, -3f, 0f, Surface.ROTATION_0)
        same(down, 0f, 3f, Surface.ROTATION_0)
        // Turned left: the phone's top is the left edge, its right side is the top edge.
        same(right, 0f, 3f, Surface.ROTATION_90)
        same(down, 3f, 0f, Surface.ROTATION_90)
        same(right, 3f, 0f, Surface.ROTATION_180)
        same(down, 0f, -3f, Surface.ROTATION_180)
        same(right, 0f, -3f, Surface.ROTATION_270)
        same(down, -3f, 0f, Surface.ROTATION_270)
    }
}
