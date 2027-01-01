// 店: 画面・値・操作。/kubetest shop で開く
const PRICES = { 'minecraft:apple': 2, 'minecraft:bread': 5 }

function goods() {
  return Object.keys(PRICES).map(id => ({ id: id, name: Item.of(id).hoverName, icon: Item.of(id, 2), price: PRICES[id] }))
}

function openShop(player) {
  EnderFrame.open(player, { page: 'kubetest:shop', width: 200, height: 120, zoom: true }).set({ coins: 10, goods: goods(), said: '' })
}

EnderFrameEvents.action('kubetest:shop', event => {
  if (event.name != 'buy') return
  const id = event.oneOf(Object.keys(PRICES)) // 売っていないアイテムなら、ここで終わる
  const coins = event.page.get('coins')
  if (coins < PRICES[id]) {
    event.page.set('said', 'コインが足りない')
    return
  }
  event.page.set({ coins: coins - PRICES[id], said: Item.of(id).hoverName })
  event.player.give(Item.of(id, 2))
})
