"use strict";
const VERSION = 1;
const $ = (id) => document.getElementById(id);
const esc = (text) => String(text).replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

// ---- memory for this tab: lets the phone return to its seat after a reload ----
const memory = {
  get seat() { try { return JSON.parse(sessionStorage.getItem("seat")); } catch { return null; } },
  set seat(value) { try { value ? sessionStorage.setItem("seat", JSON.stringify(value)) : sessionStorage.removeItem("seat"); } catch { /* private mode */ } },
};

// ---- sound and speech ----
const audio = {
  context: null, buffers: {}, on: true,
  // Phones allow sound only after a tap, so this runs from the join button.
  async unlock() {
    if (!this.context) {
      this.context = new (window.AudioContext || window.webkitAudioContext)();
      for (const name of ["drum", "piano", "bell", "tambourine", "xylophone", "triangle", "good", "try_again", "transfer", "celebrate"]) {
        fetch(`/web/${name}.wav`).then((r) => r.arrayBuffer())
          .then((data) => new Promise((ok, no) => this.context.decodeAudioData(data, ok, no)))
          .then((buffer) => { this.buffers[name] = buffer; }).catch(() => {});
      }
      speak(" ");
    }
    if (this.context.state !== "running") this.context.resume();
  },
  play(name) {
    const buffer = this.buffers[name.toLowerCase()];
    if (!this.on || !buffer) return;
    const source = this.context.createBufferSource();
    source.buffer = buffer; source.connect(this.context.destination); source.start();
  },
};
function speak(text) {
  if (!window.speechSynthesis || !audio.on) return;
  speechSynthesis.cancel();
  const words = new SpeechSynthesisUtterance(text);
  words.lang = LANG === "de" ? "de-DE" : "en-GB"; words.rate = 0.95;
  speechSynthesis.speak(words);
}

// ---- connection ----
let socket = null, seq = 0, snap = null, lastHeard = 0, joined = false, ended = null, retry = null;
function connect() {
  clearTimeout(retry);
  if (socket) { socket.onclose = null; socket.close(); }
  const mine = socket = new WebSocket(`ws://${location.host}/ws`);
  lastHeard = Date.now();
  mine.onopen = () => mine.send(JSON.stringify({ t: "hello", version: VERSION, ...(memory.seat || {}) }));
  mine.onmessage = (event) => {
    lastHeard = Date.now();
    const m = JSON.parse(event.data);
    if (m.t === "welcome") { memory.seat = { sessionId: m.sessionId, deviceId: m.deviceId, token: m.token }; seq = m.lastSeq; }
    if (m.t === "snapshot") { const before = snap; snap = m.snapshot; changed(before); }
    if (m.t === "rejected") { ended = m.reason; memory.seat = null; }
    draw();
  };
  mine.onclose = () => { socket = null; draw(); if (!ended) retry = setTimeout(connect, 1000); };
}
const online = () => socket && socket.readyState === 1 && snap;
function send(t, body = {}) { if (online()) socket.send(JSON.stringify({ t, seq: ++seq, ...body })); }
const act = (action) => send("action", { stage: snap.stage, action });
setInterval(() => {
  if (!joined || ended) return;
  if (socket && socket.readyState === 1) socket.send(JSON.stringify({ t: "ping", time: Date.now() }));
  if (Date.now() - lastHeard > 12000) connect();
}, 4000);
document.addEventListener("visibilitychange", () => {
  if (document.visibilityState !== "visible" || !joined) return;
  audio.unlock();
  if (!ended && (!socket || Date.now() - lastHeard > 5000)) connect();
});

// ---- helpers for drawing ----
const me = () => snap.devices.find((d) => d.id === snap.you);
const device = (id) => snap.devices.find((d) => d.id === id);
const title = (d) => d ? esc(d.name || T.avatars[AVATARS.indexOf(d.avatar)] || "") : "";
const label = (d) => d ? `${d.avatar} ${title(d)}` : "";
const stars = (n) => `<div class="stars pop" role="img" aria-label="${fill(T.yourStars, n)}">${"⭐".repeat(n)}${"☆".repeat(3 - n)}</div>`;
const button = (action, text, kind = "main", extra = "") => `<button class="${kind}" data-do="${action}" ${extra}>${text}</button>`;

