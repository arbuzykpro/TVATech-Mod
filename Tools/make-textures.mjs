// Paints every TVA Tech texture. Usage: node Tools/make-textures.mjs <assets/tvatech/textures folder>
// 32x32 art; animated textures are vertical strips with an .mcmeta next to them.
import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';

const OUT = process.argv[2];
if (!OUT) throw new Error('usage: node make-textures.mjs <textures folder>');

// ---------------------------------------------------------------- palette
const R = {
  walnut: ['#170c06', '#28160b', '#3d2312', '#563419', '#734a27', '#936538'],
  brass: ['#36210a', '#664110', '#99671d', '#cc9333', '#f1c45f', '#ffedb0'],
  steel: ['#0c0f14', '#1a1f28', '#2d3541', '#475263', '#6f7d90', '#a6b5c5', '#e4eef6'],
  dark: ['#07080b', '#101319', '#1b2029', '#2a313d', '#3d4757', '#5a677a'],
  amber: ['#2b0e02', '#6b2804', '#b8500a', '#f98019', '#ffb047', '#ffdd96', '#fff7dc'],
  teal: ['#031b1a', '#083b38', '#0d6f69', '#19b3a3', '#4eeed3', '#b9fff0', '#f0fffb'],
  cream: ['#5e4c33', '#8f7852', '#bfa877', '#e0cd9f', '#f5e9c6', '#fffaeb'],
  red: ['#2a0506', '#5e0c0d', '#a31a17', '#e0372a', '#ff7a5c', '#ffc9b0'],
  orange: ['#4a1a05', '#86330a', '#bd5210', '#e8741c', '#ff9c42', '#ffcb8a'],
  stone: ['#5f5f5f', '#6c6c6c', '#787878', '#828282', '#8f8f8f'],
  deep: ['#2f2f35', '#3a3a41', '#47474f', '#54545c', '#64646c'],
};
const rgb = h => [1, 3, 5].map(i => parseInt(h.slice(i, i + 2), 16));
const mix = (a, b, t) => a.map((v, i) => v + (b[i] - v) * t);
const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v));
const at = (ramp, t) => rgb(ramp[Math.round(clamp(t) * (ramp.length - 1))]);
const smooth = (ramp, t) => {
  const p = clamp(t) * (ramp.length - 1), i = Math.min(ramp.length - 2, Math.floor(p));
  return mix(rgb(ramp[i]), rgb(ramp[i + 1]), p - i);
};
const col = c => (typeof c === 'string' ? rgb(c) : c);
const hash = (x, y, s = 0) => {
  let n = Math.imul(x + 101, 374761393) ^ Math.imul(y + 57, 668265263) ^ Math.imul(s + 13, 1274126177);
  n = Math.imul(n ^ (n >>> 13), 1103515245);
  return ((n ^ (n >>> 16)) >>> 0) / 4294967296;
};
const TAU = Math.PI * 2;

// ---------------------------------------------------------------- shapes (pixel centres)
const rect = (x, y, w, h) => (px, py) => px >= x && px < x + w && py >= y && py < y + h;
const rrect = (x, y, w, h, r) => (px, py) => {
  const cx = px + 0.5, cy = py + 0.5;
  const dx = Math.max(x + r - cx, cx - (x + w - r), 0), dy = Math.max(y + r - cy, cy - (y + h - r), 0);
  return cx > x && cx < x + w && cy > y && cy < y + h && dx * dx + dy * dy <= r * r + 0.1;
};
const disc = (cx, cy, r, ry = r) => (px, py) => ((px + 0.5 - cx) / r) ** 2 + ((py + 0.5 - cy) / ry) ** 2 <= 1;
const ring = (cx, cy, r, i) => (px, py) => disc(cx, cy, r)(px, py) && !disc(cx, cy, i)(px, py);
const poly = pts => (px, py) => {
  const x = px + 0.5, y = py + 0.5;
  let hit = false;
  for (let i = 0, j = pts.length - 1; i < pts.length; j = i++) {
    const [ax, ay] = pts[i], [bx, by] = pts[j];
    if (ay > y !== by > y && x < ((bx - ax) * (y - ay)) / (by - ay) + ax) hit = !hit;
  }
  return hit;
};
const capsule = (ax, ay, bx, by, r) => (px, py) => {
  const x = px + 0.5, y = py + 0.5, dx = bx - ax, dy = by - ay;
  const t = clamp(((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy || 1));
  return Math.hypot(x - ax - dx * t, y - ay - dy * t) <= r;
};
const or = (...s) => (x, y) => s.some(f => f(x, y));
const not = (a, b) => (x, y) => a(x, y) && !b(x, y);
const and = (a, b) => (x, y) => a(x, y) && b(x, y);

// ---------------------------------------------------------------- canvas
class Art {
  constructor(w = 32, h = w) { this.w = w; this.h = h; this.d = new Float32Array(w * h * 4); }
  get(x, y) { const i = (y * this.w + x) * 4; return this.d.subarray(i, i + 4); }
  px(x, y, c, a = 1) {
    x = Math.round(x); y = Math.round(y);
    if (x < 0 || y < 0 || x >= this.w || y >= this.h || a <= 0) return this;
    const p = this.get(x, y), v = col(c), ba = p[3], na = a + ba * (1 - a);
    for (let i = 0; i < 3; i++) p[i] = (v[i] * a + p[i] * ba * (1 - a)) / na;
    p[3] = na;
    return this;
  }
  each(f) { for (let y = 0; y < this.h; y++) for (let x = 0; x < this.w; x++) f(x, y); return this; }
  fill(shape, c, a = 1) {
    return this.each((x, y) => shape(x, y) && this.px(x, y, typeof c === 'function' ? c(x, y) : c, a));
  }
  /** A lit, bevelled solid: light falls from the top left. */
  solid(shape, ramp, { bevel = 2, base = 0.5, depth = 0.32, grain = 0, fall = 0 } = {}) {
    const height = (x, y) => {
      if (!shape(x, y)) return 0;
      let best = bevel;
      for (let j = -bevel; j <= bevel; j++) for (let i = -bevel; i <= bevel; i++)
        if (!shape(x + i, y + j)) best = Math.min(best, Math.hypot(i, j));
      return best;
    };
    return this.each((x, y) => {
      if (!shape(x, y)) return;
      const g = (height(x + 1, y) - height(x - 1, y)) * 0.6 + (height(x, y + 1) - height(x, y - 1));
      this.px(x, y, at(ramp, base + g * depth * 0.6 + (hash(x, y, 7) - 0.5) * grain - fall * (y / this.h - 0.5)));
    });
  }
  /** Sunk into the surface: dark top-left lip, bright bottom-right lip. */
  inset(x, y, w, h, c, lipDark = '#0a0503', lipLight = '#ffffff', a = 0.25) {
    this.fill(rect(x, y, w, h), c);
    for (let i = 0; i < w; i++) { this.px(x + i, y - 1, lipDark, 0.7); this.px(x + i, y + h, lipLight, a); }
    for (let i = 0; i < h; i++) { this.px(x - 1, y + i, lipDark, 0.7); this.px(x + w, y + i, lipLight, a); }
    return this;
  }
  line(x0, y0, x1, y1, c, a = 1) {
    const n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0), 1);
    for (let i = 0; i <= n; i++) this.px(x0 + ((x1 - x0) * i) / n, y0 + ((y1 - y0) * i) / n, c, a);
    return this;
  }
  /** Light added on top of what is there (never outside the drawing unless spill). */
  glow(cx, cy, r, c, power = 1, clip = null, spill = false) {
    const v = col(c);
    return this.each((x, y) => {
      if (clip && !clip(x, y)) return;
      const d = Math.hypot(x + 0.5 - cx, y + 0.5 - cy) / r;
      if (d >= 1) return;
      const k = (1 - d) ** 2 * power, p = this.get(x, y);
      if (p[3] > 0.01) for (let i = 0; i < 3; i++) p[i] = Math.min(255, p[i] + v[i] * k);
      else if (spill) this.px(x, y, v, clamp(k * 0.6));
    });
  }
  /** Dark contour around an item, the vanilla way: coloured, darkest at the bottom right. */
  outline(c = '#120a06') {
    const solid = new Uint8Array(this.w * this.h);
    this.each((x, y) => { solid[y * this.w + x] = this.get(x, y)[3] > 0.6 ? 1 : 0; });
    const s = (x, y) => x >= 0 && y >= 0 && x < this.w && y < this.h && solid[y * this.w + x];
    return this.each((x, y) => {
      if (!s(x, y) && (s(x + 1, y) || s(x - 1, y) || s(x, y + 1) || s(x, y - 1))) this.px(x, y, c);
    });
  }
}

// Tiny 3x5 capitals for signs.
const GLYPH = { T: '111010010010010', V: '101101101101010', A: '010101111101101', F: '111100110100100',
  O: '111101101101111', R: '110101110101101', L: '100100100100111', I: '111010010010111', M: '101111111101101',
  E: '111100110100111', S: '111100111001111', 0: '111101101101111', 4: '101101111001001', 2: '111001111100111' };
const text = (art, x, y, s, c, a = 1) => {
  [...s].forEach((ch, n) => [...(GLYPH[ch] || '')].forEach((b, i) =>
    b === '1' && art.px(x + n * 4 + (i % 3), y + Math.floor(i / 3), c, a)));
};

/** An amber CRT with a branching timeline scrolling through it. t runs 0..1. */
function crt(art, x, y, w, h, t, { ramp = R.amber, mode = 'timeline', seed = 1 } = {}) {
  const inside = rect(x, y, w, h);
  art.fill(inside, (px, py) => {
    const dx = (px + 0.5 - x - w / 2) / (w / 2), dy = (py + 0.5 - y - h / 2) / (h / 2);
    return smooth(ramp, 0.17 - 0.13 * (dx * dx + dy * dy));
  });
  if (mode === 'timeline') {
    const mid = y + Math.floor(h / 2);
    for (let i = 0; i < w; i++) {
      const wave = Math.round(Math.sin((i / w + t) * TAU) * Math.min(1.2, h / 9));
      art.px(x + i, mid + wave, smooth(ramp, 0.82));
    }
    const grow = clamp(t * 1.6);
    [[0.25, -1], [0.55, 1]].forEach(([s, d]) => {
      const n = Math.floor(h * 0.42 * grow);
      for (let i = 1; i <= n; i++) art.px(x + w * s + i * 1.3, mid + d * i, smooth(ramp, 0.68), 0.95);
    });
  } else if (mode === 'text') {
    const rows = Math.floor((h - 1) / 2), shift = Math.floor(t * rows);
    for (let r = 0; r < rows; r++) {
      const line = (r + shift) % rows, len = 2 + Math.floor(hash(line, seed) * (w - 4));
      const indent = hash(line, seed, 3) > 0.6 ? 2 : 0;
      for (let i = 0; i < len - indent; i++)
        if (hash(i, line, seed) > 0.16) art.px(x + 1 + indent + i, y + 1 + r * 2, smooth(ramp, 0.55 + 0.3 * hash(line, 9, seed)));
    }
  } else if (mode === 'wave') {
    for (let i = 0; i < w; i++) {
      const v = Math.sin((i / w * 2 + t) * TAU) * Math.sin((i / w) * Math.PI) * (h / 2 - 1);
      art.px(x + i, y + h / 2 - 0.5 + v, smooth(ramp, 0.85));
    }
  }
  const sweep = y + Math.floor(t * h);
  for (let i = 0; i < w; i++) {
    const p = inside(x + i, sweep) && art.get(x + i, sweep);
    if (p) for (let k = 0; k < 3; k++) p[k] = Math.min(255, p[k] + rgb(ramp[3])[k] * 0.22);
  }
  art.px(x, y, '#ffffff', 0.35).px(x + 1, y, '#ffffff', 0.22).px(x, y + 1, '#ffffff', 0.22);
}

// ---------------------------------------------------------------- items
const item = {};

