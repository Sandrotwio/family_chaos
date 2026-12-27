package family.chaos.networking

import family.chaos.engine.HostCommand
import family.chaos.engine.MinigameRegistry
import family.chaos.games.animal.AnimalChaos
import family.chaos.games.ball.RollingBall
import family.chaos.games.orchestra.Freestyle
import family.chaos.games.orchestra.Orchestra
import family.chaos.protocol.Difficulty
import family.chaos.protocol.GameConfig
import family.chaos.protocol.GameMode
import family.chaos.protocol.PauseReason
import kotlinx.coroutines.runBlocking

val allGames = MinigameRegistry(listOf(RollingBall(), AnimalChaos(), Orchestra(), Freestyle()))

/** Real host without a phone, driven from the keyboard. Open http://localhost:8787 in several windows. */
fun main() = runBlocking {
    val host = GameHost(allGames, "Dev", hostPlays = false)
    host.start()
    println("listening")
    var config = GameConfig(games = listOf("rollingball", "animalchaos", "orchestra"))
    while (true) {
        val words = readlnOrNull()?.trim()?.split(" ") ?: break
        when (words[0]) {
            "games" -> config = config.copy(games = words.drop(1), rounds = words.size - 1).also { host.command(HostCommand.Configure(it)) }
            "difficulty" -> config = config.copy(difficulty = Difficulty.valueOf(words[1])).also { host.command(HostCommand.Configure(it)) }
            "mode" -> config = config.copy(mode = GameMode.valueOf(words[1])).also { host.command(HostCommand.Configure(it)) }
            "bot" -> host.command(HostCommand.AddBot)
            "start" -> host.command(HostCommand.Start)
            "begin" -> host.command(HostCommand.Begin)
            "next" -> host.command(HostCommand.Next)
            "skip" -> host.command(HostCommand.Skip)
            "repeat" -> host.command(HostCommand.Repeat)
            "pause" -> host.command(HostCommand.Pause(PauseReason.HOST))
            "resume" -> host.command(HostCommand.Resume)
            "lobby" -> host.command(HostCommand.BackToLobby)
            "quit" -> break
        }
    }
    host.stop()
}
