// SPDX-License-Identifier: GPL-3.0-only
import { h, fill, icon, phone, keep, home, go, back, screen, sheet, confirm, toast, show, ib, button, card, pad, head, row, toggle,
  segment, chip, field, input, stepper, picker, slider, empty, progress, choose, Problem } from './kit/kit.js'

const TILE = 128
let grounds = []
const num = n => Math.round(n).toLocaleString('en')
const when = t => { const d = new Date(t * 1000), n = new Date(); return d.toDateString() === n.toDateString() ? 'today, ' + d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : d.toLocaleDateString([], { day: 'numeric', month: 'short', year: d.getFullYear() === n.getFullYear() ? undefined : 'numeric' }) }

// ---------------------------------------------------------------- your maps

async function start() {
  const list = h('div.gap')
  const s = screen({ title: 'WorldPainter', big: true, actions: ib('folder_open', 'Open a map from a computer', bring), foot: button('New map', newMap, { kind: 'wide', icon: 'add' }), returned: load }, list)
  home(s)
  async function load() {
    const maps = await phone.call('maps')
    fill(list, maps.length ? maps.map(m => h('div.card.world', h('button.press', { onclick: () => edit(m.id), 'aria-label': m.name },
      m.picture ? h('img', { src: `/~/picture?id=${m.id}&t=${m.edited}`, alt: '' }) : h('span', icon('map')),
      h('div.mid', h('div.name', m.name), h('div.dim', `${num(m.w)} × ${num(m.h)} blocks`), h('div.dim', when(m.edited)))), ib('more_vert', 'More', () => more(m))))
      : empty('landscape', 'Paint your own Minecraft world', 'Make an island or mountains, shape them with your finger, and play on them in Minecraft.'))
  }
  function more(m) {
    const p = sheet(m.name,
      card(row({ icon: 'upload', name: 'Export to Minecraft', onclick: () => { p.close(); exportScreen(m.id, m.name) } }),
        row({ icon: 'edit', name: 'Rename', onclick: () => { p.close(); rename(m).then(load) } }),
        row({ icon: 'content_copy', name: 'Make a copy', onclick: async () => { p.close(); await phone.call('copy', { id: m.id }); load() } }),
        row({ icon: 'save', name: 'Save the file for a computer', about: 'WorldPainter on a PC opens it', onclick: () => { p.close(); saveFile(m.id) } }),
        row({ icon: 'delete', name: 'Delete', onclick: async () => { p.close(); if (await confirm(`Delete ${m.name}?`, 'The map is gone for good. Minecraft worlds you exported stay.', 'Delete', { danger: true })) { await phone.call('remove', { id: m.id }); load() } } })))
  }
  await load()
}
function rename(m) {
  return new Promise(done => {
    let name = m.name
    const i = input(name, v => name = v, { autocapitalize: 'sentences' })
    const p = sheet('Rename', i, button('Save', async () => { p.close(); await phone.call('rename', { id: m.id, name }); m.name = name.trim() || 'My world'; done(m) }, { kind: 'wide' }))
    i.focus(); i.select()
  })
}
async function bring() {
  const [f] = await phone.pick(['*/*'])
  if (f) edit(await waiting('Opening the map', phone.call('bring', { path: f.path, name: f.name })))
}
async function saveFile(id) {
  const at = await waiting('Saving', phone.call('file', { id }))
  toast(`Saved in ${at.where}`)
}
/** A panel while something takes a moment. */
async function waiting(text, promise) {
  let p, bar
  const t = setTimeout(() => { p = sheet(text, bar = progress(null)) }, 250), off = phone.on('making', v => bar && bar.set(v >= 1 ? null : v))
  try { return await promise } finally { clearTimeout(t); off(); p && p.close() }
}

// ---------------------------------------------------------------- a new map

const LOOKS = [['island', 'Island'], ['hills', 'Hills'], ['mountains', 'Mountains'], ['flat', 'Flat'], ['picture', 'Picture']]
const GROUNDS = [['green', 'Grass'], ['snow', 'Snow'], ['desert', 'Desert'], ['mesa', 'Mesa'], ['mushroom', 'Mushroom'], ['rock', 'Rock']]
const SIZES = [[4, 'Small'], [8, 'Medium'], [16, 'Large'], [32, 'Huge']]
const luck = () => String(Math.floor(Math.random() * 1e9))

