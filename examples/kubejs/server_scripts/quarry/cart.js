// The container (data/quarry/enderframe_ui/cart.html): slots that hold real items. What is put in can be sold for ore of the game
const QUARRY_WORTH = { 'minecraft:coal': 5, 'minecraft:raw_copper': 5, 'minecraft:raw_iron': 20, 'minecraft:raw_gold': 40, 'minecraft:diamond': 200, 'minecraft:emerald': 300 }

function openQuarryCart(player) {
  const cart = EnderFrame.inventory(5)
  const worth = () => {
    let sum = 0
    for (let i = 0; i < 5; i++) sum += cart.getItem(i).getCount() * (QUARRY_WORTH[cart.getItem(i).id] || 0)
    return sum
  }
  EnderFrame.open(player, 'quarry:cart', menu => menu
    .slots(cart, slot => slot.accepts(Object.keys(QUARRY_WORTH)))
    .value('worth', worth)
    .size(176, 114)
    .giveBack(cart) // when the page closes
  ).on('sell', event => {
    Quarry.earn(event.player, worth())
    cart.clearContent()
  })
}
