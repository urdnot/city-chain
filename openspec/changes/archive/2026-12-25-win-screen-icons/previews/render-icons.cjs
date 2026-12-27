const fs = require('node:fs');
const path = require('node:path');
const sharp = require(process.env.WIN_ICON_SHARP || 'sharp');

const out = __dirname;
const viewport = 256;
const fill = (d, holes = false) => ({ d, fill: true, holes });
const stroke = (d, width, cap = 'round', join = 'round') => ({ d, width, cap, join });
const group = (name, children, mirror = false) => ({ name, children, mirror });

// Every icon uses exactly this lower composition.
const leftLaurel = [
    stroke('M53 217 C24 197 13.5 171 18 145 C23 116 36 90 58 76', 2.8),
    fill('M46 85 C50 70 60 65 68 64 C66 76 58 84 46 85 Z'),
    fill('M38 95 C29 88 29 76 34 68 C41 76 43 88 38 95 Z'),
    fill('M32 104 C42 92 52 89 62 91 C56 102 45 107 32 104 Z'),
    fill('M25 120 C15 113 13 101 19 90 C27 100 30 111 25 120 Z'),
    fill('M21 130 C30 118 42 113 52 115 C47 126 36 133 21 130 Z'),
    fill('M18 145 C6 137 4 125 9 114 C19 124 22 135 18 145 Z'),
    fill('M17 154 C22 141 35 135 45 136 C42 150 31 156 17 154 Z'),
    fill('M19 171 C5 166 1 155 2 143 C14 149 20 159 19 171 Z'),
    fill('M21 179 C24 165 33 155 43 151 C44 166 35 176 21 179 Z'),
    fill('M30 195 C17 194 7 184 4 173 C17 174 27 182 30 195 Z'),
    fill('M38 204 C34 191 39 179 47 172 C54 184 51 196 38 204 Z'),
    fill('M48 213 C36 220 24 215 16 205 C29 202 40 205 48 213 Z'),
];

const skyline = [
    // The lower edge follows (58,196) — (82,187) — (174,187) — (198,196).
    fill('M58 196 V166 L62 164 L66 166 V193 Z'),
    fill('M69 191.875 V132 L90 117 V151 L96 149 V138 L103 134 L111 138 V155 L103 151 L86 156 V187 H82 Z ' +
        'M73 135 L83 128 V132 L76 137 V179 L73 181 Z ' +
        'M79 139 L84 136 V140 L79 143 Z M79 147 L84 144 V148 L79 151 Z', true),
    fill('M114 171 V112 L123 106 V101 L130 96 H137 L142 101 V106 L145 108 V154 L151 151 L156 154 V165 L147 161 L131 165 Z ' +
        'M119 115 L134 105 V109 L119 119 Z M119 123 L134 113 V117 L119 127 Z ' +
        'M119 131 L134 121 V125 L119 135 Z M119 139 L134 129 V133 L119 143 Z ' +
        'M119 147 L134 137 V141 L119 151 Z M119 155 L134 145 V149 L119 159 Z ' +
        'M119 163 L134 153 V157 L119 167 Z', true),
    fill('M159 187 V134 L162 132 V126 L168 123 H174 L178 127 V132 L180 134 V189.25 L174 187 Z ' +
        'M165 129 L172 126 V130 L165 133 Z M163 138 L166 137 V183 H163 Z M169 136 L172 135 V183 H169 Z', true),
    fill('M183 190.375 V157 L191 153 L198 157 V196 Z ' +
        'M186 161 L189 159.5 V164 L186 165.5 Z M192 159.5 L195 161 V165.5 L192 164 Z ' +
        'M186 170 L189 168.5 V173 L186 174.5 Z M192 168.5 L195 170 V174.5 L192 173 Z ' +
        'M186 179 L189 177.5 V182 L186 183.5 Z M192 177.5 L195 179 V183.5 L192 182 Z', true),
    // The front buildings share a straight baseline above the top step.
    fill('M89 187 V158.5 L103 154 L111 158.5 V187 Z ' +
        'M93 162 H97 V166 H93 Z M101 162 H105 V166 H101 Z ' +
        'M93 170 H97 V174 H93 Z M101 170 H105 V174 H101 Z ' +
        'M93 178 H97 V182 H93 Z M101 178 H105 V182 H101 Z', true),
    fill('M114 187 V174 L130 168.5 V187 Z'),
    fill('M133 187 V167.5 L147 164 L156 168.5 V187 Z ' +
        'M137 171 H141 V175 H137 Z M145 171 H149 V175 H145 Z ' +
        'M137 179 H141 V183 H137 Z M145 179 H149 V183 H145 Z', true),
];

