// Makes the installers' pictures from the brand icons, into installer/<windows|macos>/build:
//   node make-art.mjs windows   (before Inno Setup)
//     kotlingo.ico            the setup and uninstall icon: the main Kotlin Go rocket
//     wizard-large-*.bmp      the welcome and finish panel, at 100% and 200%
//     wizard-small-*.bmp      the logo in the corner of the other pages
//     rocket-NN.bmp           the flying rocket shown while installing, as on the phone while a project loads
//   node make-art.mjs macos     (before productbuild)
//     background*.png         the panel under the installer's list of steps, for light and dark mode
//     icon.png                the main rocket, at the top of the welcome and finish pages
//   node make-art.mjs terminal [ps1]
//     prints the rocket card's frames for the terminal, which install.sh (and, with ps1, install.ps1) carry
// It needs sharp:  npm install --no-save sharp
import sharp from 'sharp';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const platform = process.argv[2];
if (!['windows', 'macos', 'terminal'].includes(platform)) {
  console.error('Usage: node make-art.mjs <windows|macos|terminal>');
  process.exit(1);
}
const out = join(here, platform, 'build');
const icons = join(here, '../brand/icons/light');
const main = readFileSync(join(icons, 'kotlin-go-01-primary.svg'));
const blue = readFileSync(join(icons, 'kotlin-go-02-default.svg'), 'utf8');
if (platform !== 'terminal') mkdirSync(out, { recursive: true });

/** 24-bit BMP, the format Inno Setup's wizard reads. */
async function bmp(image, file) {
  const { data, info } = await image.flatten({ background: '#ffffff' }).removeAlpha().raw().toBuffer({ resolveWithObject: true });
  const row = Math.ceil((info.width * 3) / 4) * 4;
  const bytes = Buffer.alloc(54 + row * info.height);
  bytes.write('BM', 0);
  bytes.writeUInt32LE(bytes.length, 2);
  bytes.writeUInt32LE(54, 10);
  bytes.writeUInt32LE(40, 14);
  bytes.writeInt32LE(info.width, 18);
  bytes.writeInt32LE(info.height, 22);
  bytes.writeUInt16LE(1, 26);
  bytes.writeUInt16LE(24, 28);
  bytes.writeUInt32LE(row * info.height, 34);
  for (let y = 0; y < info.height; y++) {
    const target = 54 + (info.height - 1 - y) * row; // rows go bottom-up
    for (let x = 0; x < info.width; x++) {
      const source = (y * info.width + x) * 3;
      bytes[target + x * 3] = data[source + 2];
      bytes[target + x * 3 + 1] = data[source + 1];
      bytes[target + x * 3 + 2] = data[source];
    }
  }
  writeFileSync(join(out, file), bytes);
}

const png = (svg, size) => sharp(svg, { density: Math.ceil((72 * size) / 108) * 2 }).resize(size, size).png().toBuffer();

if (platform === 'terminal') {
  await terminalArt();
} else {
  if (platform === 'windows') await windowsArt();
  else await macosArt();
  console.log(`Installer art for ${platform} in ${out}`);
}