item.tempad = [12, 3, t => {
  const a = new Art();
  a.solid(rrect(1, 12, 3, 9, 1), R.brass).solid(rrect(28, 12, 3, 9, 1), R.brass);
  a.solid(rrect(2, 5, 28, 23, 4), R.walnut, { bevel: 3, base: 0.62, grain: 0.12 });
  a.solid(not(rrect(4, 7, 24, 15, 2), rrect(5, 8, 22, 13, 1)), R.brass, { bevel: 1, base: 0.68 });
  a.fill(rect(6, 9, 20, 11), '#0a0402');
  crt(a, 6, 9, 20, 11, t);
  a.solid(disc(7.5, 24.5, 1.9), R.brass, { bevel: 1, base: 0.7 });
  [11, 14, 17].forEach((x, i) => a.fill(rect(x, 24, 2, 2), at(R.orange, 0.8 - i * 0.2)).px(x, 24, R.orange[5]));
  a.fill(rect(21, 24, 5, 1), '#1a0d06').fill(rect(21, 26, 5, 1), '#1a0d06');
  a.px(27, 24, t < 0.5 ? '#ff5a3a' : '#7a1c10');
  a.solid(rrect(12, 3, 8, 3, 1), R.brass, { bevel: 1, base: 0.6 });
  return a.outline();
}];

item.mobius_mobile = [12, 3, t => {
  const a = new Art();
  a.solid(rect(21, 1, 2, 6), R.steel, { bevel: 1, base: 0.6 }).px(21, 1, '#ff8a3a').px(22, 1, '#c4400f');
  a.solid(rrect(7, 4, 18, 27, 4), R.steel, { bevel: 3, base: 0.42 });
  a.solid(not(rrect(9, 7, 14, 14, 2), rrect(10, 8, 12, 12, 1)), R.brass, { bevel: 1, base: 0.65 });
  crt(a, 10, 8, 12, 12, t, { ramp: R.teal, mode: 'wave' });
  a.fill(rect(10, 18, Math.round(3 + 9 * Math.abs(0.5 - t) * 2), 1), R.amber[4]);
  for (let r = 0; r < 3; r++) for (let c = 0; c < 3; c++) {
    a.fill(rect(10 + c * 4, 22 + r * 2 + (r > 0 ? r : 0), 3, 2), r === 2 && c === 1 ? R.orange[3] : R.cream[3]);
    a.fill(rect(10 + c * 4, 23 + r * 3, 3, 1), r === 2 && c === 1 ? R.orange[1] : R.cream[1]);
  }
  for (let i = 0; i < 4; i++) a.px(14 + i, 6, '#0c0f14');
  return a.outline();
}];

item.chrono_battery = [12, 2, t => {
  const a = new Art();
  const glass = rect(10, 8, 12, 17);
  a.fill(glass, (x, y) => {
    const u = (x + 0.5 - 16) / 6, s = Math.sqrt(1 - u * u);
    const flow = Math.sin((y / 8 + x / 14 - t * 2) * TAU / 2 + Math.sin((t + x / 12) * TAU)) * 0.13;
    return smooth(R.teal, 0.2 + s * 0.5 + flow + (y < 10 ? -0.25 : 0));
  });
  for (let i = 0; i < 4; i++) {
    const y = 24 - Math.floor(((t + i / 4) % 1) * 15);
    a.px(12 + ((i * 5) % 8), y, R.teal[6], 0.9);
  }
  a.fill(rect(11, 9, 1, 15), '#ffffff', 0.55).fill(rect(12, 10, 1, 7), '#ffffff', 0.25);
  a.solid(rrect(8, 4, 16, 5, 1), R.brass, { bevel: 2, base: 0.58 }).solid(rrect(8, 24, 16, 5, 1), R.brass, { bevel: 2, base: 0.58 });
  a.solid(rect(13, 2, 6, 2), R.steel, { bevel: 1, base: 0.7 });
  a.solid(rect(8, 9, 2, 15), R.steel, { bevel: 1, base: 0.5 }).solid(rect(22, 9, 2, 15), R.steel, { bevel: 1, base: 0.4 });
  [10, 13, 16, 19].forEach(x => a.px(x + 1, 26, R.brass[0]));
  return a.outline('#0a0d0f');
}];

item.chronovium_ingot = [16, 3, t => {
  const a = new Art();
  const top = poly([[3, 14], [20, 6], [29, 11], [12, 19.5]]);
  const left = poly([[3, 14], [12, 19.5], [12, 27], [1, 20.5]]);
  const right = poly([[12, 19.5], [29, 11], [31, 17.5], [12, 27.2]]);
  a.fill(left, (x, y) => at(R.steel, 0.42 - (y - 14) * 0.012));
  a.fill(right, (x, y) => at(R.steel, 0.3 - (x - 12) * 0.006));
  a.fill(top, (x, y) => at(R.steel, 0.86 - (x + y - 20) * 0.012));
  a.line(12, 19, 28, 11, R.steel[6]).line(3, 14, 12, 19, R.steel[6], 0.8);
  const pulse = 0.62 + 0.22 * Math.sin(t * TAU);
  const seam = poly([[8, 14], [20, 8.6], [24.5, 11], [12.5, 16.8]]);
  a.fill(seam, (x, y) => smooth(R.teal, pulse + 0.25 * Math.sin((x / 14 - t) * TAU)));
  a.line(13, 23, 30, 15, smooth(R.teal, pulse)).line(3, 18, 12, 23, smooth(R.teal, pulse - 0.15));
  return a.outline('#0a0d12');
}];

function crystal(a, cx, by, h, w, lean, t = 0, bright = 0) {
  const tip = [cx + lean, by - h], l = [cx - w, by - h * 0.18], r = [cx + w, by - h * 0.18];
  const lm = [cx - w + lean * 0.75, by - h * 0.74], rm = [cx + w + lean * 0.75, by - h * 0.74];
  a.fill(poly([tip, lm, l, [cx, by], [cx + lean * 0.4, by - h * 0.55]]), (x, y) => smooth(R.teal, 0.72 + bright - (y - by + h) * 0.012));
  a.fill(poly([tip, rm, r, [cx, by], [cx + lean * 0.4, by - h * 0.55]]), (x, y) => smooth(R.teal, 0.42 + bright - (y - by + h) * 0.012));
  a.px(tip[0] - 0.5, tip[1] + 1, R.teal[6]);
}

item.raw_chronovium = [16, 3, t => {
  const a = new Art(), b = 0.08 * Math.sin(t * TAU);
  a.solid(poly([[4, 25], [8, 18], [15, 16], [25, 18], [29, 25], [24, 30], [9, 30]]), R.dark, { bevel: 3, base: 0.6, grain: 0.35 });
  crystal(a, 8, 25, 14, 3, -3, t, b); crystal(a, 24, 25, 15, 3.2, 3, t, -b);
  crystal(a, 16, 27, 24, 4.6, 0, t, b); crystal(a, 12.5, 28, 10, 2.4, -1, t, -b); crystal(a, 20.5, 28, 11, 2.6, 1, t, b);
  return a.outline('#051312');
}];

item.time_collar = [12, 3, t => {
  const a = new Art();
  const outer = disc(16, 15, 13.4, 12), inner = disc(16, 14.4, 9, 7.6);
  a.solid(not(outer, inner), R.steel, { bevel: 3, base: 0.55 });
  a.fill(not(disc(16, 15, 11.6, 10.2), disc(16, 14.8, 10.7, 9.3)), (x, y) => {
    const ang = (Math.atan2(y - 15, x - 16) / TAU + 1 - t) % 1;
    return smooth(R.amber, 0.3 + 0.65 * (1 - ang) ** 2);
  });
  [[4.5, 15], [27.5, 15], [16, 3.6]].forEach(([x, y]) => a.solid(disc(x, y, 1.6), R.brass, { bevel: 1, base: 0.7 }));
  a.solid(rrect(10, 21, 12, 9, 2), R.dark, { bevel: 2, base: 0.6 });
  a.solid(not(rrect(12, 23, 8, 5, 1), rect(13, 24, 6, 3)), R.brass, { bevel: 1, base: 0.6 });
  a.fill(rect(13, 24, 6, 3), x => smooth(R.amber, 0.55 + 0.4 * Math.sin((x / 6 - t) * TAU)));
  return a.outline('#0a0b0e');
}];

item.time_collar_remote = [8, 4, t => {
  const a = new Art();
  a.line(23, 1, 23, 7, R.steel[5]).fill(rect(22, 0, 3, 2), t < 0.5 ? '#ff6a3a' : '#a3260f');
  a.solid(rrect(7, 5, 18, 26, 3), R.dark, { bevel: 3, base: 0.62 });
  a.solid(not(rrect(9, 7, 14, 8, 1), rect(10, 8, 12, 6)), R.brass, { bevel: 1, base: 0.6 });
  crt(a, 10, 8, 12, 6, t, { mode: 'wave' });
  a.solid(disc(16, 20.5, 4.3), R.brass, { bevel: 1, base: 0.5 });
  a.solid(disc(16, 20.5, 3.2), R.red, { bevel: 2, base: 0.62 }).px(15, 19, '#ffe0d0');
  [[10, 27], [14, 27], [18, 27], [21, 27]].forEach(([x, y], i) =>
    a.fill(rect(x, y, 2, 2), Math.floor(t * 4) === i ? R.amber[5] : R.amber[2]));
  return a.outline('#050608');
}];

item.time_stick = [12, 2, t => {
  const a = new Art();
  // Held diagonally: grip bottom left, business end top right.
  a.solid(capsule(4, 28, 13, 19, 2.3), R.dark, { bevel: 2, base: 0.62 });
  for (let i = 0; i < 4; i++) a.line(4 + i * 2.2, 25.5 - i * 2.2, 6.6 + i * 2.2, 28 - i * 2.2, R.dark[0]);
  a.solid(capsule(12.5, 19.5, 15.5, 16.5, 2.9), R.brass, { bevel: 2, base: 0.6 });
  a.solid(capsule(16, 16, 19, 13, 2), R.steel, { bevel: 2, base: 0.55 });
  const head = capsule(20.5, 11.5, 27.5, 4.5, 2.9);
  a.fill(head, (x, y) => {
    const across = Math.abs(x - 24 + (y - 8)) / 5, along = (x - y) / 16;
    return smooth(R.amber, 1 - across * 0.75 + 0.14 * Math.sin((along * 2 - t * 2) * TAU));
  });
  a.solid(capsule(19.6, 12.4, 20.4, 11.6, 3.2), R.brass, { bevel: 1, base: 0.6 });
  a.px(3, 28, R.brass[4]).px(4, 29, R.brass[3]);
  return a.outline('#0b0703');
}];

item.tva_manual = () => {
  const a = new Art();
  a.solid(poly([[6, 5], [27, 2], [30, 5], [30, 27], [9, 31], [6, 28]]), R.orange, { bevel: 1, base: 0.3 });
  a.fill(poly([[8, 28], [28.5, 25], [28.5, 28], [9, 30.5]]), (x, y) => (y % 2 ? R.cream[4] : R.cream[2]));
  a.solid(rrect(4, 2, 23, 26, 2), R.orange, { bevel: 2, base: 0.55, grain: 0.1 });
  a.solid(rect(4, 3, 4, 24), R.walnut, { bevel: 1, base: 0.6 });
  [6, 13, 21].forEach(y => a.fill(rect(4, y, 4, 1), R.brass[3]));
  a.fill(not(rect(9, 4, 16, 22), rect(10, 5, 14, 20)), R.brass[4], 0.75);
  text(a, 12, 7, 'TVA', R.cream[5]);
  a.solid(disc(17, 18.5, 5.2), R.brass, { bevel: 1, base: 0.65 }).fill(disc(17, 18.5, 3.9), R.cream[4]);
  a.line(17, 18, 17, 16, '#3a1a08').line(17, 18, 19, 19, '#3a1a08');
  return a.outline('#1d0a03');
};