const pedestal = [
    // One silhouette keeps the three ledges crisp at every scale.
    fill('M81 192 H175 L181.5 207 H191 L197.5 222 H207 L217 241 ' +
        'H39 L49 222 H58.5 L65 207 H74.5 Z ' +
        'M91 196.5 H165 L169.5 207 H86.5 Z ' +
        'M75 211.5 H181 L185.5 222 H70.5 Z ' +
        'M59 226.5 H197 L201.5 236.5 H54.5 Z', true),
];

const common = group('common_artwork', [
    group('left_laurel', leftLaurel),
    group('right_laurel', leftLaurel, true),
    group('city', skyline),
    group('pedestal', pedestal),
]);

const round = (n) => Math.round(n * 1000) / 1000;
function circle(cx, cy, r) {
    return `M${round(cx - r)} ${cy} a${r} ${r} 0 1 1 ${2 * r} 0 a${r} ${r} 0 1 1 ${-2 * r} 0 Z`;
}

function rays(hasFlags) {
    const left = [
        fill('M89 34 L76 15 L72 19 Z'),
        fill('M84 46 L58 30 L56 35 Z'),
        fill('M83 57 L55 58 L55 62 Z'),
    ];
    if (!hasFlags) left.push(fill('M87 68 L64 82 L67 86 Z'));
    return [group('left_rays', left), group('right_rays', left, true)];
}

const crown = group('crown', [
    fill('M97 43 C103 46 107 47 111 44 C117 38 122 22 128 11 C134 22 139 38 145 44 C149 47 153 46 159 43 L165 36 L155 69 H101 L91 36 Z'),
    fill(circle(92, 36, 3.2)),
    fill(circle(164, 36, 3.2)),
    fill('M101 74 H155 V81 H101 Z'),
]);

const clockFace = [stroke(circle(128, 48, 34), 4.5)];
for (let hour = 0; hour < 12; hour++) {
    const angle = hour * Math.PI / 6;
    const radius = hour % 3 === 0 ? 23 : 25;
    const x1 = round(128 + radius * Math.sin(angle));
    const y1 = round(48 - radius * Math.cos(angle));
    const x2 = round(128 + 29 * Math.sin(angle));
    const y2 = round(48 - 29 * Math.cos(angle));
    clockFace.push(stroke(`M${x1} ${y1} L${x2} ${y2}`, hour % 3 === 0 ? 3 : 2.4, 'butt'));
}
clockFace.push(stroke('M128 32 V48 L143 37', 4), fill(circle(128, 48, 4.3)));
const clock = group('clock', clockFace);

const flags = [
    stroke('M94 61 L104 105', 3.15, 'butt'),
    fill(circle(93.7, 61, 2.8)),
    fill('M94 66 C85 65 83 72 73 73 L78 81 L73 88 C85 91 89 83 98 82 Z'),
];
const trophy = group('trophy', [
    group('left_flag', flags), group('right_flag', flags, true),
    stroke('M107 24 C95 13 90 23 95 36 C99 45 105 50 114 53 M149 24 C161 13 166 23 161 36 C157 45 151 50 142 53', 4.4),
    fill('M105 15 H151 L149 28 C147 45 140 56 128 62 C116 56 109 45 107 28 Z M110 20 H146 L145 27 C143 42 137 52 128 57 C119 52 113 42 111 27 Z', true),
    fill('M113 23 H143 L141 32 C139 43 134 50 128 53 C122 50 117 43 115 32 Z'),
    fill('M125 60 H131 V67 C131 72 135 76 141 78 L145 85 H111 L115 78 C121 76 125 72 125 67 Z M121 79 H135 L138 82 H118 Z', true),
]);

const illustrations = { crown, clock, trophy };

function xmlNode(node, indent = '    ') {
    if (node.children) {
        const transform = node.mirror ? ' android:pivotX="128" android:scaleX="-1"' : '';
        return `${indent}<group android:name="${node.name}"${transform}>\n${node.children.map((n) => xmlNode(n, indent + '    ')).join('\n')}\n${indent}</group>`;
    }
    const style = node.fill
        ? `android:fillColor="#FF000000"${node.holes ? ' android:fillType="evenOdd"' : ''}`
        : `android:fillColor="#00000000" android:strokeColor="#FF000000" android:strokeWidth="${node.width}" android:strokeLineCap="${node.cap}" android:strokeLineJoin="${node.join}"`;
    return `${indent}<path ${style}\n${indent}    android:pathData="${node.d}" />`;
}

