# Architecture

## Overview

```
 Android host phone                                   other phones
┌───────────────────────────────────────┐
│ app (Compose UI) ── LocalConnection ─┐│
│                                      ▼│   WebSocket   ┌──────────────────────────┐
│            GameHost ── GameSession    │◄─────────────►│ app: GameClient          │
│               │         └ Minigames   │               └──────────────────────────┘
│               └ web server :8787 ─────┼──── HTTP ────►┌──────────────────────────┐
└───────────────────────────────────────┘◄─ WebSocket ─►│ browser (iPhone): app.js │
                                                        └──────────────────────────┘
```

The host decides everything. A device sends what somebody did, and gets back a complete `Snapshot` of what it should show.
Full snapshots instead of differences make reconnecting trivial: the next snapshot is always enough.

| Module | Content | Android? |
|---|---|---|
| `core/protocol` | Messages, `Snapshot`, version | no |
| `core/gameengine` | `Minigame` contract, `GameSession` (lobby, rounds, scoring, roles, pause) | no |
| `core/audio` | `Synth`: all sounds computed from formulas | no |
| `core/networking` | `GameHost` (Ktor server), `GameClient`, browser client in `resources/web` | no |
| `games/*` | Rules of each minigame | no |
| `app` | Compose screens, `AppModel`, sensors, speech, sound output, mDNS, settings | yes |

## Decisions

- **Browser client for iPhones.** The family has iPhones, and a native iOS app would need a second code base, a Mac and Apple's signing.
  The host serves a small page with no dependencies. It speaks the same protocol, so the engine does not know the difference.
- **Per-device views.** `Minigame.view()` decides what each device sees. The answer in Animal Chaos never reaches a guesser before it is revealed.
- **The ball is simulated only on the phone that owns it.** The host checks a transfer: right owner, right section, all gates open, not already moved.
  The owner repeats its request every second, and the section number makes repeats harmless.
- **Sequence numbers** per device drop duplicates; the **stage number** drops actions that belong to an earlier round.
- **Game time** advances only while playing. Demonstrations continue where they were after a pause or restart.
- **One device is one team.** Several people on one device take turns, and the screen names whose turn it is.
- **Fewer modules than suggested.** The Android-only parts are packages in `app`. Splitting them would add build files without a benefit yet.
- **Emoji as pictures.** Known to everybody, sharp at any size, no licences. Only emoji that Android 8 has are used;
  tambourine, xylophone and triangle are drawn as vectors.
- **No clock synchronisation.** The host announces each demonstration note, which is accurate enough in a Wi-Fi.

### Differences from the original brief

| Brief | Now | Why |
|---|---|---|
| Microphone mode in Animal Chaos | Left out | Everybody is in the same room and hears the sound anyway. The app needs no microphone permission. |
| Waiting devices only show a waiting state | They open gates | Otherwise most of the family only watches. |
| Unlimited attempts in Animal Chaos | 3 stars at first try, then 2, then 1 | With four pictures everybody would otherwise always score the same. |
| Rhythm challenge (optional) | Left out | Not needed for the MVP. |
| Time challenge in Rolling Ball (optional) | Left out of the screens | The host measures the time (`BallView.seconds`), no screen shows it yet. |
| Teams of several devices | One device per team | Simpler lobby; sharing a device already mixes generations. |

### Target Android version

`targetSdk` is 36. Apps targeting 37 (Android 17) must request the runtime permission `ACCESS_LOCAL_NETWORK` for local traffic
([Android documentation](https://developer.android.com/privacy-and-security/local-network-permission)).
Before raising the target, add that request to "Create game" and "Join game". Google Play demands newer targets over time, so this comes before a Play release.

## Reliability

- Heartbeat every 4 s; after 12 s of silence a device counts as away. The game goes on without it: the ball moves on, instruments are handed over, gates open.
- Devices return to their seat with a secret token. The browser keeps it for the tab, the app in memory.
- The host saves the game once per second to a private file. After a crash the home screen offers **Continue game** for three hours.
- Leaving the app on the host pauses the game for everybody and continues it on return.

## Security

Good enough for a living room, not for a hostile network:

- Traffic is **not encrypted**. Somebody in the same Wi-Fi could read it. It holds team names, avatars and game moves only.
- Anybody in the same Wi-Fi can join. The host sees every device in the lobby and can remove it.
- Messages are limited in size and rate, and anything unknown is ignored. Only the host phone itself can give host commands; they do not exist in the network protocol.
- Web pages from elsewhere cannot connect through a visitor's browser, because the origin is checked.
- The server serves a fixed list of files and runs only during a game.
- Permissions: internet (for local sockets), network state and multicast (for discovery). No microphone, camera, location or contacts.

## Known limitations

- The browser version needs iOS 16 or newer.
- An iPhone cannot host. The browser has no motion control, no vibration, and cannot stop the screen from locking.
  After unlocking it reconnects by itself; a longer auto-lock time helps.
- Many guest networks block traffic between phones. A hotspot solves that.
- If the host phone stays in the background for long, Android may freeze the app. Guests then see "Connection interrupted" until it returns.
- If a guest's *app* is closed completely, it joins again as a new device.
- Games are found in two ways: mDNS, and `LanScan`, which asks the neighbouring addresses (/24) directly because many routers swallow multicast. Neither works when the Wi-Fi isolates its devices.
- The room number assumes a common home network (/24). Otherwise the full address works.
- If the host leaves for good, the game ends; there is no host migration.