function newMap() {
  const want = { look: 'island', ground: 'green', size: 8, round: false, seed: luck() }, pic = { file: null, low: 40, high: 140 }
  let name = '', busy = false, again = false, timer, good = false
  const img = h('img', { alt: 'Your new map' }), bar = progress(0), view = h('div.preview', img, bar)
  const make = button('Create', async () => {
    make.disabled = true
    try { const id = await phone.call('create', { name: name || LOOKS.find(l => l[0] === want.look)[1].replace('Picture', 'My world') }); back(); edit(id) } finally { make.disabled = false }
  }, { kind: 'wide', disabled: true })
  const off = phone.on('making', v => bar.set(v))
  const options = h('div.gap')
  const s = screen({ title: 'New map', foot: make, left: () => { off(); clearTimeout(timer) } }, view, options)
  const later = () => { good = false; make.disabled = true; clearTimeout(timer); timer = setTimeout(preview, 350) }
  async function preview() {
    if (busy) { again = true; return }
    if (want.look === 'picture' && !pic.file) { img.removeAttribute('src'); return }
    busy = true; again = false; view.classList.add('busy')
    try {
      await (want.look === 'picture' ? phone.call('picture', { file: pic.file, size: want.size * TILE, low: pic.low, high: pic.high }) : phone.call('make', want))
      if (!again) { img.src = '/~/whole?t=' + Date.now(); good = true }
    } catch (e) { if (want.look === 'picture') { pic.file = null; draw() } if (s.isConnected) show(e) } finally {
      busy = false
      if (again && s.isConnected) preview()
      else { view.classList.remove('busy'); make.disabled = !good }
    }
  }
  const change = (k, v) => { want[k] = v; draw(); later() }
  function draw() {
    const p = want.look === 'picture'
    fill(options,
      h('div.chips', LOOKS.map(([v, t]) => chip(t, want.look === v, () => want.look !== v && change('look', v)))),
      p ? pad(h('div.dim', 'A black and white picture of the heights: bright places become mountains, dark ones valleys. The sea is at 62.'),
        button(pic.file ? 'Another picture' : 'Choose a picture', async () => { const [f] = await phone.pick(['image/*']); if (f) { pic.file = f.path; draw(); later() } }, { kind: 'tonal wide', icon: 'image' }),
        pic.file && h('div.two', field('Black is at', stepper(pic.low, v => { pic.low = v; later() }, { min: -60, max: 300, step: 5 })), field('White is at', stepper(pic.high, v => { pic.high = v; later() }, { min: -40, max: 318, step: 5 }))))
        : [head('Ground'), h('div.chips', GROUNDS.map(([v, t]) => chip(t, want.ground === v, () => change('ground', v))))],
      head('Size'), segment(SIZES, want.size, v => { want.size = v; draw(); later() }),
      h('div.dim', `${num(want.size * TILE)} × ${num(want.size * TILE)} blocks, ${want.size < 8 ? 'about 2 minutes to run across' : want.size < 16 ? 'about 4 minutes to walk across' : want.size < 32 ? 'about 8 minutes to walk across' : 'a quarter of an hour to walk across. Exporting it takes long'}.`),
      pad(field('Name', input(name, v => name = v, { placeholder: 'My world', autocapitalize: 'sentences' })),
        !p && field('Seed (the same one makes the same map)', h('div.side', input(want.seed, v => { want.seed = v; later() }), ib('casino', 'Another one', () => change('seed', luck()))))),
      !p && want.look !== 'island' && card(toggle('Round map', want.round, v => { want.round = v; later() })))
  }
  draw(); go(s); preview()
}

// ---------------------------------------------------------------- painting

