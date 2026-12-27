package family.chaos.platform

import android.content.Context
import android.util.AtomicFile
import family.chaos.engine.SessionState
import family.chaos.protocol.Phase
import family.chaos.protocol.Protocol
import java.io.File
import java.io.IOException

/** Keeps the running game on disk, so a call or a crash on the host does not end the evening. */
class SavedSession(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "session.json"))

    @Synchronized
    fun save(state: SessionState) {
        if (state.phase == Phase.LOBBY || state.phase == Phase.FINAL) return clear()
        val out = try { file.startWrite() } catch (_: IOException) { return }
        try {
            out.write(Protocol.json.encodeToString(SessionState.serializer(), state).toByteArray())
            file.finishWrite(out)
        } catch (_: IOException) {
            file.failWrite(out)
        }
    }

    /** The unfinished game, unless it is from another day or another app version. */
    @Synchronized
    fun load(): SessionState? {
        if (System.currentTimeMillis() - file.baseFile.lastModified() > MAX_AGE_MS) return null
        return try {
            Protocol.json.decodeFromString(SessionState.serializer(), file.readFully().decodeToString())
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    @Synchronized
    fun clear() = file.delete()

    private companion object {
        const val MAX_AGE_MS = 3 * 60 * 60 * 1000L
    }
}