item.variant_scanner = [12, 3, t => {
  const a = new Art();
  a.solid(poly([[9, 20], [17, 20], [15, 31], [7, 31]]), R.walnut, { bevel: 2, base: 0.6, grain: 0.15 });
  a.solid(rrect(17, 20, 3, 4, 1), R.orange, { bevel: 1, base: 0.6 });
  a.solid(rrect(3, 6, 22, 15, 3), R.steel, { bevel: 3, base: 0.5 });
  a.solid(rrect(24, 9, 4, 9, 1), R.brass, { bevel: 1, base: 0.6 });
  a.fill(rect(28, 11, 2, 5), (x, y) => smooth(R.teal, 0.7 + 0.3 * Math.sin((y / 5 + t) * TAU)));
  a.solid(not(rrect(5, 8, 14, 11, 1), rect(6, 9, 12, 9)), R.dark, { bevel: 1, base: 0.5 });
  a.fill(rect(6, 9, 12, 9), R.teal[0]);
  // The aura radar.
  for (const r of [2, 4]) a.fill(and(ring(12, 13.5, r + 0.6, r - 0.4), rect(6, 9, 12, 9)), R.teal[2]);
  for (let i = 0; i < 5; i++) for (let k = 0; k < 5; k++)
    a.px(12 + Math.cos((t - k * 0.03) * TAU) * i - 0.5, 13.5 + Math.sin((t - k * 0.03) * TAU) * i - 0.5, R.teal[4], 1 - k * 0.2);
  a.px(14, 11, t > 0.8 || t < 0.35 ? '#ff7a4a' : R.teal[2]).px(9, 15, t > 0.45 && t < 0.9 ? '#ffc24a' : R.teal[2]);
  [9, 12, 15].forEach((y, i) => a.fill(rect(21, y, 2, 2), [R.red[3], R.amber[4], R.teal[4]][i]));
  a.solid(rect(8, 3, 2, 3), R.steel, { bevel: 1 }).solid(disc(9, 2.6, 2), R.amber, { bevel: 1, base: 0.65 });
  return a.outline('#080a0d');
}];

// ---------------------------------------------------------------- blocks
const block = {};
const plate = (a, ramp, o = {}) => a.solid(rect(0, 0, 32, 32), ramp, { bevel: 2, base: 0.5, grain: 0.08, ...o });
const screws = (a, inset = 3) => [[inset, inset], [31 - inset, inset], [inset, 31 - inset], [31 - inset, 31 - inset]]
  .forEach(([x, y]) => a.px(x, y, R.brass[4]).px(x + 1, y + 1, '#0a0705', 0.5));
const wood = (a, shape = rect(0, 0, 32, 32), base = 0.45) => a.fill(shape, (x, y) => {
  const g = Math.sin(y * 0.9 + Math.sin(x * 0.21 + Math.floor(y / 8) * 2) * 1.6);
  return at(R.walnut, base + g * 0.13 + (hash(x >> 2, y, 3) - 0.5) * 0.16);
});

block.arc_reactor = [16, 2, t => {
  const a = new Art();
  plate(a, R.steel, { base: 0.38 });
  a.solid(disc(16, 16, 13.6), R.dark, { bevel: 2, base: 0.45 });
  a.solid(ring(16, 16, 12.6, 10.6), R.brass, { bevel: 1, base: 0.55 });
  a.fill(disc(16, 16, 10.6), R.teal[0]);
  a.fill(ring(16, 16, 10.2, 6.6), (x, y) => {
    const ang = Math.atan2(y - 15.5, x - 15.5) / TAU + 1, seg = (ang * 10) % 1;
    if (seg < 0.24) return rgb(R.dark[3]);
    return smooth(R.teal, 0.55 + 0.38 * Math.max(0, Math.cos((ang - t) * TAU * 2)));
  });
  a.solid(ring(16, 16, 6.4, 5), R.steel, { bevel: 1, base: 0.7 });
  const p = 0.86 + 0.12 * Math.sin(t * TAU * 2);
  a.fill(disc(16, 16, 5), (x, y) => smooth(R.teal, p - Math.hypot(x - 15.5, y - 15.5) * 0.07));
  a.glow(16, 16, 16, R.teal[3], 0.32 + 0.08 * Math.sin(t * TAU * 2));
  screws(a, 2);
  return a;
}];
block.arc_reactor_top = [16, 2, t => {
  const a = new Art();
  plate(a, R.steel, { base: 0.38 });
  a.solid(rrect(4, 4, 24, 24, 3), R.dark, { bevel: 2, base: 0.5 });
  for (let i = 0; i < 5; i++) {
    a.fill(rect(7, 7 + i * 4, 18, 2), x => smooth(R.teal, 0.42 + 0.3 * Math.sin((x / 18 + i * 0.2 - t) * TAU)));
    a.fill(rect(7, 6 + i * 4, 18, 1), '#05070a');
  }
  screws(a, 2);
  return a;
}];

block.chronovium = [16, 4, t => {
  const a = new Art();
  a.each((x, y) => a.px(x, y, at(R.steel, 0.52 + (hash(y, 3) - 0.5) * 0.16 + (hash(x >> 1, y, 5) - 0.5) * 0.08)));
  for (const [x, y] of [[0, 0], [16, 0], [0, 16], [16, 16]]) {
    for (let i = 0; i < 16; i++) {
      a.px(x + i, y, R.steel[5]).px(x, y + i, R.steel[5]);
      a.px(x + i, y + 15, R.steel[1]).px(x + 15, y + i, R.steel[1]);
    }
    a.px(x + 2, y + 2, R.steel[1]).px(x + 13, y + 13, R.steel[1]).px(x + 13, y + 2, R.steel[1]).px(x + 2, y + 13, R.steel[1]);
  }
  const g = i => smooth(R.teal, 0.6 + 0.28 * Math.sin((i / 32 - t) * TAU));
  const diamond = (x, y) => Math.abs(x - 15.5) + Math.abs(y - 15.5);
  a.each((x, y) => {
    const d = diamond(x, y);
    if (d <= 8.2) a.px(x, y, d > 6.2 ? R.steel[1] : d > 4.4 ? g(x + y) : d > 3 ? R.steel[2] : g(16 + x - y));
  });
  for (let i = 0; i < 8; i++) {
    const c = g(i * 2);
    a.px(15, i, c).px(16, i, c).px(15, 31 - i, c).px(16, 31 - i, c).px(i, 15, c).px(i, 16, c).px(31 - i, 15, c).px(31 - i, 16, c);
  }
  return a;
}];

const ore = (ramp, seed) => [16, 4, t => {
  const a = new Art();
  // The rock keeps vanilla's 16-pixel grain, so it sits naturally among it.
  a.each((x, y) => {
    const u = x >> 1, v = y >> 1;
    const n = hash(u >> 1, v, seed) * 0.6 + hash(u, v, seed + 1) * 0.4;
    a.px(x, y, at(ramp, 0.15 + n * 0.75));
  });
  [[7, 8, 1], [22, 6, 0.8], [15, 17, 1.25], [26, 20, 0.85], [6, 24, 0.95], [20, 27, 0.75]].forEach(([cx, cy, s], i) => {
    const gem = (x, y) => Math.abs(x + 0.5 - cx) / (3.1 * s) + Math.abs(y + 0.5 - cy) / (4 * s) <= 1;
    const halo = (x, y) => Math.abs(x + 0.5 - cx) / (4.6 * s) + Math.abs(y + 0.5 - cy) / (5.6 * s) <= 1;
    a.fill(halo, ramp[0], 0.85);
    const p = 0.1 * Math.sin((t + i / 6) * TAU);
    a.fill(gem, (x, y) => smooth(R.teal, (x + 0.5 < cx ? 0.72 : 0.42) + (y < cy ? 0.1 : -0.08) + p));
    a.px(cx - 1, cy - 2 * s, R.teal[6]);
  });
  return a;
}];
block.chronovium_ore = ore(R.stone, 21);
block.deepslate_chronovium_ore = ore(R.deep, 44);

block.computer = [16, 3, t => {
  const a = new Art();
  plate(a, R.cream, { base: 0.62, bevel: 3 });
  a.solid(rrect(2, 2, 28, 21, 3), R.walnut, { bevel: 2, base: 0.55 });
  a.fill(rrect(4, 4, 24, 17, 2), '#070302');
  crt(a, 5, 5, 22, 15, t, { mode: 'text', seed: 4 });
  a.fill(rect(3, 25, 13, 1), R.cream[1]).fill(rect(3, 27, 13, 1), R.cream[1]);
  a.solid(disc(20.5, 27, 2.1), R.brass, { bevel: 1, base: 0.65 }).solid(disc(26, 27, 2.1), R.orange, { bevel: 1, base: 0.65 });
  a.px(17, 26, t < 0.5 ? '#ff6a2a' : '#7a2208');
  return a;
}];
block.computer_top = () => {
  const a = new Art();
  plate(a, R.cream, { base: 0.62, bevel: 3 });
  for (let i = 0; i < 6; i++) a.inset(6, 5 + i * 3, 20, 1, '#2a1d10');
  text(a, 11, 22, 'TVA', R.orange[2]);
  screws(a, 3);
  return a;
};

block.terminal = [16, 3, t => {
  const a = new Art();
  wood(a);
  a.solid(not(rect(0, 0, 32, 32), rect(2, 0, 28, 32)), R.brass, { bevel: 1, base: 0.5 });
  a.solid(rrect(3, 1, 26, 15, 2), R.dark, { bevel: 2, base: 0.55 });
  crt(a, 5, 3, 22, 11, t, { mode: 'timeline' });
  // Two tape reels, turning.
  [[9, 23], [23, 23]].forEach(([cx, cy], n) => {
    a.solid(disc(cx, cy, 5.6), R.steel, { bevel: 1, base: 0.45 }).fill(disc(cx, cy, 4.4), R.walnut[0]);
    for (let k = 0; k < 3; k++) {
      const g = (k / 3 + t / 3 * (n ? 1 : -1)) * TAU;
      a.line(cx - 0.5, cy - 0.5, cx - 0.5 + Math.cos(g) * 3.4, cy - 0.5 + Math.sin(g) * 3.4, R.brass[3]);
    }
    a.fill(disc(cx, cy, 1.2), R.brass[4]);
  });
  for (let i = 0; i < 4; i++) a.px(15 + (i % 2), 19 + i * 2, hash(i, Math.floor(t * 8), 2) > 0.5 ? R.amber[5] : R.amber[2]);
  a.fill(rect(4, 30, 24, 1), R.brass[1]);
  return a;
}];
block.terminal_top = () => {
  const a = new Art();
  wood(a);
  a.solid(not(rect(0, 0, 32, 32), rect(2, 2, 28, 28)), R.brass, { bevel: 1, base: 0.5 });
  a.solid(rrect(6, 6, 20, 20, 3), R.dark, { bevel: 2, base: 0.5 });
  for (let i = 0; i < 4; i++) a.inset(9, 10 + i * 4, 14, 1, '#030405');
  return a;
};