const HEIGHT = [['raise', 'Raise'], ['lower', 'Lower'], ['smooth', 'Smooth'], ['flat', 'Flatten']]
const NATURE = [['forest', 'Forest'], ['pine', 'Pine trees'], ['jungle', 'Jungle'], ['swamp', 'Swamp'], ['snow', 'Snow'], ['river', 'River']]
const UNDER = [['caves', 'Caves'], ['caverns', 'Caverns'], ['chasms', 'Ravines'], ['ores', 'More ores'], ['void', 'Hole to the void']]
const TOOLS = [['move', 'Move', 'touch_app'], ['height', 'Height', 'landscape'], ['ground', 'Ground', 'format_paint'], ['nature', 'Nature', 'forest'], ['water', 'Water', 'water_drop'], ['under', 'Below', 'layers']]
const brush = { height: 'raise', ground: 'SAND', nature: 'forest', under: 'caves', off: false, water: 'fill', level: 62, ...keep.get('brush', {}), sizes: { height: 40, ground: 16, nature: 30, under: 30, ...keep.get('brush', {}).sizes }, powers: { height: .4, ground: 1, nature: .6, under: .6, ...keep.get('brush', {}).powers } }
const saveBrush = () => keep.set('brush', brush)
const SIZE = [2, 3, 4, 6, 8, 11, 16, 22, 30, 40, 55, 75, 100, 140, 200, 280]

