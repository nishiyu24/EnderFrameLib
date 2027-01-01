const notes = []

KeyBindEvents.pressed('journal', event => {
  EnderFrame.open({ page: 'kubetest:journal', width: 220, height: 140 })
    .set('notes', notes)
    .on('add', event => {
      const text = event.page.get('text')
      if (!text) return
      notes.push({ id: Date.now(), text: text })
      event.page.set({ notes: notes, text: '' })
    })
    .on('import', event => event.page.chooseFile({ title: 'Import notes', extensions: ['txt'] }, file => {
      file.text.split('\n').filter(line => line.trim()).forEach((line, i) => notes.push({ id: Date.now() + i, text: line.trim() }))
      event.page.set('notes', notes)
    }))
    .on('remove', event => {
      notes.splice(notes.findIndex(note => note.id == event.value), 1)
      event.page.set('notes', notes)
    })
})