block.console_top = [16, 3, t => {
  const a = new Art();
  wood(a);
  a.solid(not(rect(0, 0, 32, 32), rect(1, 1, 30, 30)), R.brass, { bevel: 1, base: 0.5 });
  a.solid(rrect(3, 3, 26, 26, 3), R.dark, { bevel: 2, base: 0.6 });
  crt(a, 6, 6, 13, 8, t, { mode: 'wave' });
  a.solid(disc(24, 10, 3.6), R.brass, { bevel: 1, base: 0.6 }).fill(disc(24, 10, 2.5), R.cream[4]);
  const g = (0.6 + 0.12 * Math.sin(t * TAU)) * TAU;
  a.line(23.5, 9.5, 23.5 + Math.cos(g) * 2, 9.5 + Math.sin(g) * 2, R.red[2]);
  for (let r = 0; r < 3; r++) for (let c = 0; c < 6; c++) {
    const lit = hash(c, r, Math.floor(t * 4)) > 0.72;
    const ramp = c === 5 ? R.red : r === 0 ? R.orange : R.cream;
    a.fill(rect(6 + c * 3, 17 + r * 3, 2, 2), at(ramp, lit ? 1 : 0.6)).px(6 + c * 3 + 1, 18 + r * 3, at(ramp, 0.3));
  }
  a.solid(rrect(24, 17, 3, 9, 1), R.steel, { bevel: 1, base: 0.3 }).fill(rect(24, 19, 3, 2), R.orange[4]);
  return a;
}];
// The desk is a slab, so each half of the side is a complete strip.
block.console_side = [16, 3, t => {
  const a = new Art();
  for (const y of [0, 16]) {
    wood(a, rect(0, y, 32, 16), 0.5);
    a.fill(rect(0, y, 32, 1), R.brass[4]).fill(rect(0, y + 1, 32, 1), R.brass[2]).fill(rect(0, y + 15, 32, 1), R.walnut[0]);
    a.inset(3, y + 4, 26, 8, '#0b0604');
    for (let i = 0; i < 6; i++) {
      const on = hash(i, y, Math.floor(t * 4)) > 0.45;
      a.fill(rect(5 + i * 4, y + 6, 2, 2), on ? R.amber[5] : R.amber[2]);
      a.fill(rect(5 + i * 4, y + 9, 2, 1), R.brass[2]);
    }
  }
  return a;
}];

const doorFrame = a => {
  plate(a, R.brass, { base: 0.42, bevel: 2 });
  a.solid(not(rect(3, 3, 26, 26), rect(4, 4, 24, 24)), R.walnut, { bevel: 1, base: 0.25 });
  screws(a, 1);
};
block.time_door = [16, 4, t => {
  const a = new Art();
  doorFrame(a);
  a.fill(rect(4, 4, 24, 24), (x, y) => at(R.walnut, 0.42 + ((y - 4) % 4 === 0 ? 0.3 : (y - 4) % 4 === 3 ? -0.3 : 0)));
  a.solid(disc(16, 16, 9), R.brass, { bevel: 2, base: 0.6 }).fill(disc(16, 16, 6.8), '#1a0a03');
  for (let i = 0; i < 12; i++) {
    const g = (i / 12) * TAU, lit = Math.floor(t * 12) === (i + 3) % 12;
    a.px(15.5 + Math.cos(g) * 5.6, 15.5 + Math.sin(g) * 5.6, lit ? R.amber[6] : R.amber[3]);
  }
  a.line(15.5, 15.5, 15.5, 11.5, R.amber[5]).line(15.5, 15.5, 18.5, 17, R.amber[4]).px(16, 16, '#ffffff');
  a.glow(16, 16, 11, R.amber[2], 0.25);
  return a;
}];
block.time_door_open = [16, 2, t => {
  const a = new Art();
  doorFrame(a);
  a.fill(rect(4, 4, 24, 24), (x, y) => {
    const d = Math.max(Math.abs(x - 15.5), Math.abs(y - 15.5)) / 12;
    const k = Math.sin((Math.log(d + 0.08) * 1.7 + t) * TAU);
    return smooth(R.amber, 0.98 - d * 0.42 + k * 0.13);
  });
  a.glow(16, 16, 20, R.amber[3], 0.18);
  return a;
}];

// Layout for models/block/reset_charge.json: side strip on top, lid below.
block.reset_charge = [8, 4, t => {
  const a = new Art();
  plate(a, R.dark, { base: 0.5, bevel: 1 });
  // sides, rows 0-5 (one per 16th of a block, doubled): hazard band and lights
  a.fill(rect(0, 0, 32, 6), (x, y) => ((x + y) >> 2) % 2 ? R.amber[3] : '#120a05');
  a.fill(rect(0, 0, 32, 1), R.brass[4]).fill(rect(0, 5, 32, 1), R.brass[1]);
  // neck, rows 6-9
  a.fill(rect(0, 6, 32, 4), x => at(R.steel, 0.35 + 0.35 * Math.sin((x / 4) * TAU)));
  // lid, 20x20 from (6, 11)
  a.solid(rrect(6, 11, 20, 20, 2), R.walnut, { bevel: 2, base: 0.55 });
  a.solid(ring(16, 21, 8.6, 6.6), R.brass, { bevel: 1, base: 0.6 });
  for (let i = 0; i < 8; i++) {
    const g = (i / 8) * TAU;
    a.px(15.5 + Math.cos(g) * 7.4, 20.5 + Math.sin(g) * 7.4, Math.floor(t * 8) === i ? '#ffffff' : R.red[3]);
  }
  return a;
}];
block.reset_charge_core = [16, 2, t => {
  const a = new Art();
  a.each((x, y) => {
    const n = Math.sin((x / 16 + t) * TAU) + Math.sin((y / 16 - t) * TAU) + Math.sin(((x + y) / 32 + t) * TAU);
    a.px(x, y, smooth(R.amber, 0.68 + n * 0.11));
  });
  return a;
}];

// ---- posters for the Vault
const poster = paint => () => {
  const a = new Art();
  a.solid(rect(0, 0, 32, 32), R.walnut, { bevel: 3, base: 0.6, grain: 0.12 });
  a.solid(not(rect(2, 2, 28, 28), rect(3, 3, 26, 26)), R.brass, { bevel: 1, base: 0.62 });
  const page = rect(3, 3, 26, 26);
  paint(a, page);
  a.fill(and(page, (x, y) => x + y === 14 || x + y === 15), '#ffffff', 0.1);
  for (let i = 3; i < 29; i++) a.px(i, 3, '#000000', 0.35).px(3, i, '#000000', 0.25);
  return a;
};
const sunburst = (a, page, cx, cy, c1, c2) => a.fill(page, (x, y) =>
  (Math.floor((Math.atan2(y + 0.5 - cy, x + 0.5 - cx) / TAU + 1) * 16) % 2 ? c1 : c2));
block.tva_picture_0 = poster((a, page) => {           // the seal
  sunburst(a, page, 16, 14, R.orange[2], R.orange[3]);
  a.solid(disc(16, 13, 8), R.brass, { bevel: 1, base: 0.7 }).fill(disc(16, 13, 6.6), R.walnut[1]);
  text(a, 11, 11, 'TVA', R.cream[5]);
  a.fill(rect(5, 23, 22, 4), R.walnut[1]).fill(rect(7, 24, 18, 1), R.amber[4]).fill(rect(10, 26, 12, 1), R.amber[3]);
});
block.tva_picture_1 = poster((a, page) => {           // Miss Minutes
  sunburst(a, page, 16, 16, '#1c6f70', '#238486');
  a.fill(disc(16, 14, 9), R.orange[3]).fill(disc(16, 14, 7), R.cream[5]);
  for (let i = 0; i < 12; i++) a.px(15.5 + Math.cos(i / 12 * TAU) * 6, 13.5 + Math.sin(i / 12 * TAU) * 6, '#5a2408');
  a.fill(disc(13.3, 12.5, 1.5, 2.2), '#1d0d06').fill(disc(18.7, 12.5, 1.5, 2.2), '#1d0d06').px(13, 11, '#ffffff').px(18, 11, '#ffffff');
  a.line(13, 17, 15, 18, '#8a2a12').line(15, 18, 17, 18, '#8a2a12').line(17, 18, 19, 17, '#8a2a12');
  a.line(12, 23, 12, 26, '#1d0d06').line(20, 23, 20, 26, '#1d0d06').line(7, 14, 4, 10, '#1d0d06').line(25, 14, 28, 18, '#1d0d06');
  a.fill(rect(10, 26, 4, 2), R.cream[5]).fill(rect(19, 26, 4, 2), R.cream[5]).fill(rect(3, 8, 3, 3), R.cream[5]);
});
block.tva_picture_2 = poster((a, page) => {           // the Time-Keepers
  a.fill(page, (x, y) => smooth(['#1c0f2a', '#4a1d2f', '#b8500a'], (y - 3) / 26));
  a.fill(and(page, disc(16, 15, 9)), R.amber[4], 0.55);
  [[8.5, 13, R.teal], [23.5, 13, R.red], [16, 10, R.brass]].forEach(([x, y, ramp]) => {
    a.fill(and(page, poly([[x - 4.5, 29], [x - 3, y + 5], [x + 3, y + 5], [x + 4.5, 29]])), ramp[1]);
    a.solid(disc(x, y + 1, 3, 3.8), ramp, { bevel: 1, base: 0.55 });
    a.px(x - 1.5, y, '#fff7dc').px(x + 0.5, y, '#fff7dc');
    a.fill(rect(Math.round(x) - 3, Math.round(y) - 4, 6, 1), R.brass[4]);
  });
});
block.tva_picture_3 = poster((a, page) => {           // for all time. always.
  a.fill(page, R.cream[4]);
  a.fill(rect(9, 5, 14, 2), R.walnut[2]).fill(rect(9, 20, 14, 2), R.walnut[2]);
  a.fill(poly([[10.5, 7], [21.5, 7], [16.8, 13.5], [21.5, 20], [10.5, 20], [15.2, 13.5]]), '#9fd8d2');
  a.fill(poly([[12.5, 9.5], [19.5, 9.5], [16, 13.8]]), R.orange[3]).fill(poly([[11.5, 20], [16, 16], [20.5, 20]]), R.orange[3]);
  a.line(16, 13, 16, 18, R.orange[3]);
  a.fill(rect(6, 24, 20, 1), R.red[2]).fill(rect(9, 26, 14, 1), R.red[2]);
});
block.tva_picture_4 = poster((a, page) => {           // the Sacred Timeline
  a.fill(page, (x, y) => (x % 4 === 3 || y % 4 === 3 ? '#1a3b55' : '#122b41'));
  const y0 = x => 17 + Math.sin(x * 0.42) * 1.6;
  [[8, -1, 9], [14, 1, 8], [19, -1, 10], [22, 1, 5]].forEach(([s, d, n]) => {
    for (let i = 0; i < n; i++) if (s + i < 29) a.px(s + i, y0(s) + d * i * 0.95, i > n - 3 ? R.red[3] : R.amber[4]);
  });
  for (let x = 3; x < 29; x++) a.px(x, y0(x), R.amber[6]).px(x, y0(x) + 1, R.amber[4]);
});
block.tva_picture_5 = poster((a, page) => {           // a memo, stamped
  a.fill(page, R.cream[4]).fill(rect(3, 3, 26, 7), R.orange[2]);
  text(a, 5, 4, 'MEMO', R.cream[5]);
  [[11, 20], [13, 17], [15, 21], [17, 12], [20, 19], [22, 9]].forEach(([y, w]) => {
    for (let i = 0; i < w; i++) if (hash(i >> 1, y, 5) > 0.15) a.px(6 + i, y, R.walnut[3]);
  });
  a.fill(ring(23, 23, 4.6, 3.6), R.red[3], 0.9).line(21, 23, 22, 24, R.red[3]).line(22, 24, 25, 21, R.red[3]);
});

