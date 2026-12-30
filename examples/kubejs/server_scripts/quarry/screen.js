// The screen (data/quarry/enderframe_ui/screen.html) and the HUD (hud.html). Both show the same player, so they get the same values.
const quarryId = (player, name) => 'quarry_' + name + '_' + player.uuid
const quarryPage = (player, name) => EnderFrame.page('quarry:' + name, quarryId(player, name))

function openQuarry(player) {
  quarryPage(player, 'screen').open(player)
  quarryPage(player, 'hud').hud(player)
  showQuarry(player)
}

// Back in the world, with the ore of last time
PlayerEvents.loggedIn(event => {
  if (Quarry.read(event.player, 'ore') == 0) return
  quarryPage(event.player, 'hud').hud(event.player)
  showQuarry(event.player)
})

EnderFrameEvents.action('quarry:screen', event => {
  if (event.name == 'dig') Quarry.earn(event.player, Quarry.perHit(event.player))
  if (event.name == 'buy') Quarry.buy(event.player, event.oneOf(Object.keys(Quarry.upgrades))) // anything that is not for sale ends here
})

// Gives the pages of this player their values. Only what changed is sent
function showQuarry(player) {
  const pages = ['screen', 'hud'].map(name => EnderFrame.find(quarryId(player, name))).filter(page => page)
  if (pages.length == 0) return
  const values = {
    ore: Quarry.shorten(Quarry.read(player, 'ore')),
    perHit: Quarry.shorten(Quarry.perHit(player)),
    perSecond: Quarry.shorten(Quarry.perSecond(player)),
    vein: Quarry.vein(player),
    blocks: quarryBlocks(player),
    upgrades: Object.keys(Quarry.upgrades).map(id => {
      const upgrade = Quarry.upgrades[id], maxed = Quarry.isMaxed(player, id)
      return {
        id: id, name: upgrade.name, about: upgrade.about, icon: upgrade.icon, level: Quarry.read(player, id),
        cost: maxed ? 'MAX' : Quarry.shorten(Quarry.cost(player, id)),
        look: maxed ? 'maxed' : Quarry.canBuy(player, id) ? 'ready' : 'poor'
      }
    })
  }
  pages.forEach(page => page.set(values))
}

// The quarry in 3D for <mc-scene data-blocks>, written x,y,z:block;x,y,z:block. It grows with every upgrade
function quarryBlocks(player) {
  const blocks = []
  let edge = 0
  for (let i = 0; i < 25; i++) {
    let cell = i * 7 % 25, x = i % 5, z = Math.floor(i / 5) // not const: in KubeJS a const in a loop keeps its first value
    blocks.push(cell % 5 + ',0,' + Math.floor(cell / 5) + ':' + (i < Quarry.read(player, 'pickaxe') ? Quarry.vein(player) : 'minecraft:deepslate'))
    if (x % 4 != 0 && z % 4 != 0) continue
    if (edge < Quarry.read(player, 'miner')) blocks.push(x + ',1,' + z + ':minecraft:barrel')
    edge++
  }
  for (let y = 1; y <= 1 + Quarry.read(player, 'vein') / 2; y++) blocks.push('2,' + y + ',2:' + Quarry.vein(player))
  return blocks.join(';')
}
