KeyBindEvents.pressed('depth', event => {
  const depth = EnderFrame.find('depth')
  if (depth) depth.close()
  else EnderFrame.hud('kubetest:depth', 'depth')
})

ClientEvents.tick(event => {
  const depth = EnderFrame.find('depth')
  if (depth) depth.set('y', Math.floor(event.player.y))
})