// ---------------------------------------------------------------- Miss Minutes (64x64, see MinutesModel)
const entity = {};
entity.minutes = () => {
  const a = new Art(64);
  const O = R.orange;
  // face disc, 16x16 at (0,0) drawn at 2 texels per model pixel: 32x32
  a.solid(disc(16, 16, 15.6), O, { bevel: 3, base: 0.62 }).fill(disc(16, 16, 12), O[1]).fill(disc(16, 16, 11.4), (x, y) =>
    smooth(R.cream, 0.98 - Math.hypot(x - 12, y - 11) * 0.013));
  for (let i = 0; i < 12; i++) {
    const c = Math.cos(i / 12 * TAU), s = Math.sin(i / 12 * TAU);
    a.line(15.5 + c * 9.6, 15.5 + s * 9.6, 15.5 + c * (i % 3 ? 9.6 : 8.4), 15.5 + s * (i % 3 ? 9.6 : 8.4), '#6b2c0a');
  }
  for (let i = -5; i <= 5; i++) a.px(15.5 + i, 23.4 - i * i * 0.12, '#6b1d0a').px(15.5 + i, 24.2 - i * i * 0.12, Math.abs(i) < 4 ? '#c23b22' : '#6b1d0a');
  a.fill(disc(8.6, 19.6, 1.8, 1.2), '#ff9a7a', 0.65).fill(disc(23.4, 19.6, 1.8, 1.2), '#ff9a7a', 0.65);
  // back of the disc at (32,0)
  a.solid(disc(48, 16, 15.6), O, { bevel: 3, base: 0.6 }).solid(ring(48, 16, 10, 8.6), O, { bevel: 1, base: 0.35 });
  a.fill(disc(48, 16, 3), O[1]).fill(rect(47, 11, 2, 10), O[1]);
  // plain swatches: dark limb (0,32), white glove (16,32), orange rim (32,32), shoe (32,48)
  a.fill(rect(32, 32, 32, 16), (x, y) => at(O, 0.56 + (hash(x, y) - 0.5) * 0.12));
  a.fill(rect(0, 32, 16, 16), '#2a120a').fill(rect(16, 32, 16, 16), (x, y) => at(R.cream, 0.92 - (y - 32) * 0.02));
  a.fill(rect(32, 48, 32, 16), (x, y) => at(O, 0.36 - (y - 48) * 0.015));
  // eye 6x8 texels at (0,48), hands at (16,48)
  a.fill(disc(3, 52, 2.9, 3.9), '#1c0b06').fill(rect(1, 49, 2, 2), '#ffffff').px(4, 54, '#8a5a3a');
  a.fill(rect(16, 48, 16, 16), '#3a1408');
  return a;
};

// ---------------------------------------------------------------- outfits
// Worn sheets use the vanilla 64x32 armour layout, painted at K texels per model pixel.
const armor = {};
const sheet = (k, paint) => {
  const a = new Art(64 * k, 32 * k);
  const box = (u, v, w, h, d) => ({
    top: [u + d, v, w, d], right: [u, v + d, d, h], front: [u + d, v + d, w, h],
    left: [u + d + w, v + d, d, h], back: [u + 2 * d + w, v + d, w, h],
  });
  const face = ([x, y, w, h]) => rect(x * k, y * k, w * k, h * k);
  /** Cloth: soft folds and a darker hem, over the given rows of every side of a box. */
  const cloth = (b, ramp, from = 0, to = 99, base = 0.5, grain = 0.12) => {
    for (const [side, r] of Object.entries(b)) {
      const [x0, y0, w, h] = r.map(v => v * k);
      const lo = side === 'top' ? 0 : from * k, hi = side === 'top' ? h : Math.min(h, to * k);
      if (side === 'top' && from > 0) continue;
      const shade = { top: 0.12, front: 0.04, back: -0.02, left: -0.08, right: -0.08 }[side];
      for (let y = lo; y < hi; y++) for (let x = 0; x < w; x++) {
        const fold = Math.sin((x / k) * 1.9 + (y / k) * 0.35 + w) * 0.05;
        const edge = side !== 'top' && (x < k / 2 || x >= w - k / 2) ? -0.09 : 0;
        const hem = side !== 'top' && hi < h + 1 && y >= hi - k / 2 ? -0.18 : 0;
        a.px(x0 + x, y0 + y, smooth(ramp, base + shade + fold + edge + hem + (hash(x0 + x, y0 + y, 3) - 0.5) * grain));
      }
    }
  };
  paint({ a, k, box, face, cloth,
    head: box(0, 0, 8, 8, 8), body: box(16, 16, 8, 12, 4), arm: box(40, 16, 4, 12, 4), leg: box(0, 16, 4, 12, 4) });
  return a;
};
const C = {
  tactical: ['#08090b', '#121419', '#1d2027', '#2a2e37', '#3c414c', '#565c69'],
  tweed: ['#241a12', '#3b2c1f', '#54412f', '#6d5741', '#877055', '#a48c6f'],
  denim: ['#1c1f26', '#2b303a', '#3b424f', '#4d5665', '#647083', '#8592a5'],
  khaki: ['#4a3a22', '#6b5633', '#8d7346', '#ab8f5c', '#c4aa77', '#dcc798'],
  leather: ['#140b06', '#24140b', '#382012', '#4f2f1b', '#6b4329', '#8d5e3d'],
  shirt: ['#8b8678', '#aca695', '#c9c3b1', '#e0dbca', '#f1eddf', '#fffdf3'],
};
GLYPH.N = '111101101101101';

armor.horned_layer_1 = () => sheet(2, ({ a, k, head }) => {
  // A band of gold with a green stone; the horns run up the front and over the top.
  for (const s of ['front', 'back', 'left', 'right']) {
    const x = head[s][0] * k, y = head[s][1] * k;
    a.fill(rect(x, y + 3, 16, 4), R.brass[3]).fill(rect(x, y + 3, 16, 1), R.brass[5]).fill(rect(x, y + 6, 16, 1), R.brass[1]);
  }
  const x = head.front[0] * k, y = head.front[1] * k, tx = head.top[0] * k, ty = head.top[1] * k;
  a.fill(rect(x + 7, y + 6, 2, 4), R.brass[4]).fill(rect(x + 7, y + 4, 2, 2), '#2fdc83');
  for (const dx of [2, 11]) {
    a.fill(rect(x + dx, y, 3, 4), R.brass[4]).fill(rect(x + dx + 1, y, 1, 4), R.brass[5]);
    a.fill(rect(tx + dx, ty, 3, 16), R.brass[4]).fill(rect(tx + dx + 1, ty, 1, 16), R.brass[5]);
  }
});
armor.horned_layer_2 = () => sheet(2, () => {});
armor.minuteman_layer_1 = () => sheet(2, ({ a, k, head, body, arm, leg, cloth }) => {
  const at2 = ([x, y], dx, dy) => [x * k + dx, y * k + dy];
  cloth(head, C.tactical, 0, 7, 0.55, 0.08);
  // helmet: orange stripe over the crown, brow ridge, open visor
  let [x, y] = at2(head.top, 0, 0);
  a.fill(rect(x + 6, y, 4, 16), R.orange[3]).fill(rect(x + 7, y, 2, 16), R.orange[4]);
  for (const s of ['front', 'back', 'left', 'right']) { [x, y] = at2(head[s], 0, 0); a.fill(rect(x, y + 3, 16, 1), R.brass[3]).fill(rect(x, y + 4, 16, 1), R.brass[1]); }
  [x, y] = at2(head.front, 0, 0);
  a.each((px, py) => { if (rect(x + 2, y + 6, 12, 10)(px, py)) a.get(px, py)[3] = 0; });
  a.fill(rect(x + 2, y + 5, 12, 1), C.tactical[5]).fill(rect(x + 7, y, 2, 3), R.orange[4]);
  [x, y] = at2(head.back, 0, 0); a.fill(rect(x + 6, y, 4, 3), R.orange[3]);
  for (const s of ['left', 'right']) { [x, y] = at2(head[s], 0, 0); a.fill(disc(x + 8, y + 9, 3), C.tactical[1]).fill(disc(x + 8, y + 9, 2), R.orange[3]).px(x + 7, y + 8, R.orange[5]); }
  // vest: plates, orange chest band, belt
  cloth(body, C.tactical, 0, 12, 0.45, 0.08);
  [x, y] = at2(body.front, 0, 0);
  a.solid(rrect(x + 1, y + 2, 14, 9, 2), C.tactical, { bevel: 2, base: 0.72 }).fill(rect(x + 1, y + 6, 14, 2), R.orange[3]).fill(rect(x + 1, y + 6, 14, 1), R.orange[4]);
  text(a, x + 3, y + 13, 'TVA', R.orange[4]);
  a.fill(rect(x + 7, y + 2, 2, 4), C.tactical[1]);
  a.fill(rect(x, y + 20, 16, 3), C.leather[2]).fill(rect(x + 6, y + 20, 4, 3), R.brass[4]).fill(rect(x + 7, y + 21, 2, 1), R.brass[1]);
  [x, y] = at2(body.back, 0, 0);
  a.solid(rrect(x + 1, y + 2, 14, 14, 2), C.tactical, { bevel: 2, base: 0.68 });
  text(a, x + 3, y + 5, 'TVA', R.orange[4]);
  a.fill(rect(x + 2, y + 12, 12, 1), R.orange[2]).fill(rect(x, y + 20, 16, 3), C.leather[2]);
  for (const s of ['left', 'right']) { [x, y] = at2(body[s], 0, 0); a.fill(rect(x, y + 6, 8, 2), R.orange[2]).fill(rect(x, y + 20, 8, 3), C.leather[1]).solid(rect(x + 2, y + 15, 4, 5), C.leather, { bevel: 1, base: 0.6 }); }
  // shoulders and bracers
  cloth(arm, C.tactical, 0, 12, 0.4, 0.08);
  for (const s of ['front', 'back', 'left', 'right']) {
    [x, y] = at2(arm[s], 0, 0);
    a.solid(rect(x, y, 8, 7), C.tactical, { bevel: 2, base: 0.75 }).fill(rect(x, y + 7, 8, 1), R.orange[3]);
    a.solid(rect(x, y + 15, 8, 6), C.leather, { bevel: 1, base: 0.6 }).fill(rect(x, y + 17, 8, 1), R.brass[2]);
  }
  [x, y] = at2(arm.top, 0, 0); a.solid(rect(x, y, 8, 8), C.tactical, { bevel: 2, base: 0.8 });
  // boots
  cloth(leg, C.leather, 7, 12, 0.35, 0.1);
  for (const s of ['front', 'back', 'left', 'right']) { [x, y] = at2(leg[s], 0, 0); a.fill(rect(x, y + 14, 8, 1), R.orange[2]).fill(rect(x, y + 22, 8, 2), '#0b0705'); if (s === 'front') for (let i = 0; i < 3; i++) a.fill(rect(x + 2, y + 16 + i * 2, 4, 1), C.leather[5]); }
});
armor.minuteman_layer_2 = () => sheet(2, ({ a, k, body, leg, cloth }) => {
  cloth(body, C.tactical, 8, 12, 0.4, 0.08);
  cloth(leg, C.tactical, 0, 12, 0.42, 0.08);
  for (const s of ['left', 'right']) { const [x, y] = leg[s].map(v => v * k); a.solid(rect(x + 1, y + 4, 6, 6), C.tactical, { bevel: 1, base: 0.7 }).fill(rect(x + 1, y + 6, 6, 1), R.orange[3]); }
  const [x, y] = leg.front.map(v => v * k); a.solid(rrect(x + 1, y + 10, 6, 5, 1), C.tactical, { bevel: 1, base: 0.8 }).fill(rect(x + 2, y + 12, 4, 1), R.orange[2]);
});

