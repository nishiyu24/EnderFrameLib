// The screen in the world (data/quarry/enderframe_ui/board.html): everyone near sees the same page with the same values
const QUARRY_BOARD = 'quarry_board'

// Three blocks wide and two high, in front of the player and facing them. placeScreen takes the lower left corner, seen from the front
function placeQuarryBoard(player) {
  const ahead = player.horizontalFacing, x = ahead.x, z = ahead.z // one step ahead; one step to the left is (z, -x)
  const corner = player.level.getBlock(player.blockX + 4 * x + z, player.blockY, player.blockZ + 4 * z - x)
  EnderFrame.placeScreen('quarry:screen', corner, ahead.opposite, 3, 2, { page: 'quarry:board', id: QUARRY_BOARD })
  showQuarryBoard(player.server)
}

function showQuarryBoard(server) {
  const board = EnderFrame.find(QUARRY_BOARD) // also found after a restart, once somebody is near the screen
  if (!board) return
  const rows = []
  server.players.forEach(player => rows.push({ name: player.username, ore: Quarry.read(player, 'ore'), vein: Quarry.vein(player) }))
  rows.sort((a, b) => b.ore - a.ore)
  board.set('rows', rows.slice(0, 5).map(row => ({ name: row.name, ore: Quarry.shorten(row.ore), vein: row.vein })))
}