/** What the phone reads out when it is this team's turn, or when somebody taps the ear. */
function instruction() {
  if (!snap) return T.welcome;
  const g = snap.game;
  if (snap.phase === "INTRO") return T.how[snap.gameId];
  if (snap.phase === "PLAYING" && g) {
    if (snap.gameId === "animalchaos") return g.performing ? `${T.makeSound} ${g.prompt ? T.prompts[g.prompt] : ""}` : T.whatIsIt;
    if (snap.gameId === "rollingball") return g.mine ? T.dragBall : myGate(g) >= 0 ? T.openGate : T.how.rollingball;
    if (snap.gameId === "orchestra") return g.part === "DEMO" ? T.listen : g.mine.includes(g.next) ? `${T.yourTurn} ${T.instruments[g.next]}` : T.playNow;
    return T.freestyle;
  }
  if (snap.phase === "RESULT") return T.roundDone;
  if (snap.phase === "FINAL") return T.finalTitle;
  return T.waitStart;
}
const myGate = (g) => g.gates.findIndex((x) => x.helper === snap.you && x.taps > 0);

/** Sounds and speech that belong to a change, played once. */
function changed(before) {
  if (snap.cue && before && (!before.cue || before.cue.id !== snap.cue.id)) audio.play(snap.cue.kind);
  const g = snap.game, old = before && before.stage === snap.stage ? before.game : null;
  if (snap.phase !== "PLAYING" || !g) return;
  if (snap.gameId === "animalchaos" && g.performing && !g.revealed && (!old || old.prompt !== g.prompt || old.turn !== g.turn)) speak(instruction());
  if (snap.gameId === "rollingball" && g.mine && (!old || old.index !== g.index)) speak(T.yourTurn);
  if (snap.gameId === "orchestra" && g.sounding && g.mine.includes(g.sounding) && (!old || old.position !== g.position || !old.sounding)) audio.play(g.sounding);
}

// ---- screens ----
let field = null, fieldKey = "", shown = "";
const screens = {
  LOBBY() {
    const m = me(), taken = snap.devices.filter((d) => d.id !== m.id).map((d) => d.avatar);
    return `<div class="card"><div class="faces">${AVATARS.map((a, i) =>
      `<button data-do="avatar" data-v="${a}" aria-label="${T.avatars[i]}" aria-pressed="${a === m.avatar}" ${taken.includes(a) ? "disabled" : ""}>${a}</button>`).join("")}</div></div>
      <div class="card"><div class="row"><input id="name" type="text" maxlength="16" autocomplete="off" aria-label="${T.name}" placeholder="${T.name}" value="${esc(m.name)}"></div>
      <div class="row"><span class="grow">${T.people}</span>
      ${button("less", "−", "step", `aria-label="−1"`)}<span class="count">${m.players}</span>${button("more", "+", "step", `aria-label="+1"`)}</div></div>
      ${button("ready", m.ready ? "✓ " + T.isReady : T.ready, m.ready ? "main done" : "main")}
      <p class="soft">${T.waitStart}</p>
      <div class="card">${snap.devices.map((d) => `<div class="row ${d.connected ? "" : "away"}"><span class="face">${d.avatar}</span>
        <span class="grow">${title(d)}${d.bot ? ` · ${T.practice}` : ""}${d.connected ? "" : ` · ${T.away}`}</span><span>${"👤".repeat(Math.min(d.players, 3))}${d.players > 3 ? " " + d.players : ""}</span>
        <span class="face">${d.ready ? "✅" : "⏳"}</span></div>`).join("")}</div>`;
  },
  INTRO() {
    const m = me();
    return `<div class="center" style="display:flex;flex-direction:column;gap:16px;flex:1"><div class="huge pop">${GAME_ICONS[snap.gameId] || "🎲"}</div>
      <h1>${T.games[snap.gameId] || ""}</h1><p>${T.how[snap.gameId] || ""}</p>
      ${m.players > 1 ? `<p class="card">🤝 ${fill(T.person, snap.person)}</p>` : ""}</div>
      ${button("howto", "👂 " + T.howto, "quiet")}
      ${button("ready", m.ready ? "✓ " + T.isReady : T.ready, m.ready ? "main done" : "main")}`;
  },
  PLAYING() { return snap.game ? (games[snap.gameId] || (() => ""))(snap.game) : ""; },
  RESULT() {
    return `<div class="center" style="display:flex;flex-direction:column;gap:16px;flex:1"><h1>${T.roundDone}</h1>
      ${stars((snap.roundStars || {})[snap.you] || 1)}<p>${fill(T.total, snap.totalStars)}</p>${ranking()}</div><p class="soft center">${T.waitHost}</p>`;
  },
  FINAL() {
    return `<div class="center" style="display:flex;flex-direction:column;gap:16px;flex:1"><div class="huge pop">🎉</div><h1>${T.finalTitle}</h1>
      <p>${fill(T.total, snap.totalStars)}</p>${ranking()}
      ${snap.achievements.length ? `<div class="card">${snap.achievements.map((a) => `<div class="row"><span class="face">🏅</span><span>${T.achievements[a]}</span></div>`).join("")}</div>` : ""}</div>`;
  },
};
const ranking = () => snap.config.mode !== "TEAMS" ? "" : `<div class="card">${[...snap.devices].sort((a, b) => b.stars - a.stars)
  .map((d) => `<div class="row"><span class="face">${d.avatar}</span><span class="grow" style="text-align:left">${title(d)}</span><strong>⭐ ${d.stars}</strong></div>`).join("")}</div>`;