async function edit(id) {
  let info = await waiting('Opening the map', phone.call('enter', { id }))
  const m = { id, name: info.name }
  const canvas = h('canvas.map'), ctx = canvas.getContext('2d'), options = h('div.options')
  const undo = ib('undo', 'Undo', () => step('undo')), redo = ib('redo', 'Do it again', () => step('redo'))
  const strip = h('div.tools'), about = h('div.about')
  let tool = 'height', w = 0, hh = 0, queued = false, lines = keep.get('lines', false), placing = false, saver
  const s = screen({ title: '', flush: true, left: () => { watch.disconnect(); off(); clearTimeout(saver); document.removeEventListener('visibilitychange', hidden); phone.call('keep').then(() => 0) } },
    canvas,
    h('div.top', ib('arrow_back', 'Back', back), undo, redo, h('div.grow'), button('Export', async () => { await quiet(); exportScreen(id, m.name) }, { kind: 'small' }), ib('more_vert', 'More', menu)),
    about, h('div.panel', options, strip))
  s.classList.add('editor')
  const off = phone.on('dark', () => draw())
  const hidden = () => { if (document.hidden) phone.call('keep') }
  document.addEventListener('visibilitychange', hidden)

  // ---- the view: x, y (block in the middle), px (screen dots a block has)
  const view = { x: (info.x + info.w / 2) * TILE, y: (info.y + info.h / 2) * TILE, px: 1 }
  const sx = x => (x - view.x) * view.px + w / 2, sy = y => (y - view.y) * view.px + hh / 2
  const bx = p => view.x + (p - w / 2) / view.px, by = p => view.y + (p - hh / 2) / view.px
  const draw = () => { if (!queued) { queued = true; requestAnimationFrame(paint) } }
  const watch = new ResizeObserver(() => {
    const r = s.body.getBoundingClientRect(), d = window.devicePixelRatio || 1, first = !w
    w = r.width; hh = r.height
    canvas.width = w * d; canvas.height = hh * d
    ctx.setTransform(d, 0, 0, d, 0, 0)
    if (first) { const free = hh - 330; view.px = Math.min(w / info.w, free / info.h) / TILE * .96; view.y += 85 / view.px }
    draw()
  })
  const small = () => Math.min(w / (info.w * TILE), hh / (info.h * TILE)) * .4

  // ---- the squares: each knows which version of the map it shows
  const squares = new Map(), newest = new Map()
  let loading = 0
  const level = () => Math.max(0, Math.min(5, Math.round(-Math.log2(view.px * Math.min(2, window.devicePixelRatio || 1)))))
  function changed(tiles) {
    for (const [x, y] of tiles) for (let o = 0; o < 6; o++) { const k = o + '/' + (x >> o) + '/' + (y >> o); newest.set(k, (newest.get(k) || 0) + 1) }
    draw()
  }
  function fetchSquare(k, o, x, y) {
    let q = squares.get(k)
    if (!q) { squares.set(k, q = { img: null, has: -1, busy: false }); if (squares.size > 260) for (const [kk, qq] of squares) if (!qq.busy && kk !== k) { squares.delete(kk); break } }
    const v = newest.get(k) || 0
    if (q.busy || q.has === v || loading >= 4) return
    q.busy = true; loading++
    const img = new Image(), end = ok => { q.busy = false; loading--; if (ok) q.img = img; q.has = v; draw() }
    img.onload = () => end(true); img.onerror = () => end(false)
    img.src = `/~/look?id=${id}&out=${o}&x=${x}&y=${y}&v=${v}&lines=${lines ? 1 : 0}`
  }
  function paint() {
    queued = false
    if (!w || !s.isConnected) return
    const dark = document.documentElement.classList.contains('dark')
    ctx.fillStyle = info.around === 'sea' ? '#3143e0' : dark ? '#1a212b' : '#c9d0d8'; ctx.fillRect(0, 0, w, hh)
    const o = level(), blocks = TILE << o
    const x0 = Math.max(info.x >> o, Math.floor(bx(0) / blocks)), x1 = Math.min(info.x + info.w - 1 >> o, Math.floor(bx(w) / blocks))
    const y0 = Math.max(info.y >> o, Math.floor(by(0) / blocks)), y1 = Math.min(info.y + info.h - 1 >> o, Math.floor(by(hh) / blocks))
    const want = []
    ctx.imageSmoothingEnabled = view.px * (1 << o) < 1.5
    for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) {
      const k = o + '/' + x + '/' + y, q = squares.get(k), l = Math.round(sx(x * blocks)), t = Math.round(sy(y * blocks)), r = Math.round(sx((x + 1) * blocks)), b = Math.round(sy((y + 1) * blocks))
      if (q && q.img) { ctx.drawImage(q.img, l, t, r - l, b - t); squares.delete(k); squares.set(k, q) }
      else for (let up = 1; up < 6 - o; up++) {
        const p = squares.get((o + up) + '/' + (x >> up) + '/' + (y >> up))
        if (p && p.img) { const n = TILE / (1 << up); ctx.drawImage(p.img, (x - (x >> up << up)) * n, (y - (y >> up << up)) * n, n, n, l, t, r - l, b - t); break }
      }
      if (!q || q.has !== (newest.get(k) || 0)) want.push([Math.hypot((l + r) / 2 - w / 2, (t + b) / 2 - hh / 2), k, o, x, y])
    }
    want.sort((a, b) => a[0] - b[0])
    for (const [, k, o, x, y] of want) fetchSquare(k, o, x, y)
    spot(sx(info.spawn[0]), sy(info.spawn[1]))
    if (ring) { circle(ring[0], ring[1], size() * view.px, '#000', 3); circle(ring[0], ring[1], size() * view.px, '#fff', 1.5) }
  }
  const circle = (x, y, r, c, l) => { ctx.beginPath(); ctx.arc(x, y, Math.max(3, r), 0, 7); ctx.strokeStyle = c; ctx.lineWidth = l; ctx.stroke() }
  function spot(x, y) {        // where players start
    ctx.beginPath(); ctx.moveTo(x, y); ctx.bezierCurveTo(x - 4, y - 8, x - 10, y - 11, x - 10, y - 18); ctx.arc(x, y - 18, 10, Math.PI, 0); ctx.bezierCurveTo(x + 10, y - 11, x + 4, y - 8, x, y)
    ctx.fillStyle = '#e5484d'; ctx.fill(); ctx.strokeStyle = '#fff'; ctx.lineWidth = 2; ctx.stroke()
    ctx.beginPath(); ctx.arc(x, y - 18, 3.5, 0, 7); ctx.fillStyle = '#fff'; ctx.fill()
  }

  // ---- strokes: what the finger did since the last answer goes in one order
  let points = [], first = false, sending = null, ring = null, holding = null
  const size = () => brush.sizes[tool] || 16
  const painting = () => !placing && (tool === 'height' || tool === 'ground' || tool === 'nature' || tool === 'under')
  const what = () => tool === 'height' ? { tool: brush.height } : tool === 'ground' ? { tool: 'ground', what: brush.ground } : { tool: 'layer', what: brush[tool], off: brush.off }
  async function send(order) {
    while (points.length) {
      const some = points; points = []
      const f = first; first = false
      took(await phone.call('paint', { id, do: 'stroke', ...order, points: some, first: f }))
    }
  }
  function push(p) {
    points.push(Math.round(bx(p[0])), Math.round(by(p[1])))
    if (!sending) sending = send({ ...what(), size: size(), power: brush.powers[tool] }).catch(e => { points = []; show(e) }).then(() => { sending = null })
  }
  function took(got) {
    if (got.tiles) changed(got.tiles)
    Object.assign(info, { undo: got.undo, redo: got.redo })
    undo.disabled = !info.undo; redo.disabled = !info.redo
    clearTimeout(saver); saver = setTimeout(() => phone.call('keep'), 15000)
  }
  const quiet = async () => { while (sending) await sending }
  async function step(which) { await quiet(); took(await phone.call('paint', { id, do: which })) }

  // ---- fingers: one paints (or moves), two always move and zoom
  const fingers = new Map()
  let mode = null, began = 0, from = null, wait
  const at = e => { const r = canvas.getBoundingClientRect(); return [e.clientX - r.left, e.clientY - r.top] }
  const middle = () => { const f = [...fingers.values()]; return [f.reduce((a, p) => a + p[0], 0) / f.length, f.reduce((a, p) => a + p[1], 0) / f.length, f.length > 1 ? Math.hypot(f[0][0] - f[1][0], f[0][1] - f[1][1]) : 0] }
  function zoom(px, x, y) { const X = bx(x), Y = by(y); view.px = Math.max(small(), Math.min(16, px)); view.x = X - (x - w / 2) / view.px; view.y = Y - (y - hh / 2) / view.px }
  function begin() {
    if (mode !== 'wait') return
    clearTimeout(wait); mode = 'paint'; first = true; ring = from; push(from); draw()
    if (tool === 'height' && brush.height !== 'flat') holding = setInterval(() => { if (!points.length && !sending) push(ring) }, 60)
  }
  function finish() { clearInterval(holding); clearTimeout(wait); ring = null; draw() }
  canvas.onpointerdown = e => {
    try { canvas.setPointerCapture(e.pointerId) } catch (x) { /* a made-up finger of the tests */ }
    fingers.set(e.pointerId, at(e))
    if (fingers.size === 1) { from = at(e); began = e.timeStamp; mode = painting() ? 'wait' : 'tap'; if (mode === 'wait') wait = setTimeout(begin, 130) }
    else { finish(); mode = 'move' }
  }
  canvas.onpointermove = e => {
    if (!fingers.has(e.pointerId)) return
    const a = middle(); fingers.set(e.pointerId, at(e)); const b = middle()
    if (mode === 'wait' && Math.hypot(b[0] - from[0], b[1] - from[1]) > 7) begin()
    if (mode === 'tap' && Math.hypot(b[0] - from[0], b[1] - from[1]) > 8) mode = 'move'
    if (mode === 'paint') { ring = b; push(b) }
    if (mode === 'move') { view.x -= (b[0] - a[0]) / view.px; view.y -= (b[1] - a[1]) / view.px; if (a[2] && b[2]) zoom(view.px * b[2] / a[2], b[0], b[1]) }
    draw()
  }
  canvas.onpointerup = canvas.onpointercancel = e => {
    if (!fingers.delete(e.pointerId)) return
    if (fingers.size) return
    if (mode === 'wait') begin()
    finish()
    if (mode === 'tap' && e.type === 'pointerup') tap(from)
    mode = null
    view.x = Math.max(info.x * TILE, Math.min((info.x + info.w) * TILE, view.x)); view.y = Math.max(info.y * TILE, Math.min((info.y + info.h) * TILE + 170 / view.px, view.y))
  }
  canvas.onwheel = e => { const p = at(e); zoom(view.px * 2 ** (-Math.sign(e.deltaY) / 2), p[0], p[1]); draw() }
  async function tap(p) {
    const x = Math.floor(bx(p[0])), y = Math.floor(by(p[1]))
    if (placing) { placing = false; fill(about); Object.assign(info, await phone.call('paint', { id, do: 'spawn', x, y })); toast('Players start here'); draw(); return }
    if (tool === 'water') return took(await phone.call('paint', { id, do: 'pour', x, y, ...(brush.water === 'fill' ? { level: brush.level } : {}) }))
    const t = await phone.call('at', { id, x, y })
    if (t) { fill(about, h('div.card.place', h('div.mid', h('div.name', t.ground), h('div.dim', `Height ${t.height}` + (t.water ? `, under ${t.water} blocks of water` : '') + ` · X ${x}, Z ${y}`)), ib('close', 'Close', () => fill(about)))) } else fill(about)
  }

  // ---- the tools at the bottom
  function bars() {
    const s = SIZE.reduce((best, v, i) => Math.abs(v - size()) < Math.abs(SIZE[best] - size()) ? i : best, 0)
    return h('div.bars',
      h('label', h('span', 'Size'), slider(s, v => { brush.sizes[tool] = SIZE[v]; saveBrush(); ring = [w / 2, (hh - 230) / 2]; draw(); clearTimeout(bars.t); bars.t = setTimeout(() => { if (!mode) { ring = null; draw() } }, 700) }, { max: SIZE.length - 1 })),
      h('label', h('span', 'Strength'), slider(Math.round(brush.powers[tool] * 20), v => { brush.powers[tool] = v / 20; saveBrush() }, { min: 1, max: 20 })))
  }
  const pickOne = (list, key) => h('div.scroll', key !== 'ground' && key !== 'height' ? chip('Erase', brush.off, () => { brush.off = !brush.off; saveBrush(); show_() }, 'remove') : null,
    list.map(([v, t, c]) => { const b = chip(t, brush[key] === v, () => { brush[key] = v; saveBrush(); show_() }); if (c) b.prepend(h('i', { style: { background: c } })); return b }))
  function show_() {
    const was = options.querySelector('.scroll'), left = was && was.dataset.of === tool ? was.scrollLeft : null
    fill(options, tool === 'move' ? h('div.dim', 'Drag to move, pinch to zoom, tap to see what’s there. With the other tools, two fingers move the map.')
      : tool === 'height' ? [segment(HEIGHT, brush.height, v => { brush.height = v; saveBrush() }), bars()]
        : tool === 'ground' ? [h('div.line', pickOne(grounds, 'ground'), ib('search', 'Find a ground', async () => { const v = await choose('Ground', grounds.map(g => [g[0], g[1]]), brush.ground, { search: true }); if (v) { brush.ground = v; saveBrush(); show_(); reveal() } })), bars()]
          : tool === 'nature' ? [pickOne(NATURE, 'nature'), bars()] : tool === 'under' ? [pickOne(UNDER, 'under'), bars()]
            : [segment([['fill', 'Fill with water'], ['dry', 'Take water away']], brush.water, v => { brush.water = v; saveBrush(); show_() }),
              brush.water === 'fill' ? h('div.line', h('div.dim', 'Tap a valley to fill it up to height'), stepper(brush.level, v => { brush.level = v; saveBrush() }, { min: -60, max: 318 })) : h('div.dim', 'Tap a lake or the sea to empty it.')])
    const now = options.querySelector('.scroll')
    if (now) { now.dataset.of = tool; if (left != null) now.scrollLeft = left }
    fill(strip, TOOLS.map(([v, t, i]) => h('button', { class: v === tool ? 'on' : '', onclick: () => { tool = v; placing = false; fill(about); show_(); reveal() } }, h('span', icon(i)), t)))
    undo.disabled = !info.undo; redo.disabled = !info.redo
  }
  const reveal = () => { const c = options.querySelector('.scroll .chip.on:last-of-type') || options.querySelector('.scroll .chip.on'); if (c) c.parentNode.scrollLeft = c.offsetLeft - c.parentNode.offsetLeft - 60 }
  function menu() {
    const p = sheet(m.name, card(
      row({ icon: 'edit', name: 'Rename', onclick: () => { p.close(); rename(m) } }),
      row({ icon: 'location_on', name: 'Where players start', about: 'Then tap a place on the map', onclick: () => { p.close(); placing = true; fill(about, h('div.card.place', h('div.mid', h('div.name', 'Tap where players start')), ib('close', 'Close', () => { placing = false; fill(about) }))) } }),
      row({ icon: 'public', name: 'Around your map', about: { land: 'Land that Minecraft makes', sea: 'Sea without end', nothing: 'Nothing' }[info.around], onclick: async () => {
        p.close()
        const v = await choose('Around your map', [['sea', 'Sea without end'], ['land', 'Land that Minecraft makes'], ['nothing', 'Nothing', 'The map ends at a cliff into the void']], info.around)
        if (v) { Object.assign(info, await phone.call('paint', { id, do: 'around', what: v })); draw() }
      } }),
      row({ icon: 'save', name: 'Save the file for a computer', about: 'WorldPainter on a PC opens it', onclick: async () => { p.close(); await quiet(); saveFile(id) } }),
      toggle('Height lines', lines, v => { lines = v; keep.set('lines', v); squares.clear(); draw() })))
  }
  show_(); go(s); watch.observe(s.body)
  s.map = { sx, sy, view, draw }
  reveal()
}

