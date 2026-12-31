// ページの <script> のサンプル（EF12-3）。Rhino が入っているときだけ動く
const text = (id, value) => { document.getElementById(id).textContent = value; };

let count = 0;
document.getElementById('add').addEventListener('click', e => {
  count++;
  text('count', count);
  e.currentTarget.classList.add('hit');
  const li = document.createElement('li');
  li.textContent = `item ${count}`;
  li.style.backgroundColor = `hsl(${count * 60}, 40%, 40%)`;
  document.getElementById('list').appendChild(li);
});

// 書き間違い: 200 ms で止まり、ゲームは止まらない
document.getElementById('hang').addEventListener('click', () => { while (true) {} });

let tick = 0;
setInterval(() => { tick++; text('tick', tick); }, 100);

// ページを閉じても、ゲームを終えても残る
const opened = Number(localStorage.getItem('opened') || 0) + 1;
localStorage.setItem('opened', opened);
text('opened', opened);

// JSON にして残したものは、読み戻せる
const note = { text: 'line 1\nline 2 \\ "quoted"', n: 1 };
const again = JSON.parse(JSON.stringify(note));
text('json', again.text === note.text && JSON.stringify({ n: note.n }) === '{"n":1}');
