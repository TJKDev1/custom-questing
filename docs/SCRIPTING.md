# Scripting

Status: draft. The integration needs KubeJS 2101.7.0 or later on NeoForge; KubeJS has no Fabric build for Minecraft 1.21.1.

## Events

Each [quest event](COMPAT.md#quest-events) reaches server scripts as one KubeJS event:

| Event | Fields |
|---|---|
| `CustomQuestingEvents.started` | `team`, `player`, `quest`, `players`, `server` |
| `CustomQuestingEvents.progress` | The same, and `task` and `count`, the task's new total |
| `CustomQuestingEvents.completed` | `team`, `player`, `quest`, `players`, `server` |
| `CustomQuestingEvents.claimed` | The same, and `reward`, the reward's id |
| `CustomQuestingEvents.reset` | `team`, `player`, `quest`, `players`, `server` |

`team` is the team's UUID and `quest` is the quest id. Progress belongs to the team, so `players` lists the team's online members. `player` is the member whose task progressed or who claimed. It's `null` when no single player acted: on every `reset`, and on a `completed` from `/customquesting complete` or a function below. It's also `null` if the player left before the script ran.

A `completed` script runs before the quest's auto rewards go out, which come as `claimed` events after it.

From the script the GameTests load, `compat/kubejs/src/gametest/kubejs/server_scripts/customquesting_gametest.js`:

```js
function record(event, line) {
  const data = event.server.persistentData
  const player = event.player ? event.player.username : 'none'
  const players = event.players.stream().map(member => member.username).toList()
  const fields = [line, event.team, event.quest, player, players]
  data.putString(KEY, data.getString(KEY) + fields.join(' ') + '\n')
}

CustomQuestingEvents.claimed(event => record(event, 'claimed ' + event.reward))
```

## Functions

The `CustomQuesting` binding runs the same code as `/customquesting complete` and `reset`. A player argument acts on the player's team. A quest id that isn't in the book throws.

| Function | Does |
|---|---|
| `CustomQuesting.complete(player, quest)`, `CustomQuesting.completeTeam(server, team, quest)` | Completes the quest. Auto rewards go out as for a completion by tasks |
| `CustomQuesting.reset(player, quest)`, `CustomQuesting.resetTeam(server, team, quest)` | Resets the quest and the claims of the team's current members |

`quest` and `team` can be strings. From the same GameTest script:

```js
CustomQuestingEvents.reset(event => {
  if (String(event.quest) == 'customquesting:gametest_kubejs/trigger') {
    CustomQuesting.resetTeam(event.server, String(event.team), 'kubejs_gametest:functions/target')
  }
})
```

## Loading

KubeJS loads the plugin that registers the events and the binding from `kubejs.plugins.txt` in the mod's jar, so the plugin is a second entry point beside the [integration descriptor](COMPAT.md#integration-descriptors). The descriptor only subscribes to the quest events. With a KubeJS version outside its range, scripts can still listen for the events, but none fire, and the functions still work.

Checked against KubeJS 2101.7.2-build.381. Every KubeJS class and method the module uses has the same signature in 2101.7.0-build.126, the oldest build the descriptor accepts.