// ---------------------------------------------------------------- to Minecraft

async function exportScreen(id, name) {
  const versions = await phone.call('versions', { id })
  const want = { version: versions.some(v => v[0] === keep.get('version')) ? keep.get('version') : versions[0][0], mode: 'creative', cheats: true }
  let busy = false
  const body = h('div.gap'), foot = h('div')
  const s = screen({ title: 'Export to Minecraft', foot, beforeBack: () => { if (busy) { stop(); return true } } }, body)
  const stop = async () => { if (await confirm('Stop exporting?', 'Your map stays as it is.', 'Stop', { no: 'Go on' }) && busy) phone.call('stop') }
  function ask() {
    fill(body, field('Minecraft version (Java Edition)', picker('Minecraft version', versions, want.version, v => { want.version = v; keep.set('version', v) })),
      field('Play as', segment([['creative', 'Creative'], ['survival', 'Survival']], want.mode, v => { want.mode = v; want.cheats = v === 'creative'; ask() })),
      card(toggle('Allow commands', want.cheats, v => want.cheats = v)))
    fill(foot, button('Export', run, { kind: 'wide', icon: 'upload' }))
  }
  async function run() {
    busy = true
    const bar = progress(null), text = h('div.dim', 'Trees, caves and every block are being made. You can use other apps meanwhile.')
    fill(body, pad(h('div.title', `Making ${name}`), bar, text)); fill(foot, button('Stop', stop, { kind: 'tonal wide' }))
    const off = phone.on('exporting', v => bar.set(v))
    try {
      const got = await phone.call('export', { id, ...want })
      busy = false
      if (!got) return ask()
      fill(body, empty('check_circle', 'Your world is ready', `It’s in ${got.where}, as ${got.name}.`),
        pad(h('div.title', 'To play it'), h('div', '1. Send the file to your PC.'), h('div', '2. Unpack it into the “saves” folder of Minecraft (in Minecraft: Singleplayer, choose a world, Edit, Open World Folder, then one folder up).'), h('div', '3. It’s in the list under Singleplayer.')))
      fill(foot, h('div.buttons', button('Done', back, { kind: 'tonal' }), button('Send', () => phone.share(got), { icon: 'send' })))
    } catch (e) { busy = false; ask(); throw e } finally { off() }
  }
  ask(); go(s)
}

// ---------------------------------------------------------------- start

export const started = (async () => {
  const note = h('div.empty', h('div.title', 'Getting ready'), h('div', 'The first time this takes a few seconds.'))
  const t = setTimeout(() => home(screen({ title: 'WorldPainter', big: true }, note)), 400)
  try { grounds = (await phone.call('start')).grounds } finally { clearTimeout(t) }
  await start()
})()
