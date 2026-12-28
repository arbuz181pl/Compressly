import { LANGS, GOOGLE, T } from './i18n.js';

const $ = id => document.getElementById(id);
const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
const INK = '#2a1640', CREAM = '#fffdf6';

// The Windows program shows this same page in its own window, with a few more tools.
const DESK = location.hostname === 'compressly.localhost' || location.search === '?windows';
document.documentElement.classList.toggle('desk-app', DESK);

// ---------------------------------------------------------------- language
let lang = 'en';
try { lang = localStorage.getItem('lang') || 'en'; } catch {}
if (!LANGS[lang]) lang = 'en';
const t = (key, vars = {}) => String(T[lang][key] ?? T.en[key] ?? key).replace(/\{(\w)\}/g, (_, k) => vars[k]);
for (const n of document.querySelectorAll('[data-t]')) T.en[n.dataset.t] ??= n.textContent;

const option = (value, name) => Object.assign(document.createElement('option'), { value, textContent: name, lang: value, translate: false });
const more = document.createElement('optgroup');
$('lang').append(...Object.entries(LANGS).map(e => option(...e)), ...(DESK ? [] : [more]));
more.append(...Object.entries(GOOGLE).map(([k, v]) => option('g:' + k, v)));
$('lang').onchange = e => {
  const v = e.target.value;
  if (v.startsWith('g:')) {
    location.href = 'https://translate.google.com/translate?sl=en&tl=' + v.slice(2) + '&u=' + encodeURIComponent(document.querySelector('link[rel=canonical]').href);
    e.target.value = lang;
    return;
  }
  lang = v;
  try { localStorage.setItem('lang', v); } catch {}
  translate();
};

function translate() {
  document.documentElement.lang = lang;
  // The words for its Windows notifications.
  if (DESK) window.ipc?.postMessage(`${t('note_saved')}\n${t('note_failed')}`);
  $('lang').value = lang;
  more.label = t('google');
  for (const n of document.querySelectorAll('[data-t]')) n.textContent = t(n.dataset.t);
  for (const n of document.querySelectorAll('[data-list]')) {
    n.replaceChildren(...T[lang][n.dataset.list].map(x => Object.assign(document.createElement('li'), { textContent: x })));
  }
  $('talk').replaceChildren(...T[lang].qa.flatMap(([q, a]) => [
    Object.assign(document.createElement('div'), { className: 'q', textContent: q }),
    Object.assign(document.createElement('div'), { className: 'a', textContent: a }),
  ]));
  showCount();
  if (ed.isSample) $('filename').textContent = t('sample');
  if (!ed.job) say('');
  showPanel();
  refresh();
}

// ---------------------------------------------------------------- downloads, counted by GitHub
let downloads = 0;
function showCount() {
  $('count').hidden = !downloads;
  $('count').textContent = t('count', { n: downloads.toLocaleString(lang) });
}
if (!DESK) fetch('https://api.github.com/repos/arbuz181pl/Compressly/releases?per_page=100').then(r => r.json()).then(list => {
  downloads = list.flatMap(r => r.assets).filter(f => f.name.endsWith('.apk')).reduce((sum, f) => sum + f.download_count, 0);
  showCount();
}).catch(() => {});

// ---------------------------------------------------------------- hero
{
  if (innerWidth < 760) $('stage').setAttribute('viewBox', '190 0 810 430');
  let small = false;
  const pose = on => {
    small = on;
    $('stage').classList.toggle('in', on);
    $('mouth').setAttribute('d', on ? 'M-30-142q30 34 60 0' : 'M-26-134q26 26 52 0');
  };
  $('clip').onclick = () => pose(!small);
  if (!matchMedia('(prefers-reduced-motion:reduce)').matches) {
    setTimeout(() => pose(true), 1500);
    setTimeout(() => pose(false), 4600);
  }
}

// ---------------------------------------------------------------- editor state
const ed = {
  file: null, name: 'skateboard', isSample: true, w: 1280, h: 720, dur: 0, fps: 30, hasSound: true, bytes: 0,
  a: 0, b: 0, tab: 'size', preset: 'balanced', limit: 0, type: 'mp4',
  shape: 0, backdrop: 'blur', turns: 0, mirror: false, look: 'none', bright: 1,
  text: '', textColor: '#ffd02e', textBox: true, textSize: .1, tx: .5, ty: .82,
  volume: 1, job: null,
  speed: 1, music: null, musicVolume: .6, fadeIn: false, fadeOut: false,
};
const video = Object.assign(document.createElement('video'), { playsInline: true, preload: 'auto' });
const cv = $('cv'), ctx = cv.getContext('2d');
const canFilter = 'filter' in ctx;
const LOOKS = {
  none: '', warm: 'sepia(.28) saturate(1.25)', cool: 'hue-rotate(-12deg) saturate(.9) brightness(1.03)',
  vivid: 'saturate(1.55) contrast(1.12)', soft: 'contrast(.86) brightness(1.08) saturate(.9)', mono: 'grayscale(1) contrast(1.08)',
};
const CRF = { small: 33, balanced: 28, quality: 21 };
const LIMITS = [0, 8, 10, 20, 25, 50, 100];
const SHAPES = [[0, ''], [9 / 16, '9:16'], [4 / 5, '4:5'], [1, '1:1'], [16 / 9, '16:9']];