const games = {
  animalchaos(g) {
    if (g.performing && !g.revealed) {
      return `<div class="center" style="display:flex;flex-direction:column;gap:12px;flex:1"><h1>${T.makeSound}</h1><div class="huge pop" style="font-size:10rem">${PICTURES[g.prompt]}</div>
        <p>${T.prompts[g.prompt]}</p><p class="soft">${fill(T.guessed, g.solvedCount, g.guessers)}</p></div>
        ${g.solvedCount ? "" : button("other", T.otherPicture, "quiet")}${button("next", T.showAnswer, "quiet")}`;
    }
    if (g.revealed) {
      return `<div class="center" style="display:flex;flex-direction:column;gap:12px;flex:1"><h1>${T.itWas}</h1><div class="huge pop" style="font-size:10rem">${PICTURES[g.prompt]}</div>
        <p>${T.prompts[g.prompt]}</p>${g.stars ? stars(g.stars) : ""}</div>${g.performing ? button("next", T.next) : `<p class="soft center">${T.waitHost}</p>`}`;
    }
    return `<h1>${g.solved ? T.solvedWait : T.whatIsIt}</h1><p class="soft">${fill(T.listenTo, label(device(g.performer)))}</p>
      <div class="tiles">${g.options.map((o) => {
        const wrong = g.wrong.includes(o), right = g.solved && !wrong && lastGuess === o;
        return `<button class="tile ${wrong ? "wrong" : ""} ${right ? "right" : ""}" data-do="guess" data-v="${o}" aria-label="${T.prompts[o]}" ${wrong || g.solved ? "disabled" : ""}>${PICTURES[o]}${wrong ? `<span class="mark">✗</span>` : right ? `<span class="mark">✓</span>` : ""}</button>`;
      }).join("")}</div>`;
  },
  rollingball(g) {
    const way = `<div class="way">${g.route.map((id, i) => `<span class="${i === g.index ? "now" : i < g.index ? "past" : ""}">${(device(id) || {}).avatar || "·"}</span>`).join("")}<span>🏁</span></div>`;
    if (g.mine) {
      return `${way}<p class="center" id="hint"></p><canvas id="field" role="img" aria-label="${T.dragBall}"></canvas>${button("reset", "↺ " + T.resetBall, "quiet")}`;
    }
    const gate = myGate(g), had = g.gates.some((x) => x.helper === snap.you), next = g.route.slice(g.index + 1)[0] === snap.you;
    return `${way}<div class="center" style="display:flex;flex-direction:column;gap:16px;flex:1"><h1>${fill(T.ballAt, label(device(g.owner)))}</h1>
      ${gate < 0 ? `<div class="huge">${had ? "🔓" : "👀"}</div>${had ? `<p>${T.gateOpen}</p>` : ""}` : ""}${next ? `<p class="card">➡️ ${T.comingNext}</p>` : ""}</div>
      ${gate >= 0 ? button("gate", `🔑 ${T.openGate} ${g.gates[gate].taps > 1 ? "×" + g.gates[gate].taps : ""}`, "main", `data-v="${gate}" style="min-height:140px;font-size:1.8rem"`) : ""}`;
  },
  orchestra(g) {
    const mineNext = g.mine.includes(g.next);
    const head = g.freestyle ? T.freestyle : g.part === "DEMO" ? T.listen : g.part !== "PLAY" ? T.bravo : mineNext ? T.yourTurn : g.next ? T.others : T.playNow;
    return `<h1>${head}</h1>${g.freestyle ? "" : `<div class="notes">${g.notes.map((n, i) => `<span class="${i === g.position ? "now" : ""}">${n ? INSTRUMENTS[n] : i === g.position && g.next ? INSTRUMENTS[g.next] : "·"}</span>`).join("")}</div>`}
      <div class="tiles" style="${g.mine.length === 1 ? "grid-template-columns:1fr" : ""}">${g.mine.map((i) =>
        `<button class="tile ${g.next === i || g.sounding === i ? "next" : ""}" data-now="1" data-do="play" data-v="${i}">${INSTRUMENTS[i]}<span class="label">${T.instruments[i]}</span></button>`).join("")}</div>
      ${g.freestyle ? button("finish", T.finish, "quiet") : g.part === "PLAY" ? button("listen", "👂 " + T.listenAgain, "quiet") : ""}`;
  },
};
games.freestyle = games.orchestra;

