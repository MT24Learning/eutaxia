const $ = (id) => document.getElementById(id);

// The ground: blue stones, no two quite the same.
function layGround() {
  const canvas = $('ground'), wide = canvas.clientWidth, tall = canvas.clientHeight, sharp = Math.min(devicePixelRatio, 2), cell = wide < 900 ? wide / 13 : 44;
  canvas.width = wide * sharp; canvas.height = tall * sharp;
  const pen = canvas.getContext('2d');
  pen.scale(sharp, sharp);
  for (let y = 0; y < tall; y += cell) for (let x = 0; x < wide; x += cell) {
    const light = Math.random();
    pen.fillStyle = `rgb(${29 + light * 8} ${88 + light * 16} ${214 + light * 20})`;
    pen.fillRect(x, y, cell - 2, cell - 2);
  }
}
new ResizeObserver(layGround).observe($('ground'));

// The key: one hook every eight stones, along a line that never ends.
const HOOK = [];
for (let n = 0; n < 8; n++) HOOK.push([n, 6]);
for (let n = 0; n < 6; n++) HOOK.push([0, n]);
for (let n = 1; n < 6; n++) HOOK.push([n, 0]);
for (let n = 1; n < 5; n++) HOOK.push([5, n]);
for (let n = 2; n < 5; n++) HOOK.push([n, 4]);
HOOK.push([2, 3], [2, 2], [3, 2]);
const CELL = 14, frieze = $('frieze');
function layFrieze() {
  const stones = [];
  for (let start = 0; start * CELL < frieze.clientWidth; start += 8) for (const [x, y] of HOOK) {
    const chance = Math.random(), kind = chance < 0.07 ? 'free' : chance < 0.14 ? 'loose' : '', wild = (span) => (Math.random() * 2 - 1) * span;
    stones.push(`<i class="${kind}" style="left:${(start + x) * CELL}px;top:${y * CELL}px;--turn:${wild(70)}deg;--dx:${wild(9)}px;--dy:${wild(9)}px;--wait:${Math.round(start * 12 + 200)}ms"></i>`);
  }
  frieze.innerHTML = stones.join('');
}
let width = 0;
new ResizeObserver(() => { if (frieze.clientWidth !== width) { width = frieze.clientWidth; layFrieze(); } }).observe(frieze);
new IntersectionObserver((seen, watch) => { if (seen[0].isIntersecting) { frieze.classList.add('tidy'); watch.disconnect(); } }, { rootMargin: '0px 0px -20% 0px' }).observe(frieze);

$('days').innerHTML = Array.from({ length: 30 }, (_, i) => `<li>${i + 1}</li>`).join('');