const even = v => Math.max(2, Math.round(v / 2) * 2);

/** Size of the finished picture, never larger than the source. */
function frameSize(cap = 1e9) {
  const [w, h] = ed.turns % 2 ? [ed.h, ed.w] : [ed.w, ed.h];
  const ratio = ed.shape || w / h, side = Math.min(w, h, cap);
  return ratio >= 1 ? [even(side * ratio), even(side)] : [even(side), even(side / ratio)];
}

const tiny = document.createElement('canvas'), soft = document.createElement('canvas');

/** Draws one finished frame. The preview and the saved file both use this. */
function paint(x, W, H, src, sw, sh) {
  const turned = ed.turns % 2, w = turned ? sh : sw, h = turned ? sw : sh;
  const put = (c, k, cx, cy) => {
    c.save();
    c.translate(cx, cy);
    if (ed.mirror) c.scale(-1, 1);
    c.rotate(ed.turns * Math.PI / 2);
    c.drawImage(src, -sw * k / 2, -sh * k / 2, sw * k, sh * k);
    c.restore();
  };
  const contain = Math.min(W / w, H / h), cover = Math.max(W / w, H / h);
  x.fillStyle = '#000';
  x.fillRect(0, 0, W, H);
  const look = (LOOKS[ed.look] + (ed.bright === 1 ? '' : ` brightness(${ed.bright})`)).trim();
  if (canFilter) x.filter = look || 'none';
  if (ed.backdrop === 'blur' && cover > contain * 1.01) {
    // Shrinking to a few pixels and back is a blur every browser can do quickly.
    const k = 9 / Math.min(W, H), tw = Math.round(W * k), th = Math.round(H * k);
    if (tiny.width !== tw || tiny.height !== th) { tiny.width = tw; tiny.height = th; soft.width = tw * 8; soft.height = th * 8; }
    const c = tiny.getContext('2d');
    c.imageSmoothingQuality = 'high';
    put(c, cover * tw / W, tw / 2, th / 2);
    x.imageSmoothingQuality = 'high';
    const s = soft.getContext('2d');
    s.imageSmoothingQuality = 'high';
    s.drawImage(tiny, 0, 0, soft.width, soft.height);
    x.drawImage(soft, 0, 0, W, H);
  }
  put(x, ed.backdrop === 'crop' ? cover : contain, W / 2, H / 2);
  if (canFilter) x.filter = 'none';
  if (ed.text.trim()) {
    const size = ed.textSize * Math.min(W, H) * 1.15;
    x.font = `700 ${size}px Fredoka, sans-serif`;
    x.textAlign = 'center';
    x.textBaseline = 'middle';
    const lines = wrap(x, ed.text.trim(), W * .88), gap = size * 1.16, cx = ed.tx * W, top = ed.ty * H - gap * (lines.length - 1) / 2;
    lines.forEach((line, i) => {
      const y = top + i * gap;
      if (ed.textBox) {
        const bw = x.measureText(line).width + size * .7;
        x.fillStyle = ed.textColor === INK ? CREAM : INK;
        x.beginPath();
        x.roundRect(cx - bw / 2, y - gap * .54, bw, gap * 1.06, size * .32);
        x.fill();
      }
      x.fillStyle = ed.textColor;
      x.fillText(line, cx, y + size * .04);
    });
  }
}

const FADE = .8;
/** How much is left of the picture or the sound at [time] of a video lasting [total]. */
const fadeAt = (time, total) => Math.min(ed.fadeIn ? clamp(time / FADE, 0, 1) : 1, ed.fadeOut ? clamp((total - time) / FADE, 0, 1) : 1);
function darken(x, W, H, time, total) {
  const left = fadeAt(time, total);
  if (left >= 1) return;
  x.fillStyle = `rgba(0,0,0,${1 - left})`;
  x.fillRect(0, 0, W, H);
}

function wrap(x, text, max) {
  const lines = [''];
  for (const word of text.split(/\s+/)) {
    const next = (lines.at(-1) + ' ' + word).trim();
    if (lines.at(-1) && x.measureText(next).width > max) lines.push(word); else lines[lines.length - 1] = next;
  }
  return lines;
}

