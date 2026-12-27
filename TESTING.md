# Testing

## Automated tests

`./gradlew test` covers:

| Area | Where |
|---|---|
| Lobby, rounds, scoring, roles, pause, reconnecting, restore, duplicate messages, registration | `GameSessionTest` |
| Message round trips, garbage, newer fields | `ProtocolTest` |
| Full three-device session over real sockets, host restart, removal, foreign web pages | `NetworkTest` |
| Every generated ball section can be solved, by drag and by tilt; gates hold | `CourseTest` |
| Ball ownership and transfer, duplicates, leaving devices | `RollingBallTest` |
| Orchestra sequences for 1 to 20 devices and all difficulties | `OrchestraTest` |
| Animal Chaos scoring, rotation, hidden answers | `AnimalChaosTest` |
| Sounds are valid and audible | `SynthTest` |
| Browser and Android texts are complete, tilt direction in all rotations | `WebTextsTest`, `AppTest` |

## Actually performed on 27 December 2026

Environment: Linux, Android 9 emulator (API 28, software rendering), Chromium with iPhone 13 emulation. **No physical phone was used.**

- [x] All automated tests
- [x] App installs and starts, German and English
- [x] Android host and one browser guest: complete session of all three games
- [x] Two browser guests: complete session of all four games, including a page reload in the middle
- [x] Guest joining in the middle of a game, guest leaving in the middle of a game
- [x] Android as guest: joins by address, shows the interruption when the host disappears
- [x] Host app in the background: game pauses and continues on return
- [x] Host app killed: "Continue game" restores the round
- [x] Practice mode with two partners (first section of Rolling Ball)
- [x] Ball by tilt (simulated sensor) and by finger
- [x] Font size 150 %, portrait and landscape (home screen, waiting screen)

Added for 0.1.1:

- [x] App against app on two emulators: joining by address, and finding and joining through the direct search. The emulators share no Wi-Fi, so the host's neighbouring address was simulated by a forwarding rule
- [x] Search running for over a minute without a crash

## Not tested yet

These need real phones:

- [ ] Automatic discovery in a real Wi-Fi. **Version 0.1.0 failed here: two Android phones could not join each other.** 0.1.1 adds a direct search; it still has to be confirmed on those phones
- [ ] Safari on a real iPhone: joining by QR code, sound, speech, locking and unlocking
- [ ] Phone hotspot, and Wi-Fi without internet access
- [ ] Sound quality, volume and speech (the emulator ran without audio)
- [ ] How tilting feels
- [ ] Android versions other than 9, tablets, TalkBack
- [ ] Incoming call during a game
- [ ] More than three devices at once
- [ ] Children and grandparents

## Manual test plan

Tick off with at least two phones, better one Android host, one Android guest and one iPhone.

1. **Joining.** All in the same Wi-Fi. The host's game appears on the Android guest within ten seconds. The iPhone joins by QR code. Room number works too.
2. **Sharing.** Set one phone to three people. Each round names another person.
3. **Complete session.** Play three rounds. Every phone shows the same total at the end.
4. **Rolling Ball.** Tilt while sitting and standing. "Reset" takes the current posture as level. Switch to finger and back. Turn the phone sideways.
5. **Orchestra.** Each phone plays its own notes in the demonstration. Sound follows the finger without a noticeable delay.
6. **Interruptions.** Turn off Wi-Fi on a guest for 20 seconds. Lock the iPhone. Call the host. Close the host app and continue the game.
7. **Host leaves.** Guests see a clear message and get back to the start.
8. **Hotspot.** Turn off mobile data on the host, turn on its hotspot, repeat step 1.
9. **Missing features.** A phone without motion sensor uses the finger. A phone without a voice shows a note in the settings and stays playable.
10. **Old and small phones.** Large font, small screen, Android 8.
11. **TalkBack.** Join, get ready, answer in Animal Chaos.
