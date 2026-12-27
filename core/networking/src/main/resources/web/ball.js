"use strict";
// Same steps as BallPhysics.kt; change both together. Browsers only get the drag control,
// because phones hand out motion data to encrypted pages only.
class Ball {
  constructor(section) { this.s = section; this.left = 0; this.time = 0; this.reset(); }
  reset() { this.x = this.s.startX; this.y = this.s.startY; this.vx = this.vy = 0; }
  get atExit() { return Math.hypot(this.x - this.s.exitX, this.y - this.s.exitY) < this.s.exitRadius; }
  static mover(m, time) {
    return { ...m.box, x: m.box.x + m.reach * Math.sin(2 * Math.PI * (time % m.periodMs) / m.periodMs) };
  }
  drag(seconds, finger, gates) {
    const STEP = 0.008;
    this.left += Math.min(seconds, 0.1);
    while (this.left >= STEP) {
      this.left -= STEP; this.time += 8;
      if (finger) { this.vx = (finger.x - this.x) * 6; this.vy = (finger.y - this.y) * 6; } else { this.vx *= 0.9; this.vy *= 0.9; }
      const speed = Math.hypot(this.vx, this.vy);
      if (speed > this.s.maxSpeed) { this.vx *= this.s.maxSpeed / speed; this.vy *= this.s.maxSpeed / speed; }
      this.x += this.vx * STEP; this.y += this.vy * STEP;
      for (const b of this.s.walls) this.collide(b);
      for (const b of gates) this.collide(b);
      for (const m of this.s.movers) this.collide(Ball.mover(m, this.time));
      const r = this.s.radius;
      if (this.x < r) this.push(1, 0, r - this.x);
      if (this.x > 10 - r) this.push(-1, 0, this.x - 10 + r);
      if (this.y < r) this.push(0, 1, r - this.y);
      if (this.y > 16 - r) this.push(0, -1, this.y - 16 + r);
    }
  }
  collide(b) {
    const r = this.s.radius;
    const nx = Math.min(Math.max(this.x, b.x), b.x + b.w), ny = Math.min(Math.max(this.y, b.y), b.y + b.h);
    const dx = this.x - nx, dy = this.y - ny, d = Math.hypot(dx, dy);
    if (d >= r) return;
    if (d > 0.0001) this.push(dx / d, dy / d, r - d);
    else {
      const up = this.y < b.y + b.h / 2;
      this.push(0, up ? -1 : 1, r + (up ? this.y - b.y : b.y + b.h - this.y));
    }
  }
  push(nx, ny, depth) {
    this.x += nx * depth; this.y += ny * depth;
    const into = this.vx * nx + this.vy * ny;
    if (into < 0) { this.vx -= 1.3 * into * nx; this.vy -= 1.3 * into * ny; }
  }
}

/** Draws and moves the ball on a canvas while this phone owns it. */
class BallField {
  constructor(canvas, section, onExit) {
    this.canvas = canvas; this.section = section; this.ball = new Ball(section); this.gates = []; this.onExit = onExit;
    this.finger = null; this.last = performance.now(); this.askedAt = 0; this.running = true;
    const point = (e) => {
      const box = canvas.getBoundingClientRect(), k = this.scale();
      return { x: (e.clientX - box.left - k.dx) / k.k, y: (e.clientY - box.top - k.dy) / k.k };
    };
    canvas.onpointerdown = (e) => { canvas.setPointerCapture(e.pointerId); this.finger = point(e); };
    canvas.onpointermove = (e) => { if (this.finger) this.finger = point(e); };
    canvas.onpointerup = canvas.onpointercancel = () => { this.finger = null; };
    requestAnimationFrame(() => this.frame());
  }
  stop() { this.running = false; }
  scale() {
    const w = this.canvas.clientWidth, h = this.canvas.clientHeight, k = Math.min(w / 10, h / 16);
    return { k, dx: (w - 10 * k) / 2, dy: (h - 16 * k) / 2, w, h };
  }
  frame() {
    if (!this.running) return;
    const now = performance.now();
    const closed = this.gates.filter((g) => g.taps > 0);
    if (!this.frozen) this.ball.drag((now - this.last) / 1000, this.finger, closed.map((g) => g.box));
    this.last = now;
    // Ask again every second until the host has moved the ball on.
    if (!this.frozen && this.ball.atExit && !closed.length && now - this.askedAt > 1000) { this.askedAt = now; this.onExit(); }
    this.draw(closed);
    requestAnimationFrame(() => this.frame());
  }
  draw(closed) {
    const { k, dx, dy, w, h } = this.scale(), ratio = window.devicePixelRatio || 1, c = this.canvas.getContext("2d");
    if (this.canvas.width !== Math.round(w * ratio) || this.canvas.height !== Math.round(h * ratio)) {
      this.canvas.width = Math.round(w * ratio); this.canvas.height = Math.round(h * ratio);
    }
    c.setTransform(ratio, 0, 0, ratio, 0, 0); c.clearRect(0, 0, w, h); c.translate(dx, dy); c.scale(k, k);
    const box = (b, color, round = 0.22) => { c.fillStyle = color; c.beginPath(); c.roundRect(b.x, b.y, b.w, b.h, round); c.fill(); };
    const disc = (x, y, r, color) => { c.fillStyle = color; c.beginPath(); c.arc(x, y, r, 0, 7); c.fill(); };
    box({ x: 0, y: 0, w: 10, h: 16 }, "#FFFFFF", 0.7);
    const s = this.section;
    disc(s.exitX, s.exitY, s.exitRadius, "#1E7F5C"); disc(s.exitX, s.exitY, s.exitRadius * 0.72, "#123F30");
    for (const b of s.walls) box(b, "#1B2A41");
    for (const m of s.movers) box(Ball.mover(m, this.ball.time), "#51617A");
    c.textAlign = "center"; c.textBaseline = "middle"; c.font = "1.1px system-ui";
    for (const g of closed) { box(g.box, "#B8324F"); c.fillStyle = "#000"; c.fillText("🔒" + g.face, g.box.x + g.box.w / 2, g.box.y - 0.7); }
    disc(this.ball.x, this.ball.y, s.radius, "#1B2A41"); disc(this.ball.x, this.ball.y, s.radius * 0.86, "#FFC93C");
    disc(this.ball.x - s.radius * 0.3, this.ball.y - s.radius * 0.3, s.radius * 0.2, "#FFFFFF");
  }
}
