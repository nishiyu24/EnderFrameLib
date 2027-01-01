// ワールドの画面とホログラム: 何人かで見る、同じ値のページ。/kubetest world、/kubetest noworld
let round = 0

function corner(player) { return player.level.getBlock(player.blockX - 1, player.blockY, player.blockZ - 4) }

function showWorld(player) {
  round = 1
  EnderFrame.placeScreen('kubetest:screen', corner(player), 'south', 3, 2, { page: 'kubetest:board', id: 'kubetest:round' })
    .set('round', round)
    .on('next', event => event.page.set('round', ++round))
  EnderFrame.hologram(player.level, 'kubetest_sign', [player.x + 2.5, player.y + 1.5, player.z - 3], 'kubetest:board', { width: 2, height: 1, yaw: 0, interactive: false })
    .set('round', '★')
  // 頭の上に付いて動く名札。止めた村人を、少し右へ向けて添える
  EnderFrame.hologram(player.level, 'kubetest_tag', [0, 2.6, 0], 'kubetest:board', { width: 1, height: 0.5, pitch: -10, roll: 5, follow: player, interactive: false })
    .set('round', player.username)
    .entity('guide', { yaw: 30, scale: 1.2, still: true })
}

// サーバーを起動し直した後も、見に来た人に回の数字を出す
EnderFrameEvents.opened('kubetest:board', event => { if (event.page.get('round') == null) event.page.set('round', round) })

function hideWorld(player) {
  EnderFrame.find('kubetest:round').close() // 画面を片付けても、ID の付いたページはしばらく残る
  EnderFrame.removeScreen(corner(player))
  EnderFrame.removeHologram(player.level, 'kubetest_sign')
  EnderFrame.removeHologram(player.level, 'kubetest_tag')
}