async function windowsArt() {
  // ---- Icon: PNG images inside an .ico, which Windows Vista and newer read. -----------------------------
  const sizes = [16, 24, 32, 48, 64, 128, 256];
  const images = await Promise.all(sizes.map((size) => png(main, size)));
  const header = Buffer.alloc(6 + 16 * sizes.length);
  header.writeUInt16LE(1, 2);
  header.writeUInt16LE(sizes.length, 4);
  let offset = header.length;
  sizes.forEach((size, i) => {
    const entry = 6 + 16 * i;
    header[entry] = size === 256 ? 0 : size;
    header[entry + 1] = size === 256 ? 0 : size;
    header.writeUInt16LE(1, entry + 4);
    header.writeUInt16LE(32, entry + 6);
    header.writeUInt32LE(images[i].length, entry + 8);
    header.writeUInt32LE(offset, entry + 12);
    offset += images[i].length;
  });
  writeFileSync(join(out, 'kotlingo.ico'), Buffer.concat([header, ...images]));

  // ---- Welcome panel: the main rocket over the site's night-sky violet. --------------------------------
  const panel = (w, h) => Buffer.from(`<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}" viewBox="0 0 164 314" preserveAspectRatio="none">
    <defs>
      <linearGradient id="sky" x1="0" y1="0" x2="0.4" y2="1"><stop offset="0" stop-color="#2a1a5e"/><stop offset="1" stop-color="#0f0b1f"/></linearGradient>
      <radialGradient id="glow" cx="0.5" cy="0.34" r="0.55"><stop offset="0" stop-color="#7f52ff" stop-opacity="0.6"/><stop offset="1" stop-color="#7f52ff" stop-opacity="0"/></radialGradient>
    </defs>
    <rect width="164" height="314" fill="url(#sky)"/>
    <rect width="164" height="314" fill="url(#glow)"/>
    <g fill="#ffffff"><circle cx="22" cy="40" r="0.9" opacity="0.6"/><circle cx="140" cy="28" r="0.7" opacity="0.5"/><circle cx="128" cy="92" r="1" opacity="0.6"/><circle cx="30" cy="150" r="0.6" opacity="0.4"/><circle cx="148" cy="186" r="0.8" opacity="0.5"/><circle cx="16" cy="232" r="0.7" opacity="0.4"/><circle cx="120" cy="268" r="0.6" opacity="0.4"/></g>
    <text x="82" y="212" text-anchor="middle" font-family="Segoe UI, Arial, sans-serif" font-weight="700" font-size="19" fill="#ffffff">Kotlin Go</text>
    <text x="82" y="232" text-anchor="middle" font-family="Segoe UI, Arial, sans-serif" font-size="9.5" fill="#cfc4ff">Native Android at the</text>
    <text x="82" y="244" text-anchor="middle" font-family="Segoe UI, Arial, sans-serif" font-size="9.5" fill="#cfc4ff">speed of save</text>
    <text x="82" y="298" text-anchor="middle" font-family="Consolas, monospace" font-size="8.5" fill="#9d8cff">$ kotlingo start</text>
  </svg>`);
  // The modern wizard's panel is 240 x 459 at 100%: the design's 164 x 314, scaled.
  for (const scale of [1, 2]) {
    const w = 240 * scale, h = 459 * scale, unit = w / 164, s = Math.round(88 * unit);
    const logo = await png(main, s);
    await bmp(sharp(await sharp(panel(w, h)).composite([{ input: logo, left: Math.round((w - s) / 2), top: Math.round(70 * unit) }]).png().toBuffer()), `wizard-large-${scale * 100}.bmp`);
    await bmp(sharp(await png(main, 58 * scale)), `wizard-small-${scale * 100}.bmp`);
  }

  // ---- The flying rocket: the blue rocket hovering over a flickering flame, as in the phone's loader. ---
  // Its first two shapes are the flame; the flame grows from where it meets the rocket (FLAME_TOP).
  const FRAMES = 20;
  const SIZE = 192; // shown at 96 px, sharp at 200%
  const FLAME_TOP = 69.52;
  const svgOpen = blue.slice(0, blue.indexOf('</defs>') + 7);
  const shapes = blue.slice(blue.indexOf('</defs>') + 7, blue.lastIndexOf('</svg>'));
  const tile = shapes.match(/<rect[^>]*\/>/)[0];
  const paths = [...shapes.matchAll(/<path[^>]*\/>/g)].map((m) => m[0]);
  const flame = paths.slice(0, 2).join('');
  const body = paths.slice(2).join('');
  for (let i = 0; i < FRAMES; i++) {
    const t = i / FRAMES; // one hover cycle, 2.2 s
    const hover = -Math.cos(t * 2 * Math.PI); // eased up and down, like FastOutSlowIn reversing
    const lift = hover * 108 * 0.04;
    const flicker = (i * 0.11) / 0.14; // 0.14 s each way, sampled every 0.11 s
    const phase = flicker % 2 < 1 ? flicker % 1 : 1 - (flicker % 1);
    const burn = 0.7 + 0.45 * phase;
    const frame = `${svgOpen}${tile}<g filter="url(#glow)" transform="translate(0 ${lift.toFixed(2)})">` +
      `<g opacity="${(0.75 + 0.25 * burn).toFixed(2)}" transform="translate(0 ${FLAME_TOP}) scale(1 ${burn.toFixed(3)}) translate(0 ${-FLAME_TOP})">${flame}</g>` +
      `${body}</g></svg>`;
    await bmp(sharp(Buffer.from(frame), { density: 300 }).resize(SIZE, SIZE), `rocket-${String(i).padStart(2, '0')}.bmp`);
  }
}

