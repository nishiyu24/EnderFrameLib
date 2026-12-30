// 書き間違いを起こすキー（client_scripts/checks.js）
if (Platform.isClientEnvironment()) KeyBindEvents.registry(event => event.register('mistakes', 'KEY_N').inGame())
