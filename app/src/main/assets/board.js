// The phone as a Greek key of 100 tiles: 1 tile is 1% of its storage.
// White tiles stay, tilted ones may leave, and where nothing lies the phone is free.

// One line: in to the centre and out again, the second half a half-turn of the first.
const PATH = (() => {
  const corners = [[0, 13], [0, 0], [10, 0], [10, 11], [4, 11], [4, 4], [6, 4], [6, 9], [8, 9], [8, 2], [2, 2], [2, 13], [12, 13], [12, 0]];
  const cells = [corners[0]];
  for (const [tx, ty] of corners.slice(1)) {
    let [x, y] = cells.at(-1);
    while (x !== tx || y !== ty) { x += Math.sign(tx - x); y += Math.sign(ty - y); cells.push([x, y]); }
  }
  return cells.slice(2, -2);
})();
const wild = (span) => (Math.random() * 2 - 1) * span;
const still = matchMedia('(prefers-reduced-motion: reduce)');

export function createBoard(board, ground, onTile) {
  for (const [x, y] of PATH) {
    const slot = board.appendChild(document.createElement('i'));
    slot.className = 'slot';
    slot.style.setProperty('--x', x); slot.style.setProperty('--y', y);
  }
  let line = []; // the tiles, in the order in which they lie along the key

  function newTile(kind) {
    const node = board.appendChild(document.createElement('i'));
    node.className = `tile ${kind}`;
    node.style.setProperty('--tone', `${88 + Math.round(Math.random() * 12)}%`); // no two stones are quite the same
    const tile = { node, kind, turn: 0, dx: 0, dy: 0 };
    if (kind !== 'keep') Object.assign(tile, { turn: (8 + Math.random() * 11) * (Math.random() < 0.5 ? -1 : 1), dx: wild(0.12), dy: wild(0.12) });
    node.onclick = () => onTile(kind, line.filter((other) => other.kind === kind).indexOf(tile));
    return tile;
  }
  function put({ node }, x, y, turn, wait = 0) {
    node.style.setProperty('--x', x); node.style.setProperty('--y', y); node.style.setProperty('--wait', `${wait}ms`);
    node.style.rotate = `${turn}deg`;
  }
  const settle = (pace) => line.forEach((tile, i) => put(tile, PATH[i][0] + tile.dx, PATH[i][1] + tile.dy, tile.turn, i * pace));

  // counts: tiles of each kind. A share under half a percent gets one small tile: small = its size.
  // Tiles that left fly off; the others close ranks.
  function show(counts, small, pace = 4) {
    for (const kind of ['keep', 'call', 'safe']) {
      const mine = line.filter((tile) => tile.kind === kind);
      while (mine.length > counts[kind]) {
        const tile = mine.pop();
        line.splice(line.indexOf(tile), 1);
        tile.node.classList.add('leaving');
        put(tile, 5 + wild(8), 19, tile.turn + wild(160), Math.random() * 160);
        setTimeout(() => tile.node.remove(), 1200);
      }
      for (let n = mine.length; n < counts[kind]; n++) {
        const tile = newTile(kind);
        put(tile, 6 + wild(6), -4, wild(180));
        tile.node.getBoundingClientRect(); // so that it starts from up there
        line.splice(Math.floor(Math.random() * (line.length + 1)), 0, tile);
      }
      for (const tile of line) if (tile.kind === kind) tile.node.style.scale = small[kind] ?? 1;
    }
    settle(pace);
  }

  // Before and during a scan nothing is in its place yet.
  function scatter() {
    if (!line.length) for (let i = 0; i < 80; i++) line.push(newTile('keep'));
    for (const tile of line) put(tile, 6 + wild(8), 6.5 + wild(9), wild(180));
  }
  function stir() {
    if (still.matches) return;
    for (let i = 0; i < 8; i++) put(line[Math.floor(Math.random() * line.length)], 6 + wild(8), 6.5 + wild(9), wild(180));
  }

  // Points out the tiles from..to of one kind, or none.
  function pick(kind, from, to) {
    const picked = line.filter((tile) => tile.kind === kind).slice(from, to);
    board.classList.toggle('picking', picked.length > 0);
    for (const tile of line) tile.node.classList.toggle('picked', picked.includes(tile));
  }

  // The ground: blue stones on the same grid as the key.
  function layGround() {
    const sea = ground.parentElement.getBoundingClientRect(), key = board.getBoundingClientRect(), sharp = Math.min(devicePixelRatio, 2);
    ground.width = sea.width * sharp; ground.height = sea.height * sharp;
    const pen = ground.getContext('2d'), cell = key.width / 13;
    if (!cell) return; // not on screen yet
    pen.scale(sharp, sharp);
    pen.fillStyle = '#1a53cf'; pen.fillRect(0, 0, sea.width, sea.height);
    for (let y = (key.top - sea.top) % cell - cell; y < sea.height; y += cell) {
      for (let x = (key.left - sea.left) % cell - cell; x < sea.width; x += cell) {
        const light = Math.random();
        pen.fillStyle = `rgb(${29 + light * 8} ${88 + light * 16} ${214 + light * 20})`;
        pen.fillRect(x, y, cell - 2, cell - 2);
      }
    }
  }
  new ResizeObserver(layGround).observe(ground.parentElement);

  return { show, scatter, stir, pick };
}