// ---- macOS: the Installer app draws its list of steps over the background's left side; the logo and
// name sit under that list. Drawn at 2x and marked 144 dpi, so Retina screens show it sharp at 180 x 200 pt.
async function macosArt() {
  for (const [file, name, tagline] of [['background.png', '#1d1640', '#6b5fa5'], ['background-dark.png', '#ffffff', '#cfc4ff']]) {
    const text = Buffer.from(`<svg xmlns="http://www.w3.org/2000/svg" width="360" height="400" viewBox="0 0 180 200">
      <text x="90" y="138" text-anchor="middle" font-family="Helvetica Neue, Segoe UI, Arial, sans-serif" font-weight="700" font-size="17" fill="${name}">Kotlin Go</text>
      <text x="90" y="156" text-anchor="middle" font-family="Helvetica Neue, Segoe UI, Arial, sans-serif" font-size="10" fill="${tagline}">Native Android at the speed of save</text>
    </svg>`);
    const logo = await png(main, 144);
    await sharp(text).composite([{ input: logo, left: 108, top: 96 }]).withMetadata({ density: 144 }).png().toFile(join(out, file));
  }
  await sharp(await png(main, 256)).toFile(join(out, 'icon.png'));
}

// ---- Terminal: the install scripts' rocket card, 24 x 12 characters, in three sizes of block pixels
// (quadrants 2 x 2, sextants 2 x 3, octants 2 x 4 per character), for the terminals that draw each.
// Each character is two colours: a block shape in one over a background in the other, chosen to match
// its pixels best; empty pixels show the terminal's own background, and a character that holds only a
// star is a single Braille dot. True colour, with an xterm-256 fallback. Printed as shell-quotable lines:
//   ROCKET_COLOURS  Aa:rrggbb:xterm256 ..., a colour's capital sets it as the foreground, its small letter
//                   as the background ("m" is skipped, as it ends the terminal's colour codes)
//   SPIN_ORDER      the spin frames to show, a twentieth of a second each
// and for each of QUADRANT, SEXTANT and OCTANT (with "ps1", PowerShell lines instead: see the end):
//   <size>_FLYING   24 frames, a tenth of a second each: the blue rocket hovers (eased), its flame
//                   flickers between three lengths every 0.14 s (as in the phone's loader), and stars
//                   stream down past it, the near ones twice as fast
//   <size>_LEAVING  8 frames: the blue rocket's pixels go out, in a scattered order, and the stars fade
//   <size>_TYPING   16 frames: the main Kotlin Go icon typed into the welcome box, character by character
//                   in reading order behind a cursor; the last frame is the whole icon
//   <size>_SPIN     24 frames: the icon turned about its upright axis in 15 degree steps, face on first;
//                   SPIN_ORDER plays them three times round, fast slowing to still, ending face on
// Frames are split by spaces and rows by "/"; "~" clears the background, "_" is an empty character.
async function terminalArt() {
  const COLS = 24, ROWS = 12, RW = 40, TICKS = 24, LEAVING = 8, TYPING = 16, SPIN = 24, SPIN_STEPS = 40;
  const FLAME_TOP = 69.52;
  const noGlow = (text) => text.replace(/filter="[^"]*"/g, '');

  // The characters for each pixel pattern, pixels numbered left to right, then top to bottom.
  const quadrant = [...' ▘▝▀▖▌▞▛▗▚▐▜▄▙▟█'];
  const sextant = Array.from({ length: 64 }, (_, n) => (n === 0 ? ' ' : n === 21 ? '▌' : n === 42 ? '▐' : n === 63 ? '█'
    : String.fromCodePoint(0x1fb00 + n - 1 - (n > 21) - (n > 42))));
  const octant = [];
  const others = { 0: 0x20, 1: 0x1cea8, 2: 0x1ceab, 3: 0x1fb82, 5: 0x2598, 10: 0x259d, 15: 0x2580, 20: 0x1fbe6, 40: 0x1fbe7,
    63: 0x1fb85, 64: 0x1cea3, 80: 0x2596, 85: 0x258c, 90: 0x259e, 95: 0x259b, 128: 0x1cea0, 160: 0x2597, 165: 0x259a,
    170: 0x2590, 175: 0x259c, 192: 0x2582, 240: 0x2584, 245: 0x2599, 250: 0x259f, 252: 0x2586, 255: 0x2588 };
  for (let n = 0, next = 0x1cd00; n < 256; n++) octant.push(String.fromCodePoint(n in others ? others[n] : next++));
  const SIZES = { QUADRANT: [2, quadrant], SEXTANT: [3, sextant], OCTANT: [4, octant] };

  // A rocket icon's flame (its first two shapes) and body, drawn into RW x rh pixels of the given shape.
  const rocket = async (svg, rh, tall) => {
    const svgOpen = svg.slice(0, svg.indexOf('</defs>') + 7);
    const shapes = svg.slice(svgOpen.length, svg.lastIndexOf('</svg>'));
    const paths = [...shapes.matchAll(/<path[^>]*\/>/g)].map((m) => m[0]);
    const flamed = (burn) =>
      `<g transform="translate(0 ${FLAME_TOP}) scale(1 ${burn}) translate(0 ${-FLAME_TOP})">${paths.slice(0, 2).join('')}</g>${paths.slice(2).join('')}`;
    const whole = Buffer.from(noGlow(`${svgOpen}${flamed(1.15)}</svg>`));
    const pxPerUnit = (await sharp(whole, { density: 400 }).metadata()).width / 108;
    const { info } = await sharp(whole, { density: 400 }).trim({ threshold: 1 }).toBuffer({ resolveWithObject: true });
    const box = { x: -info.trimOffsetLeft / pxPerUnit, y: -info.trimOffsetTop / pxPerUnit, w: info.width / pxPerUnit, h: info.height / pxPerUnit };
    const unit = Math.max(box.h / (rh * tall), box.w / RW);
    const viewBox = `${box.x + box.w / 2 - (unit * RW) / 2} ${box.y} ${unit * RW} ${unit * rh * tall}`;
    // Turned about its upright axis by `turn` (radians): squeezed by its cosine, mirrored past a quarter
    // turn, and lit by how squarely it faces us, its back a little darker.
    const centre = box.x + box.w / 2;
    return async (burn, turn = 0) => {
      const facing = Math.cos(turn);
      const squeeze = Math.sign(facing || 1) * Math.max(Math.abs(facing), 0.04);
      const light = (0.45 + 0.55 * Math.abs(facing)) * (facing < 0 ? 0.8 : 1);
      const turned = `<g transform="translate(${centre} 0) scale(${squeeze} 1) translate(${-centre} 0)">${flamed(burn)}</g>`;
      const one = svgOpen.replace(/viewBox="[^"]*"/, `viewBox="${viewBox}"`).replace(/ width="[^"]*"/, ` width="${RW * 8}"`)
        .replace(/ height="[^"]*"/, ` height="${Math.round(rh * tall * 8)}"`) + `${turned}</svg>`;
      const { data } = await sharp(Buffer.from(noGlow(one)), { density: 300 }).resize(RW, rh, { fit: 'fill' }).ensureAlpha().raw()
        .toBuffer({ resolveWithObject: true });
      return Array.from({ length: RW * rh }, (_, p) => (data[p * 4 + 3] < 128 ? null
        : [0, 1, 2].map((k) => Math.min(255, Math.round(data[p * 4 + k] * light)))));
    };
  };

  const STARS = [[1, 0.1, 1], [4, 0.7, 2], [7, 0.38, 1], [2, 0.5, 2], [44, 0.21, 2], [46, 0.58, 1], [47, 0.88, 2], [42, 0, 1], [9, 0.92, 1], [39, 0.79, 1], [45, 0.42, 1], [0, 0.83, 2]];
  const dim = [92, 96, 150], near = [180, 200, 255];
  const hoverAt = (tick) => -Math.cos((tick / TICKS) * 2 * Math.PI);
  const burnAt = (tick) => {
    const flicker = (tick * 0.1) / 0.14;
    const phase = Math.floor(flicker) % 2 === 0 ? flicker % 1 : 1 - (flicker % 1);
    return phase < 0.34 ? 0 : phase < 0.67 ? 1 : 2;
  };
  const order = (i) => ((i * 2654435761) >>> 0) / 4294967296; // a fixed random order
  const distance = (a, b) => (a[0] - b[0]) ** 2 + (a[1] - b[1]) ** 2 + (a[2] - b[2]) ** 2;
  const mean = (list) => [0, 1, 2].map((k) => list.reduce((sum, c) => sum + c[k], 0) / list.length);

  // Each size's frames as characters: { glyph, fg, bg } or null.
  const cells = {};
  for (const [size, [rows, glyphs]] of Object.entries(SIZES)) {
    const PW = COLS * 2, PH = ROWS * rows, RH = Math.round((44 * rows) / 4);
    const tall = 4 / rows; // a pixel's height in widths
    const lift = Math.floor((PH - RH) / 2), left = (PW - RW) / 2;
    const blueAt = await rocket(blue, RH, tall);
    const mainAt = await rocket(main.toString(), RH, tall);
    const flames = [await blueAt(0.7), await blueAt(0.92), await blueAt(1.15)];
    const landed = await mainAt(1);
    const place = (grid, pixels, up) => pixels.forEach((c, i) => { if (c) grid[lift + up + Math.floor(i / RW)][left + (i % RW)] = { c }; });
    // Stars move a whole card height (speed 1) or two in the 24 ticks, so the loop is seamless.
    const sky = (tick, keep) => {
      const grid = Array.from({ length: PH }, () => Array(PW).fill(null));
      STARS.forEach(([x, y, speed], s) => {
        if (keep(s)) grid[Math.floor(y * PH + (tick * speed * PH) / TICKS) % PH][x] = { c: speed === 2 ? near : dim, star: true };
      });
      return grid;
    };
    const flying = [], leaving = [];
    for (let tick = 0; tick < TICKS; tick++) {
      const grid = sky(tick, () => true);
      place(grid, flames[burnAt(tick)], Math.round(hoverAt(tick) * lift));
      flying.push(grid);
    }
    for (let step = 1; step <= LEAVING; step++) {
      const tick = 6 + step, share = step / LEAVING; // from where the hover is level
      const grid = sky(tick, (s) => order(s + 7) > share);
      place(grid, flames[burnAt(tick)].map((c, i) => (order(i) < share ? null : c)), 0);
      leaving.push(grid);
    }
    const mainGrid = sky(0, () => false);
    place(mainGrid, landed, 0);
    // The main icon turned round in SPIN steps, face on first; SPIN_ORDER plays them.
    const spin = [];
    for (let k = 0; k < SPIN; k++) {
      const grid = sky(0, () => false);
      place(grid, await mainAt(1, (2 * Math.PI * k) / SPIN), 0);
      spin.push(grid);
    }

    const toCells = (grid) => Array.from({ length: ROWS }, (_, row) => Array.from({ length: COLS }, (_, col) => {
      const pixels = [];
      for (let r = 0; r < rows; r++) pixels.push(grid[row * rows + r][col * 2], grid[row * rows + r][col * 2 + 1]);
      const lit = pixels.map((p, k) => (p ? k : -1)).filter((k) => k >= 0);
      if (!lit.length) return null;
      if (lit.every((k) => pixels[k].star)) {
        const bits = lit.reduce((b, k) => b | [[0x01, 0x08], [0x02, 0x10], [0x04, 0x20], [0x40, 0x80]][Math.min(3, Math.floor(((Math.floor(k / 2) + 0.5) * 4) / rows))][k % 2], 0);
        return { glyph: String.fromCodePoint(0x2800 + bits), fg: mean(lit.map((k) => pixels[k].c)) };
      }
      if (lit.length < pixels.length) {
        return { glyph: glyphs[lit.reduce((mask, k) => mask | (1 << k), 0)], fg: mean(lit.map((k) => pixels[k].c)) };
      }
      // All lit: the split into a foreground and a background colour that strays least from them.
      const colours = pixels.map((p) => p.c);
      let best = null;
      for (let mask = 1; mask < 1 << pixels.length; mask++) {
        const front = colours.filter((_, k) => mask & (1 << k)), back = colours.filter((_, k) => !(mask & (1 << k)));
        const fg = mean(front), bg = back.length ? mean(back) : null;
        const error = front.reduce((e, c) => e + distance(c, fg), 0) + back.reduce((e, c) => e + distance(c, bg), 0);
        if (!best || error < best.error - 1) best = { error, glyph: glyphs[mask], fg, bg };
      }
      return { glyph: best.glyph, fg: best.fg, bg: best.bg };
    }));
    cells[size] = { flying: flying.map(toCells), leaving: leaving.map(toCells), main: toCells(mainGrid), spin: spin.map(toCells) };
  }

  // 24 colours for all characters (k-means, the main icon counted three times), and the cursor's.
  const closest = (p, colours) => colours.reduce((best, c, i) => (distance(p, c) < distance(p, colours[best]) ? i : best), 0);
  const kmeans = (points, k) => {
    const sorted = [...points].sort((a, b) => a[0] + a[1] + a[2] - (b[0] + b[1] + b[2]));
    let centres = Array.from({ length: k }, (_, i) => sorted[Math.floor(((i + 0.5) * sorted.length) / k)]);
    for (let round = 0; round < 30; round++) {
      const sums = centres.map(() => [0, 0, 0, 0]);
      for (const p of points) { const s = sums[closest(p, centres)]; s[0] += p[0]; s[1] += p[1]; s[2] += p[2]; s[3]++; }
      centres = sums.map((s, i) => (s[3] ? [s[0] / s[3], s[1] / s[3], s[2] / s[3]] : centres[i]));
    }
    return centres.map((c) => c.map(Math.round));
  };
  const used = Object.values(cells).flatMap((set) => [...set.flying, ...set.spin, set.main, set.main]).flat(2).filter(Boolean)
    .flatMap((c) => (c.bg ? [c.fg, c.bg] : [c.fg]));
  const colours = [...kmeans(used, 24), [232, 224, 255]];
  const CURSOR = { glyph: '█', fg: colours[24] };
  const cube = [0, 95, 135, 175, 215, 255];
  const xterm = [];
  for (let r = 0; r < 6; r++) for (let g = 0; g < 6; g++) for (let b = 0; b < 6; b++) xterm.push([16 + 36 * r + 6 * g + b, [cube[r], cube[g], cube[b]]]);
  const fallback = (c) => xterm.reduce((best, x) => (distance(c, x[1]) < distance(c, best[1]) ? x : best))[0];
  const FRONT = 'ABCDEFGHIJKLMNOPQRSTUVWXY', BACK = 'abcdefghijklnopqrstuvwxyz';
  const hex = (c) => c.map((v) => v.toString(16).padStart(2, '0')).join('');
  const encode = (frame) => frame.map((line) => {
    let text = '', fg = -1, bg = -1;
    for (const cell of line) {
      if (!cell) {
        if (bg !== -1) { text += '~'; bg = -1; }
        text += '_';
        continue;
      }
      const f = closest(cell.fg, colours), b = cell.bg ? closest(cell.bg, colours) : -1;
      if (b !== bg) { text += b === -1 ? '~' : BACK[b]; bg = b; }
      if (f !== fg) { text += FRONT[f]; fg = f; }
      text += cell.glyph;
    }
    return text;
  }).join('/');
  const typed = (icon) => {
    const filled = icon.flat().map((cell, i) => (cell ? i : -1)).filter((i) => i >= 0);
    return Array.from({ length: TYPING }, (_, k) => {
      const last = filled[Math.ceil(((k + 1) * filled.length) / TYPING) - 1];
      return icon.map((line, row) => line.map((cell, col) => {
        const i = row * COLS + col;
        if (i <= last) return cell;
        return k < TYPING - 1 && i === last + 1 ? CURSOR : null;
      }));
    });
  };

  const palette = colours.map((c, i) => `${FRONT[i]}${BACK[i]}:${hex(c)}:${fallback(c)}`).join(' ');
  // Three times round in SPIN_STEPS frames, slowing to a stop (ease-out): early frames skip several steps.
  const spinOrder = Array.from({ length: SPIN_STEPS }, (_, i) => Math.round(3 * SPIN * (1 - (1 - (i + 1) / SPIN_STEPS) ** 3)) % SPIN).join(' ');
  if (process.argv[3] === 'ps1') {
    // install.ps1 stays ASCII (irm | iex may not read the download as UTF-8): each size's four frame
    // lists, one per line, as base64 of their UTF-8.
    console.log(`$RocketColours = '${palette}'`);
    console.log(`$SpinOrder = '${spinOrder}'`);
    for (const [size, set] of Object.entries(cells)) {
      const lists = [set.flying, set.leaving, typed(set.main), set.spin].map((list) => list.map(encode).join(' ')).join('\n');
      console.log(`$Rocket${size[0]}${size.slice(1).toLowerCase()} = '${Buffer.from(lists).toString('base64')}'`);
    }
    return;
  }
  console.log(`ROCKET_COLOURS='${palette}'`);
  console.log(`SPIN_ORDER='${spinOrder}'`);
  for (const [size, set] of Object.entries(cells)) {
    console.log(`${size}_FLYING='${set.flying.map(encode).join(' ')}'`);
    console.log(`${size}_LEAVING='${set.leaving.map(encode).join(' ')}'`);
    console.log(`${size}_TYPING='${typed(set.main).map(encode).join(' ')}'`);
    console.log(`${size}_SPIN='${set.spin.map(encode).join(' ')}'`);
  }
}