// ---------------------------------------------------------------- size plan, same numbers as the app
const ownSound = () => ed.hasSound && ed.volume > 0;
const audioOn = () => ownSound() || !!ed.music;
const kbpsFor = (w, h, fps, crf) => w * h * fps * .08 * 2 ** ((23 - crf) / 6) / 1000;

function plan() {
  const s = Math.max(.1, (ed.b - ed.a) / ed.speed), crf = CRF[ed.preset];
  let fps = Math.min(ed.fps, ed.preset === 'small' || ed.limit ? 30 : 60), audio = audioOn() ? { small: 96, balanced: 128, quality: 192 }[ed.preset] : 0;
  let [w, h] = frameSize(ed.preset === 'small' ? 720 : 1e9), kbps = kbpsFor(w, h, fps, crf), tooLong = 0;
  if (ed.limit) {
    const budget = ed.limit * 1e6 * .94 * 8 / 1000 / s;
    audio = audioOn() ? (budget >= 1500 ? 128 : budget >= 600 ? 96 : 64) : 0;
    kbps = Math.max(150, budget - audio);
    if (budget < 150 + audio) tooLong = ed.limit * 1e6 * .94 * 8 / 1000 / (150 + audio);
    for (const cap of [1e9, 1080, 720, 480, 360]) {
      [w, h] = frameSize(cap);
      if (kbps * 1000 / (w * h * fps) >= .04) break;
    }
    kbps = Math.min(kbps, kbpsFor(w, h, fps, 18));
  }
  return { w, h, fps, kbps, audio, s, tooLong, bytes: (kbps + audio) * 1000 * s / 8 };
}

// ---------------------------------------------------------------- showing things
const fmtTime = s => `${Math.floor(s / 60)}:${(s % 60 < 10 ? '0' : '') + (Math.floor(s % 60 * 10) / 10).toFixed(1)}`;
const fmtSize = b => b >= 1e6 ? (b / 1e6).toLocaleString(lang, { maximumFractionDigits: 1, minimumFractionDigits: 1 }) + (lang === 'fr' ? ' Mo' : ' MB') : Math.round(b / 1000) + (lang === 'fr' ? ' ko' : ' kB');
const say = text => { $('status').textContent = text; };

let dirty = true;
const redraw = () => { dirty = true; };

function refresh() {
  const p = plan();
  $('mb').textContent = fmtSize(p.bytes);
  $('how').textContent = `${p.w} × ${p.h}, ${fmtTime(p.s)}`;
  $('gauge').style.width = clamp(p.bytes / ((ed.limit || 20) * 1e6) * 100, 1.5, 100) + '%';
  $('save').textContent = t(ed.job ? 'cancel' : 'save');
  $('save').disabled = !ed.dur || (!ed.job && !!p.tooLong);
  if (p.tooLong) say(t('err_long', { t: fmtTime(p.tooLong) }));
  const [w, h] = frameSize(720);
  if (cv.width !== w || cv.height !== h) { cv.width = w; cv.height = h; }
  $('view').classList.toggle('tall', h > w);
  $('view').classList.toggle('grab', !!ed.text.trim());
  marks();
  redraw();
}

function marks() {
  const d = ed.dur || 1, pc = v => v / d * 100 + '%';
  $('gripA').style.left = pc(ed.a);
  $('gripB').style.left = pc(ed.b);
  $('dimA').style.width = pc(ed.a);
  $('dimB').style.width = pc(d - ed.b);
  $('gripA').ariaValueText = fmtTime(ed.a);
  $('gripB').ariaValueText = fmtTime(ed.b);
}

const pill = (label, on, act) => {
  const b = Object.assign(document.createElement('button'), { type: 'button', className: 'pill', textContent: label, onclick: () => { act(); changed(); showPanel(false); } });
  b.setAttribute('aria-pressed', !!on);
  return b;
};
const pills = (...items) => { const d = document.createElement('div'); d.className = 'pills'; d.append(...items); return d; };
const title = text => Object.assign(document.createElement('h3'), { textContent: text });
const note = text => Object.assign(document.createElement('p'), { className: 'hint', textContent: text });
const slider = (label, key, min, max, step) => {
  const i = Object.assign(document.createElement('input'), { type: 'range', min, max, step, value: ed[key], ariaLabel: label });
  i.oninput = () => { ed[key] = +i.value; if (key === 'volume') video.volume = Math.min(1, ed.volume); if (key === 'musicVolume') tune.volume = ed.musicVolume; changed(); };
  return i;
};
const changed = () => { if (!ed.job) say(''); refresh(); };

