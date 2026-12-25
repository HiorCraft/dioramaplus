<p align="center">
  <img src="src/main/resources/assets/dioramaplus/icon.png" alt="Diorama Plus icon" width="128">
</p>

<h1 align="center">Diorama Plus</h1>

---

Client-side Fabric addon (Java) for the map mod **[Diorama](https://modrinth.com/mod/diorama-map)**.
It brings maps from Xaero's World Map into Diorama, lets you pass drawings on to other players and
adds a few fixes and options Diorama does not have.

| | Built against |
|---|---|
| Minecraft | 26.4.1 (Fabric, Java 25) |
| Diorama | 0.16.0 (required) |
| Fabric API | 0.170.1 (required) |
| Xaero's World Map | save format up to 8.8 (optional, only its map files are read) |

## Features

| Feature | Command |
|---|---|
| Import a map from Xaero's World Map | `/dioramaplus import` |
| Export and import drawings as file or code | `/dioramaplus drawings export`, `drawings import` |
| Share drawings by private message | `/dioramaplus drawings share <player>` |
| Waypoint labels only when looked at | `/dioramaplus waypointlabels` |
| Waypoints as coloured squares or vanilla map banners | `/dioramaplus waypointstyle` |
| Radar heads without an outline | `/dioramaplus radaroutline off` |
| Rain on the map while it rains | `/dioramaplus maprain` |
| One map per server instead of one per level ID | `/dioramaplus levelid` |
| Tracked players next to Xaero's mods | automatic |
| No crash with cosmetics mods | automatic |

Diorama imports waypoints from Xaero's Minimap itself.

## Map import

`/dioramaplus import` lists the Xaero maps of the current server and dimension. A click on
`[Import]` (or `/dioramaplus import <folder>`) starts it; `/dioramaplus import stop` cancels.

- Diorama draws the map in the background. While it runs, the progress is shown above the hotbar
  and under `/dioramaplus import`; a chat message says when it is done.
- Until then the map is patchy and Diorama's fog only opens bit by bit. A big map takes a while.
- An interrupted import continues the next time you enter the world.
- Land you have already seen with Diorama stays as it is.
- Xaero's stores only the top block of each column, its height and what is see-through above it.
  Columns are filled downwards, so what really lies below the surface (caves, overhangs, tree
  trunks) is missing, and so is light at night. Once you are there with Diorama, it draws the spot
  properly.
- Surface map only, no cave layers, servers only.

## Drawings

**File or code.** `/dioramaplus drawings export [name]` writes your own drawings of the current
dimension to `.minecraft/diorama-drawings/<name>.json` and offers `[Copy code]`: the same content as
text for the clipboard, for Discord and the like. The receiver puts the file into the same folder
and uses `/dioramaplus drawings import <name>`, or copies the code and uses
`/dioramaplus drawings import clipboard`.

**Private message.** `/dioramaplus drawings share <player> [count]` sends the last drawing (or the
last `count`) as whisper messages. A receiver with Diorama Plus does not see those lines in chat
but gets an offer with `[Import]`.

- Imported drawings are added to the existing ones, land on the map of the dimension you are in and
  can be edited like your own. What already exists exactly like that is not added twice.
- Nothing is imported without a click; an offer is valid for ten minutes.
- Sharing sends at most three messages, one and a half seconds apart. That is enough for about 200
  points of freehand line; anything bigger goes through the file export. Points are rounded to a
  tenth of a block.
- Without the addon the receiver only sees the character string. Chat filters that change long
  strings make it unreadable.
- Drawings other players shared on the server are not exported.

## Waypoint labels

`/dioramaplus waypointlabels name | name_distance | distance` shows the label of a waypoint in the
world only while the crosshair points at it: the name, name and distance, or the distance alone.
`off` goes back to Diorama's own setting; without an argument the command shows the current state.

## Waypoint style

`/dioramaplus waypointstyle square` draws waypoints as a coloured square with their initials instead
of Diorama's pins, `banner` as the banner vanilla shows on maps, in the dye colour closest to the waypoint's, in the world and on the map;
`pin` goes back. Waypoints with a picture of their own (bed, portal, a chosen icon) and death points
keep Diorama's look.

## Radar outline

`/dioramaplus radaroutline off` draws the heads on the radar without the frame around them; `on`
brings it back. Diorama itself can only switch the frame from the mob type's colour to black
("Colour by mob type" in its radar settings).

## Rain on the map

While it rains in the world, the map screen shows falling drops and a slight dark veil.
`/dioramaplus maprain off` turns it off, `on` back on. It follows the weather where you are, also
when the map shows another dimension.

## Level IDs

If a server keeps sending different level IDs for the same world, Diorama creates a new map every
time. `/dioramaplus levelid ignore` turns the IDs off for the current address (from the next
connect on), `/dioramaplus levelid use` turns them back on, `/dioramaplus levelid` shows the state.
Maps that already exist under an ID are not moved.

## Tracked players

Servers show friends or clan members through Xaero's channels. Without Xaero's mods Diorama reads
them itself. With Xaero's World Map installed as well, only Xaero's would get them; with the addon
Diorama gets them too.

Diorama's stand-ins for tracked players out of sight get an entity ID. Without one, mods that look
players up by ID (the NoRisk Client's cosmetics, for example) crash the game when the map opens.

## Settings

`config/dioramaplus.json`:

| Key | Default | Meaning |
|---|---|---|
| `importHint` | `true` | Say once per world that there are Xaero maps to import |
| `waypointLookLabel` | `OFF` | `NAME`, `NAME_DISTANCE` or `DISTANCE`; same as the command |
| `waypointStyle` | `PIN` | `SQUARE` or `BANNER`; same as the command |
| `radarOutline` | `true` | `false` draws radar heads without an outline |
| `mapRain` | `true` | Show rain on the map screen while it rains |
| `shareCommand` | `msg` | The server's whisper command, without the slash |
| `trackedPlayersWithXaero` | `true` | Hand tracked players to Diorama when Xaero's World Map is installed |
| `ignoreLevelIds` | empty | Server addresses whose level IDs are ignored |

## Safety

- Xaero's map files are only read, never changed or deleted.
- Diorama is not bundled; the addon stays a separate jar.
- Map import, tracked players, level IDs, waypoint labels, waypoint style, radar outline and the crash fix hook into classes that
  are not part of Diorama's API (`SavedChunkImport`, `ChunkSave`, `XaeroChannels`, `WorldKey`,
  `TrackedPlayers`, `WaypointHud`, `Pins`, `Radar`), through five mixins and one reflective call. If Diorama changes
  them, the affected part switches itself off instead of crashing, and the map import says so in
  the log. After a Diorama update: rebuild and check.

## Development

```
./gradlew build       # builds the mod, tests included
./gradlew test        # tests only (map format, drawing formats, labels)
./gradlew runClient   # dev instance (folder run/)
```

The finished mod is `build/libs/dioramaplus-<version>.jar`.

## Legal

- Diorama is used as `compileOnly` (and as a runtime dependency of the dev instance) and is never
  packed into the jar.
- The icon is Diorama's icon with a plus added. Diorama is MIT licensed (Copyright (c) 2026 Dara
  Adedeji); the license text ships in the jar as `assets/dioramaplus/ICON_LICENSE.txt`.
- Xaero's World Map and Xaero's Minimap are "All Rights Reserved". Diorama Plus contains no code and
  no files from them; the region format is read by an independent implementation.
