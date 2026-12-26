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

let count = 0;
for (const [dir, set] of Object.entries({ item, block, entity })) {
  if (dir === 'entity' && !process.argv.includes('--entity')) continue;
  fs.mkdirSync(path.join(OUT, dir), { recursive: true });
  for (const [name, def] of Object.entries(set)) {
    const [n, time, paint] = Array.isArray(def) ? def : [1, 0, def];
    const file = path.join(OUT, dir, name + '.png');
    fs.writeFileSync(file, png(Array.from({ length: n }, (_, i) => paint(i / n))));
    if (n > 1) fs.writeFileSync(file + '.mcmeta', JSON.stringify({ animation: { frametime: time } }) + '\n');
    count++;
  }
}
console.log(count + ' textures written');