const PANELS = {
  size: () => [
    title(t('limit')), pills(...LIMITS.map(m => pill(m ? (m === 20 ? 'Discord, 20 MB' : m + ' MB') : t('nolimit'), ed.limit === m, () => { ed.limit = m; }))),
    ...(ed.limit ? [note(t('size_note'))] : [pills(...Object.keys(CRF).map(k => pill(t(k), ed.preset === k, () => { ed.preset = k; })))]),
    title(t('type')), pills(...['mp4', 'webm'].map(k => pill(k === 'mp4' ? 'MP4' : 'WebM', ed.type === k, () => { ed.type = k; }))), note(t('type_note')),
  ],
  shape: () => [
    pills(...SHAPES.map(([r, name]) => pill(name || t('original'), ed.shape === r, () => { ed.shape = r; }))),
    ...(ed.shape ? [title(t('backdrop')), pills(...['blur', 'black', 'crop'].map(k => pill(t(k), ed.backdrop === k, () => { ed.backdrop = k; })))] : []),
    title(t('turn')), pills(pill(t('rotate'), false, () => { ed.turns = (ed.turns + 1) % 4; }), pill(t('mirror'), ed.mirror, () => { ed.mirror = !ed.mirror; })),
  ],
  look: () => [
    pills(...Object.keys(LOOKS).map(k => pill(t('l_' + k), ed.look === k, () => { ed.look = k; }))),
    title(t('bright')), slider(t('bright'), 'bright', .5, 1.5, .01),
  ],
  text: () => {
    const input = Object.assign(document.createElement('input'), { type: 'text', value: ed.text, placeholder: t('caption'), maxLength: 120, ariaLabel: t('caption') });
    input.oninput = () => { ed.text = input.value; changed(); };
    const dots = ['#ffd02e', CREAM, '#ff6b57', '#8ed8ff', INK].map(c => {
      const b = pill('', ed.textColor === c, () => { ed.textColor = c; });
      b.classList.add('dot'); b.style.backgroundColor = c; b.ariaLabel = c;
      return b;
    });
    return [input, note(t('caption_note')), pills(...dots, pill(t('box'), ed.textBox, () => { ed.textBox = !ed.textBox; })), title(t('text_size')), slider(t('text_size'), 'textSize', .05, .22, .005)];
  },
  speed: () => [
    title(t('tab_speed')), pills(...[.25, .5, .75, 1, 1.25, 1.5, 2, 3, 4].map(s => pill(s.toLocaleString(lang) + '×', ed.speed === s, () => { ed.speed = s; video.playbackRate = s; }))),
    note(t('speed_note')),
    title(t('fades')), pills(pill(t('fade_in'), ed.fadeIn, () => { ed.fadeIn = !ed.fadeIn; }), pill(t('fade_out'), ed.fadeOut, () => { ed.fadeOut = !ed.fadeOut; })),
  ],
  sound: () => [
    ...(ed.hasSound ? [title(t('volume')), slider(t('volume'), 'volume', 0, 2, .05), pills(pill(t('mute'), ed.volume === 0, () => { ed.volume = ed.volume ? 0 : 1; video.volume = ed.volume; }))] : [note(t('nosound'))]),
    ...(DESK ? [
      title(t('music')),
      pills(pill(t(ed.music ? 'music_remove' : 'music_add'), false, () => { if (ed.music) dropMusic(); else $('musicfile').click(); })),
      ...(ed.music ? [note(ed.music.name), slider(t('music_volume'), 'musicVolume', 0, 1, .05)] : [note(t('music_note'))]),
    ] : []),
  ],
};

function showPanel(fresh = true) {
  for (const b of $('tabs').children) b.ariaSelected = b.dataset.p === ed.tab;
  const focus = [...$('panel').querySelectorAll('button')].indexOf(document.activeElement);
  $('panel').replaceChildren(...PANELS[ed.tab]());
  if (!fresh) {
    for (const n of $('panel').children) n.style.animation = 'none';
    $('panel').querySelectorAll('button')[focus]?.focus({ preventScroll: true });
  }
}
if (!canFilter) $('tabs').querySelector('[data-p=look]').remove();
$('tabs').onclick = e => { if (e.target.dataset.p) { ed.tab = e.target.dataset.p; showPanel(); } };

