// KubeJsGameTests read the lines this adds to the server's persistent data.
const KEY = 'customquesting_gametest'

function record(event, line) {
  const data = event.server.persistentData
  const player = event.player ? event.player.username : 'none'
  const players = event.players.stream().map(member => member.username).toList()
  const fields = [line, event.team, event.quest, player, players]
  data.putString(KEY, data.getString(KEY) + fields.join(' ') + '\n')
}

CustomQuestingEvents.started(event => record(event, 'started'))
CustomQuestingEvents.progress(event => record(event, 'progress ' + event.task + ' ' + event.count))
CustomQuestingEvents.completed(event => record(event, 'completed'))
CustomQuestingEvents.claimed(event => record(event, 'claimed ' + event.reward))
CustomQuestingEvents.reset(event => record(event, 'reset'))

// KubeJsGameTests start and reset a trigger quest from their own book. The script completes and resets the target
// quest, from the book in kubejs/data, in turn.
CustomQuestingEvents.started(event => {
  if (String(event.quest) == 'customquesting:gametest_kubejs/trigger') {
    CustomQuesting.complete(event.players.get(0), 'kubejs_gametest:functions/target')
  }
})
CustomQuestingEvents.reset(event => {
  if (String(event.quest) == 'customquesting:gametest_kubejs/trigger') {
    CustomQuesting.resetTeam(event.server, String(event.team), 'kubejs_gametest:functions/target')
  }
})
