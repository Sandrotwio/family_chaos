# Family Chaos

**One room. Multiple phones. Three generations. One shared adventure.**

A party game for 2 to 20 people in the same room. One Android phone hosts the game, all others join over the local Wi-Fi.
No internet, no accounts, no ads, no tracking. German and English.

| Game | What happens |
|---|---|
| 🎱 Rolling Ball / Die wandernde Kugel | Tilt (or drag) the ball through your phone, then it rolls to the next one. Waiting phones open the gates. |
| 🐮 Animal Chaos / Tierisches Durcheinander | One team makes a sound, the others tap the right picture. |
| 🎶 Crazy Orchestra / Das verrückte Orchester | Every phone holds instruments. Listen, then play the melody together. |
| 🥁 Free Play / Freies Musizieren | The same instruments without a goal. |

## Play

1. Put all phones in the same Wi-Fi. A phone's hotspot works too; the host should then be the hotspot phone.
2. One **Android** phone taps **Create game**.
3. Everybody else joins:
   - Android with the app: **Join game**, then tap the game that appears, or type the room number.
   - No game appears? Guest networks often block connections between phones. Use the hotspot of the host phone.
   - **iPhone, or Android without the app:** scan the QR code on the host with the camera. The game opens in the browser.
4. The host taps **Start game**.

**Practise alone** adds two practice partners, so every game can be tried on a single phone.

An iPhone cannot be the host. In the browser the ball is moved with a finger, because browsers pass on motion data only on encrypted pages.

## Build

Needs JDK 21 and the Android SDK with platform 37.1. Android Studio installs the SDK by itself.

```bash
./gradlew :app:assembleDebug
```

The APK is then in `app/build/outputs/apk/debug/app-debug.apk`.

## Install

Copy the APK to the phone, open it and allow the installation, or with a cable and USB debugging:

```bash
./gradlew :app:installDebug
```

Android 8.0 or newer. Install the same version on all phones; different protocol versions refuse each other with a clear message.

## Test

```bash
./gradlew test
```

To try the browser version without any phone, start a host on the computer, open `http://localhost:8787` in several windows
and type commands such as `bot`, `start`, `next`, `quit` (see `DevHost.kt`):

```bash
./gradlew -q --console=plain :core:networking:devHost
```

## More

- [ARCHITECTURE.md](ARCHITECTURE.md): structure, decisions, security, known limitations
- [TESTING.md](TESTING.md): what was tested, what was not, and the manual test plan
- [docs/ADDING_MINIGAMES.md](docs/ADDING_MINIGAMES.md): how to add a game
- [PROGRESS.md](PROGRESS.md): state of the work for whoever continues
