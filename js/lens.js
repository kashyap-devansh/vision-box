/* A trial (?lens, or ?lens=k1,k2,colour): undoing what the box's lenses do to the picture.

   A magnifying lens bends straight lines outwards towards the edge, and a little more for blue than for red (coloured
   edges). Drawn bent the other way first, it all comes out straight. A point seen at the tangent r of an angle has to be
   drawn at the place whose own r' satisfies r = r' (1 + k1 r'^2 + k2 r'^4): the same model, and with k1 = 0.34, k2 = 0.55
   the same numbers, as Google's Cardboard viewer v2.

   Only the camera picture can be bent pixel by pixel (WebGL; a page can't be). Windows are moved to where the bent
   picture has their centre and made smaller to match, and hands, pointing and air drawings go the same way (bend / straight), so everything stays on
   its spot in the room; the windows themselves keep the lens's own slight curve. */
const VERT = 'attribute vec2 a;varying vec2 v;void main(){v=vec2(a.x,-a.y)*.5+.5;gl_Position=vec4(a,0.,1.);}';
const FRAG = `precision highp float;varying vec2 v;uniform sampler2D t;uniform vec2 size,k;uniform vec4 pic;uniform float f,c,flip;
vec2 at(vec2 p,float s){vec2 u=(size*.5+p*s-pic.xy)/pic.zw;return vec2(mix(u.x,1.-u.x,flip),u.y);}
void main(){vec2 p=(v-.5)*size,q=p/f;float r=dot(q,q),s=1.+r*(k.x+r*k.y);vec2 g=at(p,s);
vec2 e=smoothstep(vec2(0.),vec2(.06),g)*smoothstep(vec2(0.),vec2(.06),1.-g);
gl_FragColor=vec4(vec3(texture2D(t,at(p,s*(1.-c))).r,texture2D(t,g).g,texture2D(t,at(p,s*(1.+c))).b)*e.x*e.y,1.);}`;

export class Lens {
  constructor(canvas, video, text) {
    const n = (text || '').split(',').map(Number), num = (i, d) => text && Number.isFinite(n[i]) ? Math.min(1, Math.max(0, n[i])) : d;
    this.k1 = num(0, 0.34); this.k2 = num(1, 0.55); this.c = num(2, 0.006);
    this.cv = canvas; this.video = video;
    this.on = false; this.x = this.y = 0; this.f = 1; this.pic = [0, 0, 1, 1];
    canvas.addEventListener('webglcontextlost', () => { this.on = false; canvas.hidden = true; this.changed?.(); });   // back to the plain video
    try { this.start(); } catch (e) { console.warn('No lens correction:', e); }
  }
  start() {
    const gl = this.gl = this.cv.getContext('webgl', {alpha: false, antialias: false, depth: false, powerPreference: 'low-power'});
    if (!gl) throw new Error('no WebGL');
    const pr = this.pr = gl.createProgram();
    for (const [type, src] of [[gl.VERTEX_SHADER, VERT], [gl.FRAGMENT_SHADER, FRAG]]) {
      const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s); gl.attachShader(pr, s);
      if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s));
    }
    gl.linkProgram(pr); gl.useProgram(pr);
    gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);   // one triangle over everything
    const a = gl.getAttribLocation(pr, 'a'); gl.enableVertexAttribArray(a); gl.vertexAttribPointer(a, 2, gl.FLOAT, false, 0, 0);
    gl.bindTexture(gl.TEXTURE_2D, gl.createTexture());
    for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
    this.u = Object.fromEntries(['size', 'k', 'pic', 'f', 'c', 'flip'].map(n => [n, gl.getUniformLocation(pr, n)]));
    this.on = true;
  }
  /* The eye is W x H px, the camera picture sits at (x, y, w, h) in it, f: focal length in px. vr: only there are there lenses. */
  set({W, H, x, y, w, h, f, mirror, vr, dpr}) {
    if (!this.gl || this.gl.isContextLost()) return;
    this.on = vr; this.cv.hidden = !vr;
    this.x = W / 2; this.y = H / 2; this.f = f;
    if (!vr) return;
    const gl = this.gl, u = this.u, cw = Math.max(1, Math.round(W * dpr)), ch = Math.max(1, Math.round(H * dpr));
    if (this.cv.width !== cw || this.cv.height !== ch) { this.cv.width = cw; this.cv.height = ch; }
    gl.viewport(0, 0, cw, ch);
    gl.uniform2f(u.size, W, H); gl.uniform2f(u.k, this.k1, this.k2); gl.uniform4f(u.pic, x, y, w, h);
    gl.uniform1f(u.f, f); gl.uniform1f(u.c, this.c); gl.uniform1f(u.flip, mirror ? 1 : 0);
    this.draw();
  }
  /* For every new camera picture. */
  draw() {
    if (!this.on || this.video.readyState < 2) return;
    const gl = this.gl;
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, gl.RGB, gl.UNSIGNED_BYTE, this.video);
    gl.drawArrays(gl.TRIANGLES, 0, 3);
  }
  /* Where something at (x, y) in the straight picture is drawn in the bent one: how much nearer to the middle (1 = same). */
  shrink(x, y) {
    if (!this.on) return 1;
    const r = Math.hypot(x - this.x, y - this.y) / this.f;
    if (r < 1e-6) return 1;
    let q = r;   // solve q (1 + k1 q^2 + k2 q^4) = r
    for (let i = 0; i < 6; i++) { const s = q * q; q -= (q * (1 + s * (this.k1 + s * this.k2)) - r) / (1 + s * (3 * this.k1 + s * 5 * this.k2)); }
    return q / r;
  }
  bend(p) { const k = this.shrink(p.x, p.y); p.x = this.x + (p.x - this.x) * k; p.y = this.y + (p.y - this.y) * k; return p; }
  /* And back. */
  straight(p) {
    if (!this.on) return p;
    const s = ((p.x - this.x) ** 2 + (p.y - this.y) ** 2) / this.f ** 2, k = 1 + s * (this.k1 + s * this.k2);
    p.x = this.x + (p.x - this.x) * k; p.y = this.y + (p.y - this.y) * k; return p;
  }
}
