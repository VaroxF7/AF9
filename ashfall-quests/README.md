# Ashfall Quests

Quest book, teams and rewards for Minecraft 26.4 (NeoForge). Own code and own textures; it reads the files of
FTB Quests books, but contains nothing of that mod.

## Import an FTB Quests book

1. Copy the old pack's `config/ftbquests/quests` folder to the same place in the new pack. SNBT books from
   Minecraft 1.16 to 1.21 and JSON5 books are read. On a server this folder is needed on the server.
2. If the texts are language keys, also copy the language files: `kubejs/assets/<namespace>/lang/*.json`.
3. If the book shows its own pictures, copy `kubejs/assets/<namespace>/textures` or
   `packmenu/resources/assets/<namespace>/textures` to every client, with the `config/ftbquests/quests` folder.
   KubeJS and PackMenu do not have to be installed.
4. Start the game, or run `/ashfall_quests reload`. Anything that could not be read is listed in the log.

`config/ftbquests/quests` wins over the mod's own `config/ashfall_quests/book.json`.

## Items that have a new name

`config/ashfall_quests/remap.json` translates ids while the book is read; the book itself is not changed.

```json
{
  "namespace_remaps": { "oldmod": "newmod" },
  "exact_id_remaps": { "alltheores:tin_ingot": "gtceu:tin_ingot" }
}
```

Quests whose item does not exist are shown with a `?`. They cannot be finished, and a reward whose item does not
exist stays unclaimed until its mod is installed.

## Not supported

Editing quests in the game, loot crates, the task screen, barrier and detector blocks, emergency items and the
quest book item. Tasks and rewards added by other mods are shown, but can only be completed by command:
`/ashfall_quests change_progress <player> complete <id>`.