function draw() {
  const bar = !snap ? "" : `<span class="me">${me() ? me().avatar : ""}</span><span class="title">${snap.phase === "LOBBY" || snap.phase === "FINAL" ? "Family Chaos" : fill(T.round, snap.round + 1, snap.config.rounds)}</span>
    ${button("howto", "👂", "round", `aria-label="${T.howto}"`)}${button("sound", audio.on ? "🔊" : "🔇", "round", `aria-label="${audio.on ? T.soundOff : T.soundOn}"`)}`;
  if ($("bar").innerHTML !== bar) $("bar").innerHTML = bar;

  const ballView = snap && snap.phase === "PLAYING" && snap.gameId === "rollingball" && snap.game && snap.game.mine;
  const key = ballView ? `${snap.stage}/${snap.game.index}` : "";
  if (key !== fieldKey && field) { field.stop(); field = null; }
  const html = !joined ? `<div class="center" style="display:flex;flex-direction:column;gap:16px;flex:1"><div class="huge">🦊🐼<br>🐸🦉</div><h1>Family Chaos</h1><p>${T.welcome}</p></div>${button("join", T.join)}`
    : snap && me() ? screens[snap.phase]() : `<p class="center">…</p>`;
  if (html !== shown || key !== fieldKey) {
    // Never pull the text field away from somebody who is typing.
    if (!(document.activeElement && document.activeElement.id === "name" && snap && snap.phase === "LOBBY")) {
      $("main").innerHTML = html; $("main").className = ballView ? "ball" : ""; shown = html;
      if (ballView) field = new BallField($("field"), snap.game.section, () => act({ k: "exit", index: snap.game.index }));
      fieldKey = key;
    }
  }
  if (field && ballView) {
    field.gates = snap.game.gates.map((g) => ({ ...g, face: (device(g.helper) || {}).avatar || "" }));
    field.frozen = !!snap.paused || !online();
    $("hint").textContent = field.gates.some((g) => g.taps > 0) ? T.waitGate : T.dragBall;
  }

  let cover = "";
  if (ended) cover = `<h1>${{ REMOVED: T.removed, FULL: T.full, VERSION: T.version }[ended] || T.closed}</h1>${button("again", T.again)}`;
  else if (joined && snap && !socket) cover = `<div class="huge">📶</div><h1>${T.lost}</h1><p>${T.lostText}</p>`;
  else if (snap && snap.paused) cover = `<div class="huge">☕</div><h1>${T.paused}</h1><p>${snap.paused === "HOST_AWAY" ? T.hostAway : T.pausedText}</p>`;
  if ($("cover").dataset.html !== cover) { $("cover").innerHTML = cover; $("cover").dataset.html = cover; }
  $("cover").hidden = !cover;
}

// ---- input ----
let lastGuess = null;
const profile = (change) => { const m = me(); send("profile", { name: m.name, avatar: m.avatar, players: m.players, ...change }); };
const actions = {
  join() { joined = true; audio.unlock(); connect(); draw(); },
  again() { ended = null; snap = null; connect(); draw(); },
  sound() { audio.on = !audio.on; if (!audio.on && window.speechSynthesis) speechSynthesis.cancel(); draw(); },
  howto() { speak(instruction()); },
  avatar(v) { profile({ avatar: v }); },
  less() { profile({ players: Math.max(1, me().players - 1) }); },
  more() { profile({ players: me().players + 1 }); },
  ready() { send("ready", { ready: !me().ready }); },
  guess(v) { lastGuess = v; act({ k: "guess", turn: snap.game.turn, prompt: v }); },
  other() { act({ k: "other", turn: snap.game.turn }); },
  next() { act({ k: "next", turn: snap.game.turn, revealed: snap.game.revealed }); },
  gate(v) { act({ k: "tap", index: snap.game.index, gate: Number(v) }); },
  reset() { if (field) field.ball.reset(); },
  play(v) { audio.play(v); if (!snap.game.freestyle) act({ k: "play", instrument: v }); },
  listen() { act({ k: "listen" }); },
  finish() { act({ k: "finish" }); },
};
function run(event, wantNow) {
  const target = event.target.closest("[data-do]");
  if (!target || target.disabled || !!target.dataset.now !== wantNow) return;
  audio.context && audio.unlock();
  actions[target.dataset.do](target.dataset.v);
}
// Instruments answer on touch, everything else on release.
document.addEventListener("pointerdown", (e) => run(e, true));
document.addEventListener("click", (e) => { if (e.detail === 0) run(e, true); run(e, false); });
document.addEventListener("focusout", (e) => { if (e.target.id === "name") { profile({ name: e.target.value }); setTimeout(draw, 0); } });
document.addEventListener("keydown", (e) => { if (e.key === "Enter" && e.target.id === "name") e.target.blur(); });
document.documentElement.lang = LANG;
draw();
