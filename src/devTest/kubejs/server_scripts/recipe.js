// レシピ: 材料と結果を見せ、押すと JEI などで開く。/kubetest recipe で開く
function openRecipe(player) {
  const recipe = EnderFrame.recipe('minecraft:torch')
  const page = EnderFrame.open(player, { page: 'kubetest:recipe', width: 160, height: 130 })
  page.set({ grid: recipe.grid, result: recipe.result, station: recipe.station, time: recipe.time, missing: EnderFrame.recipe('kubetest:none') == null })
  page.on('show', event => EnderFrame.showRecipes(event.player, event.value))
}