// ---------------------------------------------------------------- music, in the Windows program
const tune = Object.assign(new Audio(), { loop: true });
function dropMusic() {
  if (ed.music) URL.revokeObjectURL(ed.music.url);
  ed.music = null;
  tune.pause();
  tune.removeAttribute('src');
}
if (DESK) {
  $('tabs').insertBefore(Object.assign(document.createElement('button'), { type: 'button', role: 'tab', textContent: 'Speed' }), $('tabs').querySelector('[data-p=text]'));
  const tab = $('tabs').querySelector('button:not([data-p])');
  tab.dataset.p = 'speed';
  tab.dataset.t = 'tab_speed';
  document.querySelector('footer').append(' ', Object.assign(document.createElement('a'), { href: 'licenses/WebView2-LICENSE.txt', textContent: 'WebView2' }));
  for (const a of document.querySelectorAll('a[href^=licenses], a[href^=vendor]')) a.target = '_blank';
  $('musicfile').onchange = async e => {
    const file = e.target.files[0];
    e.target.value = '';
    if (!file) return;
    say(t('loading'));
    try {
      const sound = await new OfflineAudioContext(2, 1, 48000).decodeAudioData(await file.arrayBuffer());
      dropMusic();
      ed.music = { name: file.name, sound, url: URL.createObjectURL(file) };
      tune.src = ed.music.url;
      tune.volume = ed.musicVolume;
      changed();
      showPanel(false);
    } catch { say(t('err_music')); }
  };
  // What really happened to the file is only known once Windows has written it.
  window.addEventListener('desk', ({ detail: data }) => {
    say(data.what === 'saved' ? t('done', { n: data.name, s: ed.last ? fmtSize(ed.last.size) : '' }) : data.what === 'cancelled' ? t('not_saved') : t(data.what === 'full' ? 'err_full' : 'err_save'));
  });
}

// ---------------------------------------------------------------- playback
const PLAY = 'M7 4v16l13-8z', PAUSE = 'M6 4h4v16H6zM14 4h4v16h-4z';
$('play').onclick = () => {
  if (!video.paused) return video.pause();
  if (video.currentTime < ed.a || video.currentTime >= ed.b - .05) video.currentTime = ed.a;
  video.play().catch(() => {});
};
video.onplay = video.onpause = () => {
  $('playicon').setAttribute('d', video.paused ? PLAY : PAUSE);
  $('play').ariaLabel = t(video.paused ? 'play' : 'pause');
  if (ed.music) {
    if (video.paused) tune.pause();
    else { tune.currentTime = (video.currentTime - ed.a) / ed.speed % ed.music.sound.duration; tune.play().catch(() => {}); }
  }
};
video.onseeked = video.onloadeddata = redraw;

(function loop() {
  requestAnimationFrame(loop);
  if (!video.paused && video.currentTime >= ed.b) { video.pause(); video.currentTime = ed.a; }
  if (video.paused && !dirty) return;
  dirty = false;
  const total = (ed.b - ed.a) / ed.speed, now = clamp((video.currentTime - ed.a) / ed.speed, 0, total);
  if (video.readyState >= 2) {
    paint(ctx, cv.width, cv.height, video, ed.w, ed.h);
    // While paused the picture stays bright, so it can be worked on.
    if (!video.paused) darken(ctx, cv.width, cv.height, now, total);
  }
  $('time').textContent = `${fmtTime(now)} / ${fmtTime(total)}`;
  $('head').style.left = clamp(video.currentTime / (ed.dur || 1), 0, 1) * 100 + '%';
})();

/** Follows a pointer from press to release. */
function drag(el, start, move) {
  el.addEventListener('pointerdown', e => {
    const state = start(e);
    if (state === false) return;
    e.preventDefault();
    e.stopPropagation();
    el.setPointerCapture(e.pointerId);
    const go = m => move(m, state), stop = () => { el.removeEventListener('pointermove', go); el.removeEventListener('pointerup', stop); el.removeEventListener('pointercancel', stop); };
    el.addEventListener('pointermove', go);
    el.addEventListener('pointerup', stop);
    el.addEventListener('pointercancel', stop);
  });
}
const at = e => { const r = $('strip').getBoundingClientRect(); return clamp((e.clientX - r.left) / r.width, 0, 1) * ed.dur; };
const seek = s => { video.currentTime = clamp(s, 0, Math.max(0, ed.dur - .01)); redraw(); };
function setEdge(which, s) {
  const min = Math.min(.5, ed.dur);
  if (which === 'a') ed.a = clamp(s, 0, ed.b - min); else ed.b = clamp(s, ed.a + min, ed.dur);
  video.pause();
  seek(which === 'a' ? ed.a : ed.b - .03);
  changed();
}
for (const [id, which] of [['gripA', 'a'], ['gripB', 'b']]) {
  drag($(id), () => ed.dur > 0, e => setEdge(which, at(e)));
  $(id).onkeydown = e => {
    const by = { ArrowLeft: -.1, ArrowRight: .1 }[e.key];
    if (by) { e.preventDefault(); setEdge(which, ed[which] + by); }
  };
}
drag($('strip'), e => { video.pause(); seek(clamp(at(e), ed.a, ed.b)); }, e => seek(clamp(at(e), ed.a, ed.b)));
drag(cv, e => ed.text.trim() ? { x: e.clientX, y: e.clientY, tx: ed.tx, ty: ed.ty } : false, (e, s) => {
  const r = cv.getBoundingClientRect();
  ed.tx = clamp(s.tx + (e.clientX - s.x) / r.width, .05, .95);
  ed.ty = clamp(s.ty + (e.clientY - s.y) / r.height, .05, .95);
  redraw();
});

