# Adding a minigame

Engine and networking stay untouched.

1. **Rules.** Create `games/<name>` like `games/orchestra`, add it to `settings.gradle.kts`, and implement `Minigame<State, Action>`:
   - `State` and `Action` are `@Serializable`. The state holds everything, because the host saves it.
   - `reduce` returns the unchanged state for anything invalid. Never trust `from`: check that this device may do it.
   - `view` returns only what that device may know.
   - `onPlayersChanged` keeps the round finishable when somebody leaves.
   - `tick` may use `context.now`, which stands still during a pause.
   - `stars` gives 1 to 3, also for skipped rounds.
   - `botAction` lets practice partners play.
2. **Register.** Add it to `minigames` in `AppModel.kt`, to `allGames` in `DevHost.kt`, and as a dependency of `app` and of the tests in `core/networking`.
3. **Android screen.** Add a `GameUi` with name, instructions and a composable to `gameUis` in `GameUis.kt`, and the texts to both `strings.xml`.
4. **Browser screen.** Add a function to `games` in `web/app.js`, name and instructions to both languages in `web/texts.js`, an icon to `GAME_ICONS`, and what it says to `instruction()`.
5. **Tests.** `AppTest` and `WebTextsTest` fail if a screen or a text is missing. Test the rules themselves next to them.

Each game must work without reading, without sound and without a motion sensor, and nobody may be eliminated.
Clean-up happens by itself: a screen that uses sensors releases them in `onDispose`, see `BallScreen.kt`.