armor.mobius_layer_1 = () => sheet(2, ({ a, k, body, arm, leg, cloth }) => {
  cloth(body, C.tweed, 0, 12, 0.5, 0.2);
  cloth(arm, C.tweed, 0, 11, 0.47, 0.2);
  let [x, y] = body.front.map(v => v * k);
  // shirt triangle, tie, lapels, buttons
  a.fill(poly([[x + 3, y], [x + 13, y], [x + 8, y + 13]]), (px, py) => smooth(C.shirt, 0.8 - (py - y) * 0.02));
  a.fill(poly([[x + 7, y + 1], [x + 9, y + 1], [x + 9.6, y + 9], [x + 8, y + 11.5], [x + 6.4, y + 9]]), (px, py) => ((px + py) % 4 < 1 ? R.orange[3] : C.leather[3]));
  a.line(x + 2, y, x + 7, y + 13, C.tweed[5]).line(x + 13, y, x + 8, y + 13, C.tweed[5]).line(x + 1, y + 1, x + 6, y + 13, C.tweed[1], 0.6).line(x + 14, y + 1, x + 9, y + 13, C.tweed[1], 0.6);
  a.line(x + 8, y + 14, x + 8, y + 23, C.tweed[0]).px(x + 7, y + 16, R.brass[4]).px(x + 7, y + 20, R.brass[4]);
  a.fill(rect(x + 10, y + 7, 4, 1), C.shirt[4]).fill(rect(x + 1, y + 17, 4, 1), C.tweed[1]).fill(rect(x + 11, y + 17, 4, 1), C.tweed[1]);
  [x, y] = body.back.map(v => v * k); a.line(x + 8, y + 4, x + 8, y + 23, C.tweed[1]);
  for (const s of ['front', 'back', 'left', 'right']) { [x, y] = arm[s].map(v => v * k); a.fill(rect(x, y + 21, 8, 1), C.shirt[4]).fill(rect(x, y + 20, 8, 1), C.tweed[1]); }
  cloth(leg, C.leather, 9, 12, 0.6, 0.06);
  for (const s of ['front', 'back', 'left', 'right']) { [x, y] = leg[s].map(v => v * k); a.fill(rect(x, y + 22, 8, 2), C.leather[0]); if (s === 'front') a.fill(rect(x + 2, y + 19, 4, 1), C.leather[5]); }
});
armor.mobius_layer_2 = () => sheet(2, ({ a, k, body, leg, cloth }) => {
  cloth(body, C.denim, 8, 12, 0.42, 0.1);
  cloth(leg, C.denim, 0, 12, 0.45, 0.1);
  const [x, y] = body.front.map(v => v * k); a.fill(rect(x, y + 18, 16, 2), C.leather[2]).fill(rect(x + 6, y + 18, 4, 2), R.brass[4]);
  for (const s of ['front', 'back']) { const [u, v] = leg[s].map(n => n * k); a.line(u + 4, v, u + 4, v + 23, C.denim[5], 0.35); }
});

armor.variant_layer_1 = () => sheet(4, ({ a, k, body, arm, cloth }) => {
  cloth(body, C.khaki, 0, 12, 0.52, 0.1);
  cloth(arm, C.khaki, 0, 12, 0.5, 0.1);
  let [x, y] = body.front.map(v => v * k);
  // zip, collar, chest pocket, waistband
  a.fill(rect(x + 15, y, 2, 48), C.khaki[0]).fill(rect(x + 15, y, 1, 48), R.brass[3]);
  a.solid(poly([[x + 4, y], [x + 15, y], [x + 15, y + 10]]), C.khaki, { bevel: 2, base: 0.75 }).solid(poly([[x + 28, y], [x + 17, y], [x + 17, y + 10]]), C.khaki, { bevel: 2, base: 0.75 });
  a.solid(rrect(x + 20, y + 14, 9, 9, 1), C.khaki, { bevel: 1, base: 0.62 }).fill(rect(x + 20, y + 16, 9, 1), C.khaki[1]);
  text(a, x + 3, y + 16, 'TVA', R.orange[2]);
  for (const s of ['front', 'back', 'left', 'right']) { [x, y] = body[s].map(v => v * k); const w = body[s][2] * k; for (let i = 0; i < w; i++) a.fill(rect(x + i, y + 42, 1, 6), C.khaki[i % 3 ? 2 : 1]); a.fill(rect(x, y + 41, w, 1), C.khaki[0]); }
  [x, y] = body.back.map(v => v * k);
  text(a, x + 3, y + 13, 'VARIANT', '#5a1f06', 0.5); text(a, x + 2, y + 12, 'VARIANT', R.orange[2]);
  a.fill(rect(x + 2, y + 19, 27, 1), R.orange[2]).fill(rect(x + 2, y + 9, 27, 1), R.orange[2]);
  for (const s of ['front', 'back', 'left', 'right']) { [x, y] = arm[s].map(v => v * k); for (let i = 0; i < 16; i++) a.fill(rect(x + i, y + 43, 1, 5), C.khaki[i % 3 ? 2 : 1]); a.fill(rect(x, y + 10, 16, 2), R.orange[2]).fill(rect(x, y + 10, 16, 1), R.orange[3]); }
});

// --- the same clothes as items
const jacket = (ramp, detail) => () => {
  const a = new Art();
  const torso = poly([[10, 4], [22, 4], [24, 8], [24, 29], [8, 29], [8, 8]]);
  a.solid(poly([[8, 5], [11, 4], [11, 15], [7, 25], [2, 23], [4, 9]]), ramp, { bevel: 2, base: 0.45, grain: 0.1 });
  a.solid(poly([[24, 5], [21, 4], [21, 15], [25, 25], [30, 23], [28, 9]]), ramp, { bevel: 2, base: 0.4, grain: 0.1 });
  a.solid(torso, ramp, { bevel: 2, base: 0.56, grain: 0.1 });
  detail(a);
  return a.outline();
};
item.minuteman_helmet = () => {
  const a = new Art();
  a.solid(or(disc(16, 15, 12, 12), rrect(4, 14, 24, 13, 3)), C.tactical, { bevel: 3, base: 0.6, grain: 0.05 });
  a.fill(rrect(8, 15, 16, 14, 2), '#050506').each((x, y) => { if (y > 26 && x > 9 && x < 22) a.get(x, y)[3] = 0; });
  a.solid(rect(14, 3, 4, 10), R.orange, { bevel: 1, base: 0.6 }).solid(rrect(5, 12, 22, 3, 1), R.brass, { bevel: 1, base: 0.6 });
  a.solid(disc(5.5, 20, 2.6), R.orange, { bevel: 1, base: 0.6 }).solid(disc(26.5, 20, 2.6), R.orange, { bevel: 1, base: 0.5 });
  return a.outline();
};
item.horned_crown = () => {
  const a = new Art();
  for (const s of [-1, 1]) {
    // Two long horns: out from the brow, then straight up and a little back in.
    for (let i = 0; i < 40; i++) {
      const u = i / 39, r = 2.6 * (1 - u) + 0.7;
      a.solid(disc(16 + s * (5 + 8.5 * Math.sin(u * 2.3)), 20 - 18 * u, r), R.brass, { bevel: 1, base: 0.55 + 0.2 * u });
    }
  }
  a.solid(rrect(5, 19, 22, 7, 2), R.brass, { bevel: 2, base: 0.7 });
  a.solid(or(rect(14, 17, 4, 12), disc(16, 28, 2)), R.brass, { bevel: 1, base: 0.85 });
  a.solid(disc(16, 22, 2), ['#05301c', '#0b5a34', '#149455', '#2fdc83', '#8dffc4', '#e0fff0'], { bevel: 1, base: 0.6 });
  return a.outline();
};
item.minuteman_chestplate = jacket(C.tactical, a => {
  a.solid(rrect(10, 7, 12, 8, 2), C.tactical, { bevel: 2, base: 0.8 }).fill(rect(8, 16, 16, 3), R.orange[3]).fill(rect(8, 16, 16, 1), R.orange[4]);
  text(a, 11, 20, 'TVA', R.orange[4]); a.fill(rect(8, 26, 16, 2), C.leather[3]).fill(rect(14, 26, 4, 2), R.brass[4]);
});
const trousers = (ramp, detail) => () => {
  const a = new Art();
  a.solid(poly([[8, 3], [24, 3], [26, 29], [18, 29], [16, 13], [14, 29], [6, 29]]), ramp, { bevel: 2, base: 0.52, grain: 0.1 });
  detail(a);
  return a.outline();
};
item.minuteman_leggings = trousers(C.tactical, a => {
  a.fill(rect(8, 4, 16, 2), C.leather[3]).fill(rect(14, 4, 4, 2), R.brass[4]);
  a.solid(rrect(7, 14, 6, 6, 1), C.tactical, { bevel: 1, base: 0.8 }).solid(rrect(19, 14, 6, 6, 1), C.tactical, { bevel: 1, base: 0.8 }).fill(rect(7, 17, 6, 1), R.orange[3]).fill(rect(19, 17, 6, 1), R.orange[3]);
});
const boots = (ramp, detail) => () => {
  const a = new Art();
  for (const x of [2, 17]) a.solid(or(rrect(x + 4, 6, 8, 18, 1), rrect(x, 18, 12, 9, 3)), ramp, { bevel: 2, base: 0.58 }).fill(rect(x, 26, 12, 2), ramp[0]);
  detail(a);
  return a.outline();
};
item.minuteman_boots = boots(C.leather, a => { for (const x of [6, 21]) { a.fill(rect(x, 8, 8, 2), R.orange[3]); for (let i = 0; i < 3; i++) a.fill(rect(x + 1, 12 + i * 3, 5, 1), C.leather[5]); } });
item.mobius_jacket = jacket(C.tweed, a => {
  a.fill(poly([[11, 4], [21, 4], [16, 17]]), C.shirt[4]).fill(poly([[15, 5], [17, 5], [18, 13], [16, 16], [14, 13]]), (x, y) => ((x + y) % 4 < 1 ? R.orange[3] : C.leather[3]));
  a.line(10, 5, 15, 17, C.tweed[5]).line(21, 5, 16, 17, C.tweed[5]).line(16, 18, 16, 28, C.tweed[0]).px(15, 20, R.brass[4]).px(15, 24, R.brass[4]);
  a.fill(rect(19, 13, 4, 1), C.shirt[4]).fill(rect(9, 23, 4, 1), C.tweed[1]).fill(rect(19, 23, 4, 1), C.tweed[1]);
});
item.mobius_trousers = trousers(C.denim, a => {
  a.fill(rect(8, 4, 16, 2), C.leather[3]).fill(rect(14, 4, 4, 2), R.brass[4]).line(11, 8, 10, 28, C.denim[5], 0.5).line(21, 8, 22, 28, C.denim[5], 0.5);
});
item.mobius_shoes = () => {
  const a = new Art();
  for (const [x, y] of [[8, 5], [2, 16]]) a.solid(or(rrect(x + 11, y, 10, 10, 3), rrect(x, y + 4, 20, 7, 3)), C.leather, { bevel: 2, base: 0.72 }).fill(rect(x, y + 10, 21, 2), C.leather[0]).fill(rect(x + 7, y + 4, 5, 1), C.leather[5]).fill(rect(x + 9, y + 2, 4, 1), C.leather[5]);
  return a.outline();
};
item.variant_jacket = jacket(C.khaki, a => {
  a.fill(rect(15, 4, 2, 25), C.khaki[0]).fill(rect(15, 4, 1, 25), R.brass[3]);
  a.solid(poly([[10, 3], [15, 4], [14, 9]]), C.khaki, { bevel: 1, base: 0.85 }).solid(poly([[22, 3], [17, 4], [18, 9]]), C.khaki, { bevel: 1, base: 0.85 });
  a.solid(rrect(18, 12, 5, 5, 1), C.khaki, { bevel: 1, base: 0.7 }).fill(rect(9, 12, 5, 1), R.orange[2]).fill(rect(9, 14, 5, 1), R.orange[2]);
  a.fill(rect(8, 26, 16, 3), (x) => C.khaki[x % 3 ? 2 : 1]);
});