// ---------------------------------------------------------------- opening a file
const once = (el, ok) => new Promise((yes, no) => { el.addEventListener(ok, yes, { once: true }); el.addEventListener('error', () => no(el.error || new Error('media')), { once: true }); });
const library = () => import('./vendor/mediabunny.min.mjs');
let round = 0;

async function load(file, isSample = false) {
  const mine = ++round;
  if (!isSample) say(t('loading'));
  const url = URL.createObjectURL(file), probe = Object.assign(document.createElement('video'), { muted: true, playsInline: true, preload: 'auto', src: url });
  try {
    await once(probe, 'loadeddata');
    if (!probe.videoWidth) throw new Error('no picture');
  } catch {
    URL.revokeObjectURL(url);
    if (mine === round) say(t('err_open'));
    return;
  }
  if (mine !== round) return;
  if (!isFinite(probe.duration)) { probe.currentTime = 1e7; await once(probe, 'seeked'); }
  const old = video.src;
  Object.assign(ed, { file, isSample, name: file.name.replace(/\.[^.]+$/, ''), bytes: file.size, w: probe.videoWidth, h: probe.videoHeight, dur: probe.duration, a: 0, b: probe.duration, fps: 30, hasSound: true, turns: 0, mirror: false, speed: 1, fadeIn: false, fadeOut: false });
  video.src = url;
  video.playbackRate = 1;
  if (old) URL.revokeObjectURL(old);
  $('filename').textContent = isSample ? t('sample') : `${file.name}, ${fmtSize(file.size)}`;
  say('');
  showPanel();
  refresh();
  film(probe, mine);
  if (!isSample) details(file, mine);
}

/** The frame rate and sound are only known after reading the file itself. */
async function details(file, mine) {
  try {
    const { Input, BlobSource, ALL_FORMATS } = await library();
    const input = new Input({ source: new BlobSource(file), formats: ALL_FORMATS });
    const [v, a] = [await input.getPrimaryVideoTrack(), await input.getPrimaryAudioTrack()];
    const stats = v && await v.computePacketStats(90);
    if (mine !== round) return;
    ed.hasSound = !!a;
    if (stats?.averagePacketRate) ed.fps = clamp(stats.averagePacketRate, 1, 120);
    showPanel(false);
    refresh();
  } catch { /* The estimate then stays with the usual 30 frames a second. */ }
}

async function film(probe, mine) {
  const f = $('film'), x = f.getContext('2d'), n = 10, cw = f.width / n;
  x.clearRect(0, 0, f.width, f.height);
  for (let i = 0; i < n && mine === round; i++) {
    probe.currentTime = ed.dur * (i + .5) / n;
    await once(probe, 'seeked').catch(() => {});
    if (mine !== round) return;
    const k = Math.max(cw / ed.w, f.height / ed.h), w = cw / k, h = f.height / k;
    x.drawImage(probe, (ed.w - w) / 2, (ed.h - h) / 2, w, h, i * cw, 0, cw + 1, f.height);
  }
}

$('open').onclick = () => $('file').click();
$('file').onchange = e => { if (e.target.files[0]) load(e.target.files[0]); e.target.value = ''; };
const view = $('view');
addEventListener('dragover', e => { e.preventDefault(); view.classList.add('over'); });
addEventListener('dragleave', e => { if (!e.relatedTarget) view.classList.remove('over'); });
addEventListener('drop', e => { e.preventDefault(); view.classList.remove('over'); const f = e.dataTransfer.files[0]; if (f && !ed.job) load(f); });

function download(blob, name) {
  const a = Object.assign(document.createElement('a'), { href: URL.createObjectURL(blob), download: name });
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 60000);
}
$('frame').onclick = () => {
  if (video.readyState < 2) return;
  const [w, h] = frameSize(), c = Object.assign(document.createElement('canvas'), { width: w, height: h });
  paint(c.getContext('2d'), w, h, video, ed.w, ed.h);
  c.toBlob(b => download(b, ed.name + '-frame.png'), 'image/png');
};

