// Run from the project root: node codex-artifacts/stage_20/audit-font.cjs
const fs = require('node:fs');
const crypto = require('node:crypto');
const file = 'app/src/main/res/font/russo_one_regular.ttf';
const b = fs.readFileSync(file);
const u16 = p => b.readUInt16BE(p), u32 = p => b.readUInt32BE(p);
let cmap;
for (let i = 0; i < u16(4); i++) {
  const p = 12 + i * 16;
  if (b.toString('ascii', p, p + 4) === 'cmap') cmap = u32(p + 8);
}
if (cmap === undefined) throw Error('Missing cmap');
const maps = [];
for (let i = 0; i < u16(cmap + 2); i++) {
  const p = cmap + 4 + i * 8, platform = u16(p), encoding = u16(p + 2);
  if (platform === 0 || platform === 3 && [1, 10].includes(encoding)) maps.push(cmap + u32(p + 4));
}
function glyph(cp, p) {
  if (u16(p) === 12) {
    for (let i = 0; i < u32(p + 12); i++) {
      const q = p + 16 + i * 12;
      if (cp >= u32(q) && cp <= u32(q + 4)) return u32(q + 8) + cp - u32(q);
    }
  } else if (u16(p) === 4 && cp <= 65535) {
    const n = u16(p + 6) / 2, end = p + 14, start = end + 2 * n + 2;
    const delta = start + 2 * n, range = delta + 2 * n;
    for (let i = 0; i < n; i++) if (cp >= u16(start + 2 * i) && cp <= u16(end + 2 * i)) {
      const offset = u16(range + 2 * i);
      const id = offset ? u16(range + 2 * i + offset + 2 * (cp - u16(start + 2 * i))) : cp;
      return id ? (id + u16(delta + 2 * i)) & 65535 : 0;
    }
  }
  return 0;
}
const sets = { Ukrainian: 'ҐґЄєІіЇї', ASCII: Array.from({length:95},(_,i)=>String.fromCharCode(32+i)).join(''),
  Spanish: 'ÁáÉéÍíÓóÚúÜüÑñ¿¡', Apostrophes: "'’ʼ" };
const lines = ['# Glyph audit', '', `File: ${file}`, `SHA-256: ${crypto.createHash('sha256').update(b).digest('hex')}`, '',
  'Command: `node codex-artifacts/stage_20/audit-font.cjs`', '', '| Set | Code point | Character | cmap glyph |', '|---|---|---|---|'];
for (const [set, chars] of Object.entries(sets)) for (const char of chars) {
  const cp = char.codePointAt(0), id = maps.map(p => glyph(cp, p)).find(Boolean) || 0;
  lines.push(`| ${set} | U+${cp.toString(16).toUpperCase().padStart(4, '0')} | ${JSON.stringify(char).replaceAll('|','&#124;').replaceAll('`','&#96;')} | ${id || 'MISSING'} |`);
}
lines.push('', 'This checks Unicode cmap coverage, not shaping, visual quality or accessibility. Russo One remains unchanged for RU. U+02BC is absent; an explicit apostrophe policy or tested font fallback must be selected before enabling Ukrainian. No additional language or font is enabled.');
fs.writeFileSync('codex-artifacts/stage_20/glyph-audit.md', lines.join('\n') + '\n');
