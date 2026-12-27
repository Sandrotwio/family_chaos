"use strict";
const TEXTS = {
  de: {
    join: "Mitspielen", welcome: "Willkommen beim Familienspiel!", name: "Teamname", people: "Wie viele spielen an diesem Handy?",
    ready: "Bereit", isReady: "Bereit! Gleich gehts los", teams: "Mitspieler", waitHost: "Gleich gehts weiter …",
    waitStart: "Das Spiel startet auf dem Haupthandy.", person: "Jetzt ist Person {0} dran. Gebt das Handy weiter!",
    away: "kurz weg", practice: "Übungspartner", howto: "Nochmals vorlesen", soundOff: "Ton ausschalten", soundOn: "Ton einschalten",
    paused: "Pause", pausedText: "Kurze Pause. Gleich gehts weiter.", hostAway: "Das Haupthandy ist kurz beschäftigt.",
    lost: "Verbindung unterbrochen", lostText: "Dieses Handy verbindet sich gleich wieder. Ist es noch im gleichen WLAN?",
    closed: "Das Spiel ist beendet.", removed: "Dieses Handy wurde aus dem Spiel entfernt.", full: "Das Spiel ist schon voll.",
    version: "Das Haupthandy hat eine andere Version. Lade die Seite neu.", again: "Nochmals verbinden",
    makeSound: "Mach dieses Geräusch!", otherPicture: "Anderes Bild", showAnswer: "Auflösen", next: "Weiter",
    whatIsIt: "Was hörst du?", listenTo: "{0} macht ein Geräusch.", solvedWait: "Richtig! Warte kurz auf die anderen.",
    itWas: "Das war es!", guessed: "{0} von {1} haben es erraten",
    dragBall: "Ziehe die Kugel ins Loch!", waitGate: "Ein Tor ist noch zu. Ruf den Helfern zu!", ballAt: "Die Kugel ist bei {0}.",
    openGate: "Tor öffnen!", gateOpen: "Tor ist offen. Danke!", comingNext: "Du bist als Nächstes dran!", resetBall: "Kugel zurücksetzen",
    listen: "Hört gut zu!", yourTurn: "Du bist dran!", playNow: "Spielt die Melodie nach!", others: "Jetzt spielt jemand anderes.",
    listenAgain: "Nochmals anhören", bravo: "Bravo!", freestyle: "Spielt, was euch gefällt!", finish: "Fertig",
    roundDone: "Gut gemacht!", total: "Gemeinsam habt ihr {0} Sterne!", yourStars: "{0} von 3 Sternen", finalTitle: "Was für ein Team!",
    round: "Runde {0} von {1}",
    games: { animalchaos: "Tierisches Durcheinander", rollingball: "Die wandernde Kugel", orchestra: "Das verrückte Orchester", freestyle: "Freies Musizieren" },
    how: {
      animalchaos: "Ein Team sieht ein Bild und macht das Geräusch. Alle anderen tippen auf das richtige Bild.",
      rollingball: "Ziehe die Kugel mit dem Finger ins Loch. Dann rollt sie zum nächsten Handy. Wer wartet, öffnet die Tore.",
      orchestra: "Hört gut zu. Dann spielt ihr die Melodie gemeinsam nach.",
      freestyle: "Jedes Handy ist ein Instrument. Spielt, was euch gefällt.",
    },
    instruments: { DRUM: "Trommel", PIANO: "Klavier", BELL: "Glocke", TAMBOURINE: "Tamburin", XYLOPHONE: "Xylofon", TRIANGLE: "Triangel" },
    prompts: {
      COW: "Kuh", PIG: "Schwein", HORSE: "Pferd", SHEEP: "Schaf", ROOSTER: "Hahn", DUCK: "Ente", LION: "Löwe", MONKEY: "Affe", ELEPHANT: "Elefant",
      WOLF: "Wolf", OWL: "Eule", DOG: "Hund", CAT: "Katze", FROG: "Frosch", BEE: "Biene", SNAKE: "Schlange", MOUSE: "Maus", TRAIN: "Zug",
      AMBULANCE: "Krankenwagen", MOTORBIKE: "Motorrad", HELICOPTER: "Helikopter", TRACTOR: "Traktor", CAR: "Auto", ALARM_CLOCK: "Wecker",
      PHONE: "Telefon", BELL: "Glocke", DRUM: "Trommel", TRUMPET: "Trompete", BABY: "Baby",
    },
    achievements: { ANIMAL_EXPERTS: "Tierexperten", BALL_MASTERS: "Kugelmeister", FAMILY_ORCHESTRA: "Familienorchester", PERFECT_TEAMWORK: "Perfektes Teamwork", EVERYONE_PARTICIPATED: "Alle haben mitgemacht" },
    avatars: ["Fuchs", "Bär", "Panda", "Hase", "Koala", "Tiger", "Pinguin", "Schildkröte", "Krake", "Schmetterling", "Wal", "Delfin", "Marienkäfer", "Eichhörnchen", "Hamster", "Krabbe", "Küken", "Einhorn", "Schnecke", "Fisch"],
  },
  en: {
    join: "Join in", welcome: "Welcome to the family game!", name: "Team name", people: "How many people share this phone?",
    ready: "Ready", isReady: "Ready! Starting soon", teams: "Players", waitHost: "Just a moment …",
    waitStart: "The game starts on the main phone.", person: "Person {0} is next. Pass the phone on!",
    away: "away", practice: "Practice partner", howto: "Read it again", soundOff: "Turn sound off", soundOn: "Turn sound on",
    paused: "Break", pausedText: "Short break. Back in a moment.", hostAway: "The main phone is busy for a moment.",
    lost: "Connection interrupted", lostText: "This phone will reconnect by itself. Is it still in the same Wi-Fi?",
    closed: "The game has ended.", removed: "This phone was removed from the game.", full: "The game is already full.",
    version: "The main phone has a different version. Reload this page.", again: "Connect again",
    makeSound: "Make this sound!", otherPicture: "Another picture", showAnswer: "Show answer", next: "Next",
    whatIsIt: "What do you hear?", listenTo: "{0} is making a sound.", solvedWait: "Correct! Wait for the others.",
    itWas: "That was it!", guessed: "{0} of {1} guessed it",
    dragBall: "Drag the ball into the hole!", waitGate: "A gate is still closed. Call your helpers!", ballAt: "The ball is with {0}.",
    openGate: "Open the gate!", gateOpen: "The gate is open. Thank you!", comingNext: "You are next!", resetBall: "Reset the ball",
    listen: "Listen carefully!", yourTurn: "It is your turn!", playNow: "Play the melody!", others: "Somebody else is playing now.",
    listenAgain: "Listen again", bravo: "Bravo!", freestyle: "Play whatever you like!", finish: "Done",
    roundDone: "Well done!", total: "Together you have {0} stars!", yourStars: "{0} of 3 stars", finalTitle: "What a team!",
    round: "Round {0} of {1}",
    games: { animalchaos: "Animal Chaos", rollingball: "Rolling Ball", orchestra: "Crazy Orchestra", freestyle: "Free Play" },
    how: {
      animalchaos: "One team sees a picture and makes the sound. Everybody else taps the right picture.",
      rollingball: "Drag the ball into the hole with your finger. Then it rolls to the next phone. If you are waiting, you open the gates.",
      orchestra: "Listen carefully. Then play the melody together.",
      freestyle: "Every phone is an instrument. Play whatever you like.",
    },
    instruments: { DRUM: "Drum", PIANO: "Piano", BELL: "Bell", TAMBOURINE: "Tambourine", XYLOPHONE: "Xylophone", TRIANGLE: "Triangle" },
    prompts: {
      COW: "Cow", PIG: "Pig", HORSE: "Horse", SHEEP: "Sheep", ROOSTER: "Rooster", DUCK: "Duck", LION: "Lion", MONKEY: "Monkey", ELEPHANT: "Elephant",
      WOLF: "Wolf", OWL: "Owl", DOG: "Dog", CAT: "Cat", FROG: "Frog", BEE: "Bee", SNAKE: "Snake", MOUSE: "Mouse", TRAIN: "Train",
      AMBULANCE: "Ambulance", MOTORBIKE: "Motorbike", HELICOPTER: "Helicopter", TRACTOR: "Tractor", CAR: "Car", ALARM_CLOCK: "Alarm clock",
      PHONE: "Telephone", BELL: "Bell", DRUM: "Drum", TRUMPET: "Trumpet", BABY: "Baby",
    },
    achievements: { ANIMAL_EXPERTS: "Animal Experts", BALL_MASTERS: "Ball Masters", FAMILY_ORCHESTRA: "Family Orchestra", PERFECT_TEAMWORK: "Perfect Teamwork", EVERYONE_PARTICIPATED: "Everyone Participated" },
    avatars: ["Fox", "Bear", "Panda", "Rabbit", "Koala", "Tiger", "Penguin", "Turtle", "Octopus", "Butterfly", "Whale", "Dolphin", "Ladybird", "Squirrel", "Hamster", "Crab", "Chick", "Unicorn", "Snail", "Fish"],
  },
};
const AVATARS = ["🦊", "🐻", "🐼", "🐰", "🐨", "🐯", "🐧", "🐢", "🐙", "🦋", "🐳", "🐬", "🐞", "🐿️", "🐹", "🦀", "🐥", "🦄", "🐌", "🐠"];
const PICTURES = {
  COW: "🐮", PIG: "🐷", HORSE: "🐴", SHEEP: "🐑", ROOSTER: "🐓", DUCK: "🦆", LION: "🦁", MONKEY: "🐵", ELEPHANT: "🐘", WOLF: "🐺", OWL: "🦉",
  DOG: "🐶", CAT: "🐱", FROG: "🐸", BEE: "🐝", SNAKE: "🐍", MOUSE: "🐭", TRAIN: "🚂", AMBULANCE: "🚑", MOTORBIKE: "🏍️", HELICOPTER: "🚁",
  TRACTOR: "🚜", CAR: "🚗", ALARM_CLOCK: "⏰", PHONE: "☎️", BELL: "🔔", DRUM: "🥁", TRUMPET: "🎺", BABY: "👶",
};
// Emoji lack these three, so they are drawn. The same shapes are in app/src/main/res/drawable.
const DRAWN = {
  TRIANGLE: '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M27,9L43,40L8,40L24,13" fill="none" stroke="#7C8CA0" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/><path d="M31,27L46,17" fill="none" stroke="#1B2A41" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/></svg>',
  TAMBOURINE: '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M7.5,24a16.5,16.5 0 1,0 33,0a16.5,16.5 0 1,0 -33,0z" fill="#F6E7C8" stroke="#C2662A" stroke-width="6" stroke-linecap="round" stroke-linejoin="round"/><path d="M36.9,24a3.6,3.6 0 1,0 7.2,0a3.6,3.6 0 1,0 -7.2,0z" fill="#FFC93C" stroke="#1B2A41" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/><path d="M28.65,38.29a3.6,3.6 0 1,0 7.2,0a3.6,3.6 0 1,0 -7.2,0z" fill="#FFC93C" stroke="#1B2A41" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/><path d="M12.15,38.29a3.6,3.6 0 1,0 7.2,0a3.6,3.6 0 1,0 -7.2,0z" fill="#FFC93C" stroke="#1B2A41" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/><path d="M3.9,24a3.6,3.6 0 1,0 7.2,0a3.6,3.6 0 1,0 -7.2,0z" fill="#FFC93C" stroke="#1B2A41" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/><path d="M12.15,9.71a3.6,3.6 0 1,0 7.2,0a3.6,3.6 0 1,0 -7.2,0z" fill="#FFC93C" stroke="#1B2A41" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/><path d="M28.65,9.71a3.6,3.6 0 1,0 7.2,0a3.6,3.6 0 1,0 -7.2,0z" fill="#FFC93C" stroke="#1B2A41" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/></svg>',
  XYLOPHONE: '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M4,17L44,21M4,33L44,29" fill="none" stroke="#1B2A41" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/><path d="M5,8h6v34h-6z" fill="#B8324F"/><path d="M13,10h6v30h-6z" fill="#E07A1F"/><path d="M21,12h6v26h-6z" fill="#FFC93C"/><path d="M29,14h6v22h-6z" fill="#1E7F5C"/><path d="M37,16h6v18h-6z" fill="#2F6DB5"/><path d="M34.6,8a3.4,3.4 0 1,0 6.8,0a3.4,3.4 0 1,0 -6.8,0z" fill="#1B2A41"/><path d="M38,8L22,2" fill="none" stroke="#1B2A41" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>',
};
const INSTRUMENTS = { DRUM: "🥁", PIANO: "🎹", BELL: "🔔", ...DRAWN };
const GAME_ICONS = { animalchaos: "🐮", rollingball: "🎱", orchestra: "🎶", freestyle: "🥁" };
const LANG = (navigator.language || "de").toLowerCase().startsWith("de") ? "de" : "en";
const T = TEXTS[LANG];
const fill = (text, ...values) => text.replace(/\{(\d)\}/g, (_, i) => values[i]);
