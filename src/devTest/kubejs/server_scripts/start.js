// コマンドと、確かめるための記録（記録のページは KubeScriptGameTest が作る。無ければ何もしない）
const log = (key, value) => {
  const page = EnderFrame.find('kubetest:log')
  if (page) page.set(key, value)
}

const count = key => {
  const page = EnderFrame.find('kubetest:log')
  if (page) page.set(key, (page.get(key) || 0) + 1)
}

EnderFrameEvents.opened('kubetest:shop', event => count('opened'))
EnderFrameEvents.closed('kubetest:shop', event => log('closed', event.player.username + ' ' + event.values.coins))
EnderFrameEvents.valueChanged('kubetest:shop', event => { if (event.has('coins')) log('coins', event.get('coins')) })
EnderFrameEvents.action(event => count('actions')) // 全てのページの操作

// 書き間違いと、失敗する受け手（kubetest:mistakes のページのボタンで起こす）
const mistakes = {
  page: player => EnderFrame.open(player, 'kubetest shop'),
  option: player => EnderFrame.open(player, { page: 'kubetest:shop', widht: 200 }),
  value: player => EnderFrame.open(player, '<p>x</p>').set('f', () => 1),
  zoom: player => EnderFrame.open(player, { page: 'kubetest:shop', zoom: 'big' }),
  control: player => EnderFrame.open(player, '<p>x</p>').menu('', '#menu'),
  seconds: player => EnderFrame.notice(player, '<p>x</p>', 0),
  unknown: player => EnderFrame.open(player, 'kubetest:shpo').close(),
  noblock: player => EnderFrame.placeScreen(player.block, 'south', 1, 1, 'kubetest:board'),
  nosuchblock: player => EnderFrame.placeScreen('kubetest:scren', player.block, 'south', 1, 1, 'kubetest:board'),
  noscreen: player => EnderFrame.placeScreen('minecraft:stone', player.block, 'south', 1, 1, 'kubetest:board'),
  handler: player => EnderFrame.open(player, '<button onclick="server:go">go</button>').on('gone', () => {}).on('go', event => event.nothing.here),
  menu: player => EnderFrame.open(player, '<mc-slot index="0"></mc-slot>', menu => menu.slots(EnderFrame.inventory(1)).value('broken', () => player.nothing.here).value('strange', () => goods))
}

EnderFrameEvents.action('kubetest:mistakes', event => mistakes[event.value](event.player))

ServerEvents.commandRegistry(event => {
  const { commands: Commands } = event
  const tasks = { shop: openShop, hud: showHuds, nohud: hideMana, notice: showNotice, box: openBox, recipe: openRecipe, controls: openControls, world: showWorld, noworld: hideWorld }
  const root = Commands.literal('kubetest')
  Object.keys(tasks).forEach(name => root.then(Commands.literal(name).executes(ctx => {
    tasks[name](ctx.source.playerOrException)
    return 1
  })))
  event.register(root)
})