// ---------------------------------------------------------------- Temporal Loom (see models/block/temporal_loom.json)
const loomSide = lit => [lit ? 16 : 1, 2, t => {
  const a = new Art();
  plate(a, R.walnut, { base: 0.5, bevel: 2 });
  // rows 0-9 top crown, 10-21 the window, 22-31 the base
  a.solid(rect(0, 0, 32, 10), R.brass, { bevel: 2, base: 0.55 }).solid(rect(0, 22, 32, 10), R.brass, { bevel: 2, base: 0.45 });
  for (let i = 0; i < 4; i++) a.solid(disc(4 + i * 8, 27, 1.6), R.steel, { bevel: 1, base: 0.6 });
  for (let i = 0; i < 5; i++) a.fill(rect(3 + i * 6, 3, 3, 4), lit ? smooth(R.orange, 0.55 + 0.3 * Math.sin((t + i / 5) * TAU)) : R.walnut[1]);
  a.fill(rect(0, 10, 32, 12), '#0a0606');
  for (let i = 0; i < 9; i++) {
    const y0 = 11 + (i * 5) % 11;
    for (let x = 0; x < 32; x++) {
      const y = y0 + Math.sin((x / 32 * 2 + i * 0.37 - t) * TAU) * 1.6;
      if (y < 10.5 || y > 21) continue;
      const bead = Math.max(0, Math.sin((x / 16 - t * 2 + i * 0.29) * TAU));
      a.px(x, y, lit ? smooth(i % 3 ? R.teal : R.amber, 0.45 + bead * 0.5) : R.steel[1 + i % 2], lit ? 0.95 : 0.8);
    }
  }
  return a;
}];
const loomTop = lit => [lit ? 16 : 1, 2, t => {
  const a = new Art();
  plate(a, R.brass, { base: 0.55, bevel: 2 });
  a.solid(ring(16, 16, 13, 10), R.walnut, { bevel: 2, base: 0.5 }).fill(disc(16, 16, 10), '#0a0606');
  a.each((x, y) => {
    const d = Math.hypot(x + 0.5 - 16, y + 0.5 - 16);
    if (d < 9.6) {
      const w = Math.sin(Math.atan2(y + 0.5 - 16, x + 0.5 - 16) * 3 + d * 0.7 - t * TAU);
      a.px(x, y, lit ? smooth(R.teal, 1.05 - d * 0.07 + w * 0.16) : smooth(R.steel, 0.32 - d * 0.02 + w * 0.05));
    }
  });
  for (let i = 0; i < 8; i++) a.px(16 + Math.cos(i / 8 * TAU) * 14.4, 16 + Math.sin(i / 8 * TAU) * 14.4, R.brass[0]);
  return a;
}];
block.temporal_loom = loomSide(false);
block.temporal_loom_on = loomSide(true);
block.temporal_loom_top = loomTop(false);
block.temporal_loom_top_on = loomTop(true);

// ---------------------------------------------------------------- Alioth: one soft puff of smoke, tinted in the game
entity.alioth = () => {
  const a = new Art(64);
  const n = (x, y, s, seed) => {
    const ix = Math.floor(x / s), iy = Math.floor(y / s), f = v => v * v * (3 - 2 * v), fx = f(x / s - ix), fy = f(y / s - iy);
    const m = (p, q, k) => p + (q - p) * k;
    return m(m(hash(ix, iy, seed), hash(ix + 1, iy, seed), fx), m(hash(ix, iy + 1, seed), hash(ix + 1, iy + 1, seed), fx), fy);
  };
  a.each((x, y) => {
    const d = Math.hypot(x + 0.5 - 32, y + 0.5 - 32) / 32;
    const c = n(x, y, 16, 71) * 0.5 + n(x, y, 8, 72) * 0.3 + n(x, y, 4, 73) * 0.2;
    const alpha = clamp((1.02 - d - (1 - c) * 0.55) * 2.6, 0, 1);
    const v = Math.round(255 * clamp(0.5 + c * 0.55 - (y / 64) * 0.18, 0, 1));
    const p = a.get(x, y);
    p[0] = p[1] = p[2] = v; p[3] = alpha;
  });
  return a;
};

// ---------------------------------------------------------------- people (64x64, the vanilla player layout)
/** Paints a face of a body part in its own pixels: part(name, side) gives [x, y, w, h] on the sheet. */
const PERSON = {
  head: [0, 0, 8, 8, 8], hat: [32, 0, 8, 8, 8], body: [16, 16, 8, 12, 4], coat: [16, 32, 8, 12, 4],
  armR: [40, 16, 4, 12, 4], armL: [32, 48, 4, 12, 4], legR: [0, 16, 4, 12, 4], legL: [16, 48, 4, 12, 4],
};
const personSide = (part, side) => {
  const [u, v, w, h, d] = PERSON[part];
  return { top: [u + d, v, w, d], bottom: [u + d + w, v, w, d], right: [u, v + d, d, h], front: [u + d, v + d, w, h],
    left: [u + d + w, v + d, d, h], back: [u + d + w + d, v + d, w, h] }[side];
};
const SIDES = ['right', 'front', 'left', 'back'];
const tone = (c, k) => col(c).map(v => clamp(v * k, 0, 255));
const person = (o) => () => {
  const a = new Art(64), seed = o.seed || 1;
  const cloth = (part, c, { from = 0, to = 12, grain = 0.1, sides = ['top', 'bottom', ...SIDES] } = {}) => sides.forEach((s, n) => {
    const [x, y, w, h] = personSide(part, s), flat = s === 'top' || s === 'bottom';
    for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) {
      if (!flat && (j < from || j >= to)) continue;
      const edge = !flat && (i === 0 || i === w - 1) ? 0.93 : 1;
      a.px(x + i, y + j, tone(c, (1 + (hash(x + i, y + j, seed) - 0.5) * grain) * edge * (flat ? 1.03 : 1.04 - j * 0.012)));
    }
  });
  const dot = (part, side, i, j, c, k = 1) => { const [x, y] = personSide(part, side); a.px(x + i, y + j, c, k); };
  // skin
  for (const part of ['head', 'armR', 'armL']) cloth(part, o.skin, { grain: 0.05 });
  // clothes
  cloth('body', o.shirt);
  for (const part of ['armR', 'armL']) cloth(part, o.sleeve || o.shirt, { to: o.short ? 4 : 10, sides: ['top', ...SIDES] });
  for (const part of ['legR', 'legL']) {
    cloth(part, o.trousers);
    cloth(part, o.shoes, { from: 10, sides: ['bottom', ...SIDES] });
  }
  for (let i = 0; i < 8; i++) for (const s of ['front', 'back']) dot('body', s, i, 11, o.belt || '#2a1a10');
  for (let i = 0; i < 4; i++) for (const s of ['left', 'right']) dot('body', s, i, 11, o.belt || '#2a1a10');
  // neck and collar
  dot('body', 'front', 3, 0, o.skin); dot('body', 'front', 4, 0, o.skin);
  if (o.collar) for (const i of [2, 5]) { dot('body', 'front', i, 0, o.collar); dot('body', 'front', i === 2 ? 3 : 4, 1, o.collar); }
  if (o.tie) for (let j = 1; j < 8; j++) { dot('body', 'front', 3, j, o.tie); dot('body', 'front', 4, j, tone(o.tie, 0.82)); }
  if (o.badge) { dot('body', 'front', 6, 3, o.badge); dot('body', 'front', 6, 4, tone(o.badge, 0.8)); }
  // an open jacket or a robe, over the shirt
  if (o.jacket) {
    for (const s of ['left', 'back', 'right']) { const [x, y, w, h] = personSide('body', s); for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) a.px(x + i, y + j, tone(o.jacket, 1.02 - j * 0.012 + (hash(x + i, y + j, 5) - 0.5) * 0.08)); }
    for (let j = 0; j < 12; j++) for (const i of j < 3 ? [0, 1, 6, 7] : [0, 1, 2, 5, 6, 7]) dot('body', 'front', i, j, tone(o.jacket, 1.04 - j * 0.012));
    for (let j = 1; j < 5; j++) { dot('body', 'front', 1 + (j >> 1), j, tone(o.jacket, 1.35)); dot('body', 'front', 6 - (j >> 1), j, tone(o.jacket, 1.35)); }
    for (const part of ['armR', 'armL']) cloth(part, o.jacket, { to: 10, sides: ['top', ...SIDES] });
  }
  if (o.letters) text(a, 32, 22, 'TVA'.slice(0, 2), o.letters);
  if (o.trim) {
    for (const s of ['front', 'back']) for (let j = 0; j < 11; j++) { dot('body', s, 0, j, o.trim); dot('body', s, 7, j, o.trim); }
    for (let i = 0; i < 8; i++) dot('body', 'front', i, 7, o.trim);
    for (const part of ['armR', 'armL']) for (const s of SIDES) for (let i = 0; i < 4; i++) dot(part, s, i, 9, o.trim);
  }
  // face
  const F = (i, j, c, k) => dot('head', 'front', i, j, c, k);
  const eye = o.eyes || '#4a3524';
  F(1, 4, '#f4f0ea'); F(2, 4, eye); F(5, 4, eye); F(6, 4, '#f4f0ea');
  const brow = o.brow || o.hair;
  F(1, 3, brow, 0.85); F(2, 3, brow, 0.85); F(5, 3, brow, 0.85); F(6, 3, brow, 0.85);
  F(3, 5, tone(o.skin, 0.88)); F(4, 5, tone(o.skin, 0.84));
  F(3, 6, tone(o.skin, 0.66)); F(4, 6, tone(o.skin, 0.66));
  if (o.lips) { F(3, 6, o.lips); F(4, 6, o.lips); }
  if (o.moustache) for (const [i, k] of [[2, 1], [3, 1.1], [4, 1.1], [5, 1]]) F(i, 6, tone(o.moustache, k));
  if (o.beard) {
    for (let i = 0; i < 8; i++) { F(i, 7, tone(o.beard, 0.95)); if (i < 2 || i > 5) F(i, 6, o.beard); }
    F(2, 6, o.beard); F(5, 6, o.beard);
    for (const s of ['left', 'right']) for (let i = 0; i < 4; i++) for (const j of [6, 7]) dot('head', s, s === 'right' ? 7 - i : i, j, o.beard);
  }
  if (o.glasses) { for (const i of [1, 2, 5, 6]) { F(i, 3, o.glasses); F(i, 5, o.glasses, 0.6); } F(0, 4, o.glasses); F(3, 4, o.glasses); F(4, 4, o.glasses); F(7, 4, o.glasses); }
  if (o.scar) { F(5, 2, o.scar); F(5, 5, o.scar); F(6, 6, o.scar); }
  // hair: how far down each side of the head it comes
  if (o.hair) {
    const style = { short: [2, 4, 5], bob: [2, 7, 8], long: [2, 8, 8], buzz: [1, 2, 3], slick: [1, 5, 8], bun: [2, 4, 4] }[o.style || 'short'];
    const strand = (x, y, j) => a.px(x, y, tone(o.hair, 0.9 + hash(x, y >> 1, seed + 3) * 0.28 - j * 0.01));
    const over = (s, to) => { const [x, y, w] = personSide('head', s); for (let j = 0; j < to; j++) for (let i = 0; i < w; i++) strand(x + i, y + j, j); };
    { const [x, y, w, h] = personSide('head', 'top'); for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) strand(x + i, y + j, 0); }
    over('back', style[2]);
    for (const s of ['left', 'right']) {
      const [x, y] = personSide('head', s);
      for (let i = 0; i < 8; i++) { const fromFace = s === 'right' ? 7 - i : i; for (let j = 0; j < (fromFace < 2 ? Math.min(style[1], 4) : style[1]); j++) strand(x + i, y + j, j); }
    }
    over('front', style[0]);
    if (style[0] > 1) for (const i of [2 + (seed % 4), 3 + (seed % 4)]) F(i, 1, o.skin);
    F(0, 2, o.hair); F(7, 2, o.hair);
    if (style[1] > 6) for (let j = 3; j < 7; j++) { F(0, j, o.hair); F(7, j, o.hair); }
    if (o.style === 'bun') { const [x, y] = personSide('hat', 'back'); for (let j = 1; j < 5; j++) for (let i = 2; i < 6; i++) strand(x + i, y + j, j); }
  }
  if (o.crown) {
    for (const s of SIDES) { const [x, y, w] = personSide('hat', s); for (let i = 0; i < w; i++) { a.px(x + i, y + 2, tone(o.crown, 0.8 + hash(i, 2, 8) * 0.4)); if (s !== 'back') a.px(x + i, y + 1, tone(o.crown, i % 3 ? 0 : 1.1), i % 3 ? 0 : 1); } }
    const [x, y] = personSide('hat', 'front');
    for (const [i, j] of [[1, 1], [1, 0], [2, 1], [6, 1], [6, 0], [5, 1], [3, 3], [4, 3]]) a.px(x + i, y + j, tone(o.crown, 1.15));
  }
  if (o.cap) for (const s of ['top', ...SIDES]) { const [x, y, w, h] = personSide('hat', s); for (let j = 0; j < (s === 'top' ? h : 3); j++) for (let i = 0; i < w; i++) a.px(x + i, y + j, tone(o.cap, s !== 'top' && j === 2 ? 0.7 : 1 + (hash(i, j, 4) - 0.5) * 0.1)); }
  if (o.robe) {
    for (const s of SIDES) { const [x, y, w, h] = personSide('coat', s); for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) if (s !== 'front' || i < 3 || i > 4) a.px(x + i, y + j, tone(o.robe, 1.04 - j * 0.015 + (hash(x + i, y, 6) - 0.5) * 0.12)); }
  }
  return a;
};
const SKIN = ['#f0c8a4', '#d9a47a', '#a8714a', '#6f4630', '#e8b890'];
Object.assign(entity, {
  person_clerk_0: person({ seed: 1, skin: SKIN[0], hair: '#5a3218', style: 'bob', shirt: '#efe2c4', tie: '#c8641e', collar: '#fff6e0', trousers: '#6b4a2c', shoes: '#2c1a10', lips: '#b04a3a', badge: '#e8a23c' }),
  person_clerk_1: person({ seed: 2, skin: SKIN[2], hair: '#1c1310', style: 'buzz', shirt: '#e6d6b2', tie: '#7a3a14', collar: '#f8ecd0', trousers: '#4c4238', shoes: '#1e1512', glasses: '#3a2a1c', badge: '#e8a23c' }),
  person_clerk_2: person({ seed: 3, skin: SKIN[4], hair: '#b8742c', style: 'bun', shirt: '#c87a3a', sleeve: '#efe2c4', collar: '#efe2c4', trousers: '#5a3c24', shoes: '#2c1a10', lips: '#a8402e', glasses: '#7a4a1a' }),
  person_clerk_3: person({ seed: 4, skin: SKIN[3], hair: '#241812', style: 'long', shirt: '#f2e6cc', tie: '#d88a2a', collar: '#ffffff', trousers: '#7a5632', shoes: '#241610', lips: '#7a2e26', badge: '#e8a23c' }),
  person_clerk_4: person({ seed: 5, skin: SKIN[1], hair: '#8c8278', style: 'short', shirt: '#dccaa2', tie: '#5e4a34', collar: '#f4e8cc', trousers: '#4a3a2c', shoes: '#1e1512', moustache: '#8c8278' }),
  person_minuteman_0: person({ seed: 6, skin: SKIN[1], hair: '#2a1a12', style: 'buzz', shirt: '#33291f', trousers: '#2b241d', shoes: '#14100c' }),
  person_minuteman_1: person({ seed: 7, skin: SKIN[3], hair: '#17100c', style: 'bun', shirt: '#33291f', trousers: '#2b241d', shoes: '#14100c', lips: '#6e2a24' }),
  person_minuteman_2: person({ seed: 8, skin: SKIN[0], hair: '#6a4422', style: 'short', shirt: '#33291f', trousers: '#2b241d', shoes: '#14100c', scar: '#c07a62' }),
  person_judge_0: person({ seed: 9, skin: SKIN[2], hair: '#1a1210', style: 'bob', shirt: '#e8dcc0', tie: '#8a4a1a', jacket: '#4a2f22', robe: '#3c251a', trousers: '#33221a', shoes: '#15100c', lips: '#8a342a', badge: '#f0b048', trim: null }),
  person_mobius_0: person({ seed: 10, skin: SKIN[4], hair: '#b9b1a4', brow: '#8f877a', style: 'short', shirt: '#cdb489', tie: '#6e4a26', collar: '#e4d0a6', trousers: '#6a6660', shoes: '#33241a', moustache: '#a89f90', eyes: '#4a6a80' }),
  person_runner_0: person({ seed: 11, skin: SKIN[0], hair: '#7a4a22', style: 'short', shirt: '#4a7a5c', trousers: '#4a5468', shoes: '#c8c0b0', cap: '#a8452e' }),
  person_runner_1: person({ seed: 12, skin: SKIN[3], hair: '#1c1410', style: 'long', shirt: '#c8963c', trousers: '#3a3f55', shoes: '#8a2e22', lips: '#7a2e26' }),
  person_runner_2: person({ seed: 13, skin: SKIN[1], hair: '#c9a050', style: 'bob', shirt: '#7a4a7e', trousers: '#33363e', shoes: '#dcd4c4', glasses: '#24201c' }),
  person_bruiser_0: person({ seed: 14, skin: SKIN[1], hair: '#8a3a1c', style: 'long', beard: '#8a3a1c', shirt: '#6a5238', trousers: '#3f3226', shoes: '#221811', belt: '#c89a3a', short: true, scar: '#b0604a' }),
  person_bruiser_1: person({ seed: 15, skin: SKIN[3], hair: '#15100e', style: 'buzz', beard: '#15100e', shirt: '#7e2a22', trousers: '#2e2a2a', shoes: '#17120f', belt: '#a8a098', short: true, scar: '#a8705a' }),
  person_trickster_0: person({ seed: 16, skin: '#efd2b8', hair: '#14100f', style: 'slick', shirt: '#1f5a38', sleeve: '#1a3a28', trousers: '#16241c', shoes: '#12100e', belt: '#d8a838', trim: '#d8a838', crown: '#e8b83c', eyes: '#2e7a4c' }),
});

