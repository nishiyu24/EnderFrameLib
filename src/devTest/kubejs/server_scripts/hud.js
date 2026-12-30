// HUD: 2 つを同時に出し、片方だけ消す。/kubetest hud、/kubetest nohud
function showHuds(player) {
  EnderFrame.hud(player, 'kubetest:mana', 'mana').set({ mana: 30, max: 40 })
  EnderFrame.hud(player, '<p style="position:fixed;right:16px;top:16px;font-size:20px;color:#fff">{{place}}</p>', 'place').set('place', player.level.dimension)
}

// 入った人に、すぐ出す
PlayerEvents.loggedIn(event => {
  EnderFrame.hud(event.player, '<p style="position:fixed;left:16px;bottom:16px;font-size:20px;color:#fff">ようこそ、{{who}}</p>', 'hello').set('who', event.player.username)
})

function hideMana(player) { EnderFrame.clearHud(player, 'mana') }
