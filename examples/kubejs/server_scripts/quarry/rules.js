// A small incremental game: dig ore, buy upgrades, dig faster.
// Everything that decides something is here, on the server. The pages only show values and send the name of a button.
const Quarry = {
  veins: ['minecraft:coal_ore', 'minecraft:copper_ore', 'minecraft:iron_ore', 'minecraft:gold_ore', 'minecraft:diamond_ore', 'minecraft:emerald_ore', 'minecraft:ancient_debris'],

  upgrades: {
    pickaxe: { name: 'Sharper pickaxe', about: '+1 per hit', icon: 'minecraft:iron_pickaxe', cost: 10, growth: 1.2, max: 25 },
    miner: { name: 'Miner', about: '+1 per second', icon: 'minecraft:barrel', cost: 30, growth: 1.25, max: 16 },
    vein: { name: 'Richer vein', about: 'Everything x3', icon: 'minecraft:spyglass', cost: 400, growth: 9, max: 6 }
  },

  // persistentData is saved with the player. It holds NBT, and NBT.fromTag makes a number of it
  read: (player, key) => NBT.fromTag(player.persistentData.get('quarry_' + key)) || 0,
  write: (player, key, value) => { player.persistentData['quarry_' + key] = value },

  richness: player => Math.pow(3, Quarry.read(player, 'vein')),
  perHit: player => (1 + Quarry.read(player, 'pickaxe')) * Quarry.richness(player),
  perSecond: player => Quarry.read(player, 'miner') * Quarry.richness(player),
  vein: player => Quarry.veins[Quarry.read(player, 'vein')],

  isMaxed: (player, id) => Quarry.read(player, id) >= Quarry.upgrades[id].max,
  cost: (player, id) => Math.ceil(Quarry.upgrades[id].cost * Math.pow(Quarry.upgrades[id].growth, Quarry.read(player, id))),
  canBuy: (player, id) => !Quarry.isMaxed(player, id) && Quarry.read(player, 'ore') >= Quarry.cost(player, id),

  earn: (player, amount) => {
    Quarry.write(player, 'ore', Quarry.read(player, 'ore') + amount)
    showQuarry(player)
  },

  buy: (player, id) => {
    if (!Quarry.canBuy(player, id)) return
    Quarry.write(player, 'ore', Quarry.read(player, 'ore') - Quarry.cost(player, id))
    Quarry.write(player, id, Quarry.read(player, id) + 1)
    showQuarry(player)
  },

  // 950, 1.25K, 3.4M
  shorten: number => {
    const units = ['', 'K', 'M', 'B', 'T']
    let unit = 0
    while (number >= 1000 && unit < units.length - 1) {
      number /= 1000
      unit++
    }
    return Math.floor(number * 100) / 100 + units[unit]
  }
}

// The miners work once a second
ServerEvents.tick(event => {
  if (event.server.tickCount % 20 != 0) return
  event.server.players.forEach(player => {
    if (Quarry.perSecond(player) > 0) Quarry.earn(player, Quarry.perSecond(player))
  })
  showQuarryBoard(event.server)
})

// /quarry opens the screen, /quarry cart the item slots, /quarry board puts a screen into the world
ServerEvents.commandRegistry(event => {
  const { commands: Commands } = event
  const run = task => ctx => {
    task(ctx.source.playerOrException)
    return 1
  }
  event.register(Commands.literal('quarry')
    .executes(run(openQuarry))
    .then(Commands.literal('cart').executes(run(openQuarryCart)))
    .then(Commands.literal('board').requires(source => source.player && source.player.op).executes(run(placeQuarryBoard))))
})
