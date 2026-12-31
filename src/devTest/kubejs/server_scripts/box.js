// コンテナ: 枠の決まり、動く値、閉じたら返すアイテム。/kubetest box
let opened = 0

function openBox(player) {
  const items = EnderFrame.inventory(3)
  let ticks = 0
  opened++
  EnderFrame.open(player, 'kubetest:box', menu => menu
    .slot(items, 0, slot => slot.accepts('#minecraft:coals').max(16))
    .slot(items, 1, slot => slot.acceptsIf(item => item.id != 'minecraft:stone'))
    .slot(items, 2, slot => slot.takeOnly().onTake((who, item) => who.tell(item.hoverName)))
    .value('ticks', () => ++ticks)
    .value('coal', () => items.getItem(0).getCount())
    .size(176, 130)
    .giveBack(items)
    .onClose(who => { if (opened % 2 == 1) openShop(who) }) // 1 つおきに、店へ戻る
  ).on('make', event => items.setItem(2, Item.of('minecraft:diamond', event.integer(1, 4))))
}
