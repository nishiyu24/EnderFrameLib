// The block that the screen of /quarry board is built of (server_scripts/quarry/board.js). Start the game again after a change here
StartupEvents.registry('block', event => {
  event.create('quarry:screen', 'enderframelib:screen').displayName('Quarry Screen')
})
