# Progress

State: 27 December 2026, version 0.1.0. All six phases of the brief are implemented; see TESTING.md for what still needs real phones.

## Next steps

1. Play with the family on real phones and go through the manual test plan.
2. Tune by feel: `BallPhysics` (`TILT_GAIN`, `FRICTION`, mirrored in `web/ball.js`), `Course` (gaps), `Orchestra` (tempo, lengths).

## Before a Play Store release

- Request `ACCESS_LOCAL_NETWORK` and raise `targetSdk` to 37 (see ARCHITECTURE.md).
- Signing key, app bundle, R8 with rules for Ktor and serialization, store graphics.
- Privacy policy and the questionnaire for apps that address children.
- Check that the name "Family Chaos" is free.

## Ideas

- Show the time challenge in Rolling Ball on Hard.
- Rhythm challenge in the orchestra.
- Raise `Protocol.VERSION` with every incompatible message change.
