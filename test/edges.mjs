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
};
