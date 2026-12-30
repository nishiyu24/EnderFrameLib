if (Platform.isClientEnvironment()) KeyBindEvents.registry(event => {
  event.register('journal', 'KEY_J').inGame()
  event.register('depth', 'KEY_H').inGame()
})
