/* The Android app's drawing programs (render/RoomRenderer.kt, WindowLook.kt), compiled here: a mistake in one shows only on a phone otherwise.
   (The camera's own kind of texture doesn't exist in a browser: an ordinary one stands in for it.) */
import fs from 'node:fs';
import {ok} from './check.mjs';
// GLSL's own functions: a phone refuses a variable called like one, a browser doesn't mind
const OWN = new Set(('radians degrees sin cos tan asin acos atan sinh cosh tanh asinh acosh atanh pow exp log exp2 log2 sqrt inversesqrt abs sign floor trunc round roundEven ceil fract mod modf min max clamp mix step smoothstep ' +
  'isnan isinf length distance dot cross normalize faceforward reflect refract matrixCompMult outerProduct transpose determinant inverse lessThan greaterThan equal notEqual any all not texture textureSize textureLod texelFetch dFdx dFdy fwidth').split(' '));
export default async ({ev}) => {
  const src = ['RoomRenderer', 'WindowLook', 'PlaceLook'].map(f => fs.readFileSync(new URL(`../android/app/src/main/kotlin/io/github/kashyapdevansh/swapnaut/render/${f}.kt`, import.meta.url), 'utf8')).join('\n');
  const all = Object.fromEntries([...src.matchAll(/const val (\w+) = ("""[\s\S]*?"""|"[^"\n]*")/g)].map(m => [m[1], m[2].replace(/^"+|"+$/g, '')]));
  // (the room's: one for the box and one for the hand, with the same text around them)
  const [, around] = src.match(/fun room\(look: String\) = """([\s\S]*?)"""/);
  for (const [, n, look] of src.matchAll(/val (ROOM\w*) = room\("+([\s\S]*?)"+\)/g)) all[n] = around.replace('$look', () => look);
  const text = n => all[n].replace(/\$(\w+)/g, (_, k) => all[k]).replace(/\$(\w+)/g, (_, k) => all[k]).split('\n').map(l => l.trim()).filter(l => !l.startsWith('#extension')).join('\n').replace('samplerExternalOES', 'sampler2D');
  const pairs = [['FLAT', 'ROOM'], ['FLAT', 'ROOM_NEAR'], ['SHEET', 'CORE'], ['FLAT', 'PLATE'], ['FLAT', 'PATTERN'], ['FLAT', 'COPY'], ['FLAT', 'BONE_F'], ['FLAT', 'FIT'], ['FLAT', 'WORDS'], ['FLAT', 'STAR'], ['FLAT', 'TILE'], ['LENS_V', 'LENS_F'], ['HALL_V', 'HALL'], ['SWARM_V', 'SWARM'], ['LITTLE_V', 'LITTLE'], ['SHEET', 'RIM'], ['FLAT', 'PAPER'], ['SHEET', 'HALO'], ['SHEET', 'GLOW'], ['SHEET', 'GLASS'], ['SHEET', 'SLIM'], ['FLAT', 'SOFTEN'], ['FLAT', 'KEYED'], ['SHEET', 'SLAB'], ['SHEET', 'SLATE'], ['SHEET', 'PAGE'], ['SHEET', 'RING'], ['SHEET', 'CARD'], ['SHEET', 'REEL'], ['FLAT', 'JOIN'], ['FLAT', 'DOME'], ['FLAT', 'PLACE'], ['BEAST_V', 'BEAST'], ['BEAST_V', 'BEAST_FIRST'], ['SOLID_V', 'GROUND'], ['SOLID_V', 'BARK'], ['FERN_V', 'FERN'], ['RAIN_V', 'RAIN'], ['BITS_V', 'BITS'], ['LINE_V', 'LINE'], ['SHEET', 'INK'], ['SHEET', 'LOGO'], ['SHEET', 'BOARD'], ['FLAT', 'DIM']];
  const used = new Set(pairs.flat()), there = Object.keys(all).filter(n => all[n].startsWith('#version'));
  ok(`shaders: every one is tested (${there.length})`, there.length > 0 && there.every(n => used.has(n)));
  const taken = there.flatMap(n => [...text(n).matchAll(/\b(?:float|int|bool|[iub]?vec[234]|mat[234]|sampler2D|sampler2DShadow)\s+([^;(){}]+)/g)].flatMap(m => m[1].split(',').map(d => d.trim().split(/[\s=[]/)[0])).filter(d => OWN.has(d)).map(d => `${n}: ${d}`));
  ok(`shaders: no variable is called like one of GLSL's own functions${taken.length ? ': ' + taken.join(', ') : ''}`, !taken.length);
  for (const [v, f] of pairs) {
    const e = await ev(`(() => { const gl = document.createElement('canvas').getContext('webgl2'); if (!gl) return 'no WebGL 2'; const p = gl.createProgram();
      for (const [t, s] of [[gl.VERTEX_SHADER, ${JSON.stringify(text(v))}], [gl.FRAGMENT_SHADER, ${JSON.stringify(text(f))}]]) { const h = gl.createShader(t); gl.shaderSource(h, s); gl.compileShader(h); if (!gl.getShaderParameter(h, gl.COMPILE_STATUS)) return gl.getShaderInfoLog(h); gl.attachShader(p, h); }
      gl.linkProgram(p); return gl.getProgramParameter(p, gl.LINK_STATUS) ? '' : gl.getProgramInfoLog(p); })()`);
    ok(`shaders: ${v} + ${f}${e ? ': ' + e : ''}`, !e);
  }
};