// ---------------------------------------------------------------- saving
$('save').onclick = async () => {
  if (ed.job) { ed.job.stop = true; return; }
  if (typeof VideoEncoder === 'undefined') return say(t('err_browser'));
  const job = ed.job = { stop: false };
  video.pause();
  $('editor').classList.add('busy');
  refresh();
  say(t('working', { p: 0 }));
  try {
    const limit = ed.limit * 1e6, p = plan();
    let blob;
    // Encoders drift from the asked bitrate, so a result over the limit is made again, smaller.
    for (let tries = 0; tries < 3; tries++) {
      blob = await encode(p, job);
      if (!limit || blob.size <= limit) break;
      p.kbps *= limit / blob.size * .93;
    }
    if (limit && blob.size > limit) throw new Error('over limit');
    const name = `${ed.name}-compressed.${job.ext}`;
    download(blob, name);
    ed.last = blob;
    if (!window.ipc) say(t('done', { n: name, s: fmtSize(blob.size) }));
  } catch (e) {
    if (job.stop) say(''); else { console.error(e); say(t(e.message === 'browser' ? 'err_browser' : 'err_save')); }
  } finally {
    ed.job = null;
    refresh();
  }
};

async function encode(p, job) {
  const M = await library();
  const input = new M.Input({ source: new M.BlobSource(ed.file), formats: M.ALL_FORMATS });
  const track = await input.getPrimaryVideoTrack(), sound = ownSound() ? await input.getPrimaryAudioTrack() : null;
  if (!track || !await track.canDecode()) throw new Error('browser');
  const bitrate = Math.round(p.kbps * 1000), size = { width: p.w, height: p.h, bitrate };
  let kind = ed.type, codec = await M.getFirstEncodableVideoCodec(kind === 'mp4' ? ['avc'] : ['vp9', 'vp8'], size);
  if (!codec) { kind = kind === 'mp4' ? 'webm' : 'mp4'; codec = await M.getFirstEncodableVideoCodec(kind === 'mp4' ? ['avc'] : ['vp9', 'vp8'], size); }
  if (!codec) throw new Error('browser');
  job.ext = kind;
  const output = new M.Output({ format: kind === 'mp4' ? new M.Mp4OutputFormat({ fastStart: 'in-memory' }) : new M.WebMOutputFormat(), target: new M.BufferTarget() });
  const canvas = Object.assign(document.createElement('canvas'), { width: p.w, height: p.h }), x = canvas.getContext('2d');
  const picture = new M.CanvasSource(canvas, { codec, bitrate, keyFrameInterval: 4 });
  output.addVideoTrack(picture);
  let voice = null;
  if (ed.music || sound && await sound.canDecode()) {
    const ac = await M.getFirstEncodableAudioCodec(kind === 'mp4' ? ['aac', 'opus'] : ['opus'], { numberOfChannels: 2, sampleRate: 48000, bitrate: p.audio * 1000 });
    if (ac) output.addAudioTrack(voice = new M.AudioBufferSource({ codec: ac, bitrate: p.audio * 1000 }));
  }
  await output.start();

  const check = () => { if (job.stop) throw new Error('stopped'); };
  const drawFrames = async () => {
    const step = 1 / p.fps;
    let next = 0, last = null;
    const add = async (time, length) => { await picture.add(time, length); };
    for await (const { canvas: frame, timestamp, duration } of new M.CanvasSink(track, { poolSize: 2 }).canvases(ed.a, ed.b)) {
      check();
      const time = Math.max(0, timestamp - ed.a) / ed.speed;
      if (time < next - step * .25) continue;
      next = Math.max(next + step, time);
      paint(x, p.w, p.h, frame, ed.w, ed.h);
      darken(x, p.w, p.h, time, p.s);
      await add(time, Math.min(Math.max(step, duration / ed.speed), Math.max(.001, p.s - time)));
      last = time;
      say(t('working', { p: Math.min(99, Math.round(time / p.s * 100)) }));
    }
    if (last === null) throw new Error('empty');
    picture.close();
  };
  const copySound = async () => {
    if (!voice) return;
    if (ed.music || ed.speed !== 1 || ed.fadeIn || ed.fadeOut) {
      await voice.add(await mixSound(M, sound, p.s, check));
      voice.close();
      return;
    }
    let from = null;
    for await (const { buffer, timestamp } of new M.AudioBufferSink(sound).buffers(ed.a, ed.b)) {
      check();
      const rate = buffer.sampleRate, start = Math.max(0, Math.round((ed.a - timestamp) * rate)), end = Math.min(buffer.length, Math.round((ed.b - timestamp) * rate));
      if (end <= start) continue;
      const channels = Math.min(2, buffer.numberOfChannels);
      if (from === null) {
        // Sound that begins late in the clip stays late.
        from = Math.round(Math.max(0, timestamp - ed.a) * rate);
        if (from > rate * .02) await voice.add(new AudioBuffer({ length: from, sampleRate: rate, numberOfChannels: channels }));
      }
      const part = new AudioBuffer({ length: end - start, sampleRate: rate, numberOfChannels: channels });
      for (let c = 0; c < channels; c++) {
        const data = buffer.getChannelData(c).slice(start, end);
        if (ed.volume !== 1) for (let i = 0; i < data.length; i++) data[i] = clamp(data[i] * ed.volume, -1, 1);
        part.copyToChannel(data, c);
      }
      await voice.add(part);
    }
    voice.close();
  };
  try {
    await Promise.all([drawFrames(), copySound()]);
    await output.finalize();
  } catch (e) {
    await output.cancel().catch(() => {});
    throw e;
  }
  return new Blob([output.target.buffer], { type: kind === 'mp4' ? 'video/mp4' : 'video/webm' });
}

