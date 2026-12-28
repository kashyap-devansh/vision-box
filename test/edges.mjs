/* OPT-07: the darkened edge (vignette) is in the middle of each lens, measured in a screenshot.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/edges.mjs */
import {ok, boot} from './check.mjs';
export default async ({ev, sleep, send, shot}) => {
  await boot(ev, {vr: true}); await sleep(1000);
  // the brightness of one row of the screen, with something plain behind it
  const row = async (y, x = 0, w = 915) => { const {data} = await send('Page.captureScreenshot', {format: 'png', clip: {x, y, width: w, height: 1, scale: 1}});
    return ev(`(async () => { const i = new Image(); i.src = 'data:image/png;base64,${data}'; await i.decode(); const c = new OffscreenCanvas(i.width, i.height).getContext('2d'); c.drawImage(i, 0, 0); const d = c.getImageData(0, 0, i.width, 1).data; return Array.from({length: i.width}, (_, k) => d[k * 4 + 1]); })()`); };
  const e = await ev(`(e => ({x: e.eyeX, w: e.EW, T: Math.round(__vb.S.ipd * innerWidth)}))(__vb.eye())`);
  await ev(`document.head.insertAdjacentHTML('beforeend', '<style id="plain">#stage,#wst,#stage2,#twins,#handc,.toast,.cursor,.reticle{visibility:hidden!important}#stage *,#wst *,#stage2 *{visibility:hidden!important}body,html{background:#fff!important}</style>'); 1`); await sleep(500);
  const p = await row(40), mid = (from, to) => { let a = from, b = to - 1; const lim = 235; while (p[a] < lim) a++; while (p[b] < lim) b--; return (a + b + 1) / 2 - from; };
  const L = mid(e.x, e.x + e.w), R = mid(e.x + e.T, e.x + e.T + e.w);
  if (process.env.OUT) await shot(process.env.OUT + 'edges.png');
  ok(`OPT-07 the darkened edge is centred in both eyes (${L}, ${R} of ${e.w} px)`, Math.abs(L - e.w / 2) <= 1 && Math.abs(R - e.w / 2) <= 1);
  const edge = [p[e.x + 1], p[e.x + e.w - 2], p[e.x + e.T + 1], p[e.x + e.T + e.w - 2]];
  ok(`OPT-07 and both sides of both eyes are equally dark (${edge.join(', ')})`, Math.max(...edge) - Math.min(...edge) < 12 && Math.max(...edge) < 215);

  /* OPT-04: the camera picture fades out at its edges. A white picture, so what's measured is the fading. */
  await ev(`document.querySelector('#plain').textContent = '#wst,#twins,#hud,#ui{visibility:hidden!important}#wst *,#ui *{visibility:hidden!important}#cam{filter:brightness(0) invert(1)!important}'; 1`); await sleep(800);
  const col = async x => { const {data} = await send('Page.captureScreenshot', {format: 'png', clip: {x, y: 0, width: 1, height: 412, scale: 1}});
    return ev(`(async () => { const i = new Image(); i.src = 'data:image/png;base64,${data}'; await i.decode(); const c = new OffscreenCanvas(1, i.height).getContext('2d'); c.drawImage(i, 0, 0); const d = c.getImageData(0, 0, 1, i.height).data; return Array.from({length: i.height}, (_, k) => d[k * 4 + 1]); })()`); };
  const jump = a => Math.max(...a.slice(1).map((v, i) => Math.abs(v - a[i])));
  for (const [name, x] of [['left', e.x + e.w / 2], ['right', e.x + e.T + e.w / 2]]) { const c = await col(Math.round(x)), full = c.filter(v => v > 250).length, some = c.filter(v => v > 4).length;
    ok(`OPT-04 ${name} eye, top to bottom: no hard edge (steps of ${jump(c)} at most, of 255), ${full} of ${some} rows untouched`, jump(c) < 40 && full / some > 0.8 && some > 200); }
  await ev(`__vb.S.world = 0.45; __vb.ctx.apply('world'); 1`); await sleep(900);
  const side = (await row(206)).slice(e.x + 2, e.x + e.w - 2);
  ok(`OPT-04 a smaller world: the sides fade too (steps of ${jump(side)})`, jump(side) < 40 && side[2] < 5 && side[side.length >> 1] > 250);
  if (process.env.OUT) await shot(process.env.OUT + 'edges2.png');
  await ev(`document.querySelector('#plain').remove(); __vb.S.world = 0.6; __vb.ctx.apply('world'); __vb.acts['cal.turn'](); 1`); await sleep(700);
  ok('OPT-04 the turning check offers another camera, and its buttons fit in the eye', await ev(`(() => { const e = __vb.eye(), b = [...document.querySelectorAll('#calib [data-act]')].filter(b => b.offsetParent).map(b => b.getBoundingClientRect()); return !!document.querySelector('#calib [data-act="cam.next"]').offsetParent && b.every((r, i) => r.left >= e.eyeX && r.right <= e.eyeX + e.EW && (!i || r.left >= b[i - 1].right - 1 || r.top >= b[i - 1].bottom - 1)); })()`));
  if (process.env.OUT) await shot(process.env.OUT + 'edges3.png');
};