// ---------------------------------------------------------------- 6.0.0
item.tva_badge = [16, 3, t => {
  const a = new Art();
  // a leather wallet, folded open
  a.solid(rrect(4, 3, 24, 27, 3), R.brass, { bevel: 1, base: 0.16, grain: 0.1 });
  a.fill(rrect(5, 4, 22, 25, 2), (x, y) => tone('#4a2a18', 0.86 + (hash(x, y, 3) - 0.5) * 0.16 + (y < 6 ? 0.12 : 0)));
  // the shield
  const shield = poly([[8, 6], [16, 4.5], [24, 6], [24, 15], [16, 25], [8, 15]]);
  a.solid(shield, R.brass, { bevel: 2, base: 0.62 });
  a.fill(disc(16, 12.5, 5.4), at(R.brass, 0.22)).fill(disc(16, 12.5, 4.5), at(R.orange, 0.62));
  // the hourglass in the middle, running
  a.fill(poly([[13, 9], [19, 9], [16.4, 12.5], [19, 16], [13, 16], [15.6, 12.5]]), '#fff0cc');
  a.fill(rect(14, 15 - Math.round(t * 2), 4, 1 + Math.round(t * 2)), at(R.orange, 0.25));
  a.fill(rect(9, 26, 14, 2), at(R.brass, 0.75));
  const s = Math.floor(t * 26) - 5;
  for (let y = 5; y < 24; y++) { const x = 6 + s + (y >> 1); if (shield(x, y)) a.px(x, y, '#ffffff', 0.55); if (shield(x + 1, y)) a.px(x + 1, y, '#ffffff', 0.25); }
  return a.outline('#170c06');
}];
item.endless_battery = [16, 2, t => {
  const a = new Art();
  const violet = ['#1c0a30', '#3a1660', '#5e2a96', '#8a48cc', '#b478f0', '#dcb4ff', '#fff0ff'];
  a.fill(rect(10, 8, 12, 17), (x, y) => {
    const u = (x + 0.5 - 16) / 6, s = Math.sqrt(1 - u * u);
    return smooth(violet, 0.16 + s * 0.44 + Math.sin((y / 7 - t * 2 + Math.sin(x / 3) * 0.2) * TAU / 2 * 2) * 0.16);
  });
  // a small timeline that closes on itself
  for (let i = 0; i < 40; i++) { const p = i / 40 * TAU, x = 16 + Math.sin(p) * 4.4, y = 16.5 + Math.sin(p * 2) * 3; a.px(Math.floor(x), Math.floor(y), Math.abs(((i / 40 - t + 1) % 1) - 0.5) < 0.14 ? '#ffffff' : '#ffd88a', 0.95); }
  a.fill(rect(11, 9, 1, 15), '#ffffff', 0.5);
  a.solid(rrect(8, 4, 16, 5, 1), R.brass, { bevel: 2, base: 0.66 }).solid(rrect(8, 24, 16, 5, 1), R.brass, { bevel: 2, base: 0.66 });
  a.solid(rect(13, 2, 6, 2), R.brass, { bevel: 1, base: 0.85 });
  a.solid(rect(8, 9, 2, 15), R.brass, { bevel: 1, base: 0.55 }).solid(rect(22, 9, 2, 15), R.brass, { bevel: 1, base: 0.42 });
  return a.outline('#12061c');
}];
entity.person_remains_0 = person({ seed: 17, skin: '#7a4d33', hair: '#120e0d', style: 'short', shirt: '#3b1d5c', collar: '#d8a838', jacket: '#4a2478', robe: '#35185a', trousers: '#241235', shoes: '#120a1a', trim: '#d8a838', belt: '#d8a838', eyes: '#5a3a24' });
entity.person_ob_0 = person({ seed: 23, skin: '#e2b48c', hair: '#2a1c14', style: 'short', shirt: '#d8c9a4', tie: '#8a3d1c', collar: '#f0e4c4', jacket: '#8a5a2c', trousers: '#5a4128', shoes: '#1d120b', belt: '#c8641e', eyes: '#3a2a1e' });

// ---------------------------------------------------------------- PNG writer
const crcT = Array.from({ length: 256 }, (_, n) => { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; return c >>> 0; });
const crc = b => { let c = 0xffffffff; for (const v of b) c = crcT[(c ^ v) & 255] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; };
const chunk = (type, data) => {
  const b = Buffer.alloc(12 + data.length);
  b.writeUInt32BE(data.length, 0); b.write(type, 4, 'latin1'); data.copy(b, 8);
  b.writeUInt32BE(crc(b.subarray(4, 8 + data.length)), 8 + data.length);
  return b;
};
function png(frames) {
  const w = frames[0].w, fh = frames[0].h, h = fh * frames.length, raw = Buffer.alloc(h * (w * 4 + 1));
  frames.forEach((f, n) => f.each((x, y) => {
    const p = f.get(x, y), o = (n * fh + y) * (w * 4 + 1) + 1 + x * 4;
    for (let i = 0; i < 3; i++) raw[o + i] = clamp(Math.round(p[i]), 0, 255);
    raw[o + 3] = Math.round(p[3] * 255);
  }));
  const head = Buffer.alloc(13);
  head.writeUInt32BE(w, 0); head.writeUInt32BE(h, 4); head[8] = 8; head[9] = 6;
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', head),
    chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
}

/** Since 1.21.2 worn sheets live in entity/equipment, one folder per layer: pass --equipment. */
const wornPath = name => process.argv.includes('--equipment')
  ? 'entity/equipment/humanoid' + (name.endsWith('2') ? '_leggings/' : '/') + name.replace(/_layer_\d/, '') + '.png'
  : 'models/armor/' + name + '.png';
let count = 0;
for (const [dir, set] of Object.entries({ item, block, entity, armor })) {
  if (dir === 'entity' && !process.argv.includes('--entity')) continue;
  for (const [name, def] of Object.entries(set)) {
    const [n, time, paint] = Array.isArray(def) ? def : [1, 0, def];
    const file = path.join(OUT, dir === 'armor' ? wornPath(name) : dir + '/' + name + '.png');
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, png(Array.from({ length: n }, (_, i) => paint(i / n))));
    if (n > 1) fs.writeFileSync(file + '.mcmeta', JSON.stringify({ animation: { frametime: time } }) + '\n');
    count++;
  }
}
console.log(count + ' textures written');