/** The whole soundtrack at once: the clip's own sound at its new speed, music under it, and fades. */
async function mixSound(M, sound, seconds, check) {
  const rate = 48000, mix = new OfflineAudioContext(2, Math.max(1, Math.ceil(seconds * rate)), rate), out = mix.createGain();
  out.connect(mix.destination);
  if (ed.fadeIn) { out.gain.setValueAtTime(0, 0); out.gain.linearRampToValueAtTime(1, Math.min(FADE, seconds)); }
  if (ed.fadeOut) { out.gain.setValueAtTime(1, Math.max(ed.fadeIn ? FADE : 0, seconds - FADE)); out.gain.linearRampToValueAtTime(0, seconds); }
  const play = (buffer, volume, loop) => {
    const source = Object.assign(mix.createBufferSource(), { buffer, loop }), level = mix.createGain();
    level.gain.value = volume;
    source.connect(level).connect(out);
    source.start();
  };
  if (sound) {
    const length = Math.ceil((ed.b - ed.a) * rate), whole = new OfflineAudioContext(2, length, rate);
    for await (const { buffer, timestamp } of new M.AudioBufferSink(sound).buffers(ed.a, ed.b)) {
      check();
      const s = Object.assign(whole.createBufferSource(), { buffer }), late = timestamp - ed.a;
      s.connect(whole.destination);
      s.start(Math.max(0, late), Math.max(0, -late));
    }
    play(stretch(await whole.startRendering(), ed.speed), ed.volume, false);
  }
  if (ed.music) play(ed.music.sound, ed.musicVolume, true);
  const done = await mix.startRendering();
  check();
  return done;
}

/** Changes the length of a sound but not its pitch, by overlapping short pieces where they match best. */
function stretch(input, speed) {
  if (speed === 1) return input;
  const size = 2048, hop = size / 2, reach = 480, rate = input.sampleRate, total = Math.ceil(input.length / speed);
  const from = [input.getChannelData(0), input.getChannelData(1)], out = new AudioBuffer({ length: total, sampleRate: rate, numberOfChannels: 2 }), to = [out.getChannelData(0), out.getChannelData(1)];
  const curve = Float32Array.from({ length: size }, (_, i) => .5 - .5 * Math.cos(2 * Math.PI * i / size));
  let wanted = 0;
  for (let at = 0, n = 0; at < total; at += hop, n++) {
    const ideal = Math.round(at * speed);
    let best = ideal;
    if (n) {
      let top = -Infinity;
      for (let d = -reach; d <= reach; d += 6) {
        const start = ideal + d;
        if (start < 0) continue;
        let sum = 0;
        for (let i = 0; i < hop; i += 6) sum += (from[0][start + i] || 0) * (from[0][wanted + i] || 0) + (from[1][start + i] || 0) * (from[1][wanted + i] || 0);
        if (sum > top) { top = sum; best = start; }
      }
    }
    for (let c = 0; c < 2; c++) for (let i = 0; i < size && at + i < total; i++) to[c][at + i] += (from[c][best + i] || 0) * (n || i >= hop ? curve[i] : 1);
    // The next piece should continue exactly here.
    wanted = best + hop;
  }
  return out;
}

// ---------------------------------------------------------------- demo clip and sample
$('demo').onclick = () => $('demo').paused ? $('demo').play() : $('demo').pause();
// Browsers only start clips by themselves without sound, so sound is a button.
$('sound').onclick = () => {
  const v = $('demo');
  v.muted = !v.muted;
  $('sound').setAttribute('aria-pressed', String(!v.muted));
  if (!v.muted) { v.currentTime = 0; v.play(); }
};
if (DESK) $('demo').remove(); else new IntersectionObserver(([e]) => { if (e.isIntersecting) $('demo').play().catch(() => {}); else $('demo').pause(); }, { threshold: .3 }).observe($('demo'));

translate();
document.fonts.ready.then(redraw);
fetch('media/sample.mp4').then(r => r.blob()).then(b => { if (!round) load(new File([b], 'skateboard.mp4', { type: 'video/mp4' }), true); }).catch(() => {});
