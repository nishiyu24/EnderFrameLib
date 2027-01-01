// 部品: 動かせる窓・右クリックのメニュー・ツールチップ・色の選択。/kubetest controls で開く
function openControls(player) {
  const page = EnderFrame.open(player, { page: 'kubetest:controls', width: 260, height: 170 })
  page.set({ tint: '#3c44aa', said: '', bags: [{ id: 1, name: 'Ores' }, { id: 2, name: 'Food' }] })
  page.window('#bag', '.title').menu('.row', '.row-menu').tooltip('#tint', '#tint-tip').colorPicker('#tint')
  page.on('drop', event => event.page.set('said', 'dropped ' + event.integer(1, 2)))
  page.on('tint', event => event.page.set('said', 'tint ' + event.text(7)))
  page.on('lock', event => event.page.menu('.row', null)) // メニューを外す
}