function svgNode(node, color) {
    if (node.children) {
        return `<g${node.mirror ? ' transform="translate(256 0) scale(-1 1)"' : ''}>${node.children.map((n) => svgNode(n, color)).join('')}</g>`;
    }
    const style = node.fill
        ? `fill="${color}"${node.holes ? ' fill-rule="evenodd"' : ''}`
        : `fill="none" stroke="${color}" stroke-width="${node.width}" stroke-linecap="${node.cap}" stroke-linejoin="${node.join}"`;
    return `<path ${style} d="${node.d}"/>`;
}

function svg(nodes, size, color) {
    return `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 ${viewport} ${viewport}">${nodes.map(n => svgNode(n, color)).join('')}</svg>`;
}

function writeVector(name, top) {
    const nodes = [common, ...rays(name === 'trophy'), top];
    const document = `<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="144dp" android:height="144dp"\n    android:viewportWidth="256" android:viewportHeight="256">\n${nodes.map(n => xmlNode(n)).join('\n')}\n</vector>\n`;
    fs.writeFileSync(path.join(out, `ic_win_${name}.xml`), document);
    return nodes;
}

async function render(nodes, size, color) {
    return sharp(Buffer.from(svg(nodes, size, color))).png().toBuffer();
}

async function comparison(nodes, size, background, ink, filename, grid = false) {
    const space = Math.round(size * .07);
    const width = size * 3 + space * 4;
    const height = size + space * 2;
    const images = await Promise.all(Object.values(nodes).map(n => render(n, size, ink)));
    const layers = images.map((input, i) => ({input, left: space + i * (size + space), top: space}));
    if (grid) {
        const lines = [];
        for (let x = 0; x < width; x += 16) lines.push(`M${x} 0 V${height}`);
        for (let y = 0; y < height; y += 16) lines.push(`M0 ${y} H${width}`);
        const paper = `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}"><path d="${lines.join(' ')}" stroke="#bedaf4" stroke-opacity="0.45" fill="none"/></svg>`;
        layers.unshift({input: Buffer.from(paper), left: 0, top: 0});
    }
    await sharp({create: {width, height, channels: 4, background}}).composite(layers).png().toFile(path.join(out, filename));
}

async function main() {
    const vectors = Object.fromEntries(Object.entries(illustrations).map(([name, top]) => [name, writeVector(name, top)]));
    const shared = xmlNode(common);
    for (const [name, nodes] of Object.entries(vectors)) {
        const xml = fs.readFileSync(path.join(out, `ic_win_${name}.xml`), 'utf8');
        if (!xml.includes(shared)) throw new Error(`Common geometry differs in ${name}`);
        const png = await render(nodes, 512, '#000000');
        fs.writeFileSync(path.join(out, `${name}.png`), png);
        const {data, info} = await sharp(png).ensureAlpha().raw().toBuffer({resolveWithObject: true});
        let translucent = 0;
        for (let i = 3; i < data.length; i += info.channels) if (data[i] === 0) translucent++;
        if (!translucent || data[3] !== 0) throw new Error(`Opaque background in ${name}`);
        console.log(`${name}: identical shared XML, ${translucent} transparent pixels`);
    }
    // Compare the isolated shared mask at the same scale for each variant.
    const commonMasks = await Promise.all(Object.values(vectors).map(nodes => render([nodes[0]], 512, '#000')));
    if (!commonMasks.every(mask => mask.equals(commonMasks[0]))) throw new Error('Shared masks differ');
    console.log('Shared mask: exact byte-for-byte identity across all three variants');
    await comparison(vectors, 352, '#ffffff', '#111111', 'comparison.png');
    for (const [theme, background, ink, grid] of [
        ['light', '#ececec', '#434343', false],
        ['dark', '#262626', '#e2dfda', false],
        ['notebook', '#f8fbff', '#173e68', true],
    ]) {
        for (const size of [96, 144]) {
            await comparison(vectors, size, background, ink, `${theme}-${size}.png`, grid);
        }
    }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
