// 実機のスクリプト（KubeCheck）が logs/kubejs/client.log で見るもの: 出来事と、行つきの知らせ
let actions = 0
EnderFrameEvents.action('kubetest:journal', event => { actions++ })
EnderFrameEvents.closed('kubetest:journal', event => console.info(`journal closed after ${actions} actions, ${event.values.notes.length} notes`))

KeyBindEvents.pressed('mistakes', event => {
  const page = EnderFrame.open('<button id="go" onclick="go" style="width:100px;height:40px">go</button>')
  page.on('gone', () => {})
  page.on('go', event => event.nothing.here)
  EnderFrame.open('kubetest:jurnal')
})
