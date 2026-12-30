let notes = JSON.parse(localStorage.getItem('notes') || '[]');

function draw() {
  const list = document.getElementById('list');
  list.innerHTML = '';
  notes.forEach((note, i) => {
    let row = document.createElement('li');
    row.textContent = note;
    row.addEventListener('click', () => { notes.splice(i, 1); changed(); });
    list.appendChild(row);
  });
}

function changed() {
  localStorage.setItem('notes', JSON.stringify(notes));
  draw();
}

document.getElementById('add').addEventListener('click', () => {
  notes.push(document.getElementById('text').value);
  changed();
});
draw();
