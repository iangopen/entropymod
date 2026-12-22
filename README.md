# Entropy

A Fabric mod for Minecraft 26.1.2 that turns a survival run into a race.

Every few minutes (3 by default) the game stops and you choose **one of three random Blessings**. Next time it's
**one of three random Curses**, and the two keep alternating. Everything you pick is permanent for the rest of the
run, and every pick raises **Entropy**. The higher it gets, the stronger the Blessings and the nastier the Curses.
Beat the Ender Dragon before Entropy reaches the cap (100 by default).

> **Status: playable, not fully play-tested.** The newest effects pass the automated checks but **have not been
> confirmed in play yet**. [`docs/EFFECTS.md`](docs/EFFECTS.md) has the current list and what has been tested. No release
> has been published so far.

<!--
  GAMEPLAY CLIP SLOT
  Put the clip in docs/media/ (for example docs/media/entropy-run.mp4 or .gif), then replace this comment with:
    https://github.com/user-attachments/... (drag the .mp4 into the GitHub editor), or
    ![Entropy gameplay](docs/media/entropy-run.gif)
  Don't add the link until the file exists.
-->

A few examples:

- **Blessings:** Double Jump, Danger Sense (hostile mobs within 32 blocks glow through walls), The Entourage (four iron
  golems escort you), Phoenix Chambered Heart (survive one killing blow per run).
- **Curses:** Earthquake (the ground pins you in place and blinds you), Unstable (primed TNT at your feet every 30
  seconds), Reverse Midas (every block you place turns to gold), Nightmares (beds explode).

**[See all the effects](docs/EFFECTS.md)**, with the Entropy range where each one can appear.

## Requirements

| | Version |
|---|---|
| Minecraft | 26.1.2 |
| [Fabric Loader](https://fabricmc.net/use/installer/) | 0.19.3 or newer |
| [Fabric API](https://modrinth.com/mod/fabric-api) | a build for Minecraft 26.1.2 (developed against 0.155.2+26.1.2) |
| Java | 25 or newer |

## Install

1. Install Fabric Loader for Minecraft 26.1.2 and select that profile in the launcher.
2. Download `entropymod-<version>.jar` from [Releases](https://github.com/iangopen/entropymod/releases). Until the first
   release is published, [build it from source](#build-from-source) instead.
3. Put that jar and the Fabric API jar in your `mods` folder.
4. Create a new world.

The mod is built for single-player. Multiplayer is untested.

## How a run works

1. **Start.** A panel opens when you join the world. Nothing counts until you press **Start Run**.
2. **Pick.** Every 3 minutes the pick screen opens with up to three cards, Blessings first, then Curses, then Blessings
   again. You have to choose one: the screen can't be closed, and the game is paused while you decide.
3. **Watch your Entropy.** It's shown in the top-right corner as `Entropy: 12/100`, or `Entropy: --` until your first
   pick. Each pick adds 1, unless you hold Banked Entropy, which makes every other pick free.
4. **Win or lose.** Your first Ender Dragon kill wins the run. If Entropy is at the cap when the next pick comes due,
   you lose.
5. **End screen.** It shows the result, your final Entropy, your deaths and every pick you made. You can close it and
   keep playing in the world with your effects.

Dying doesn't end a run. Your effects and progress survive death, changing dimension and quitting the game.

## Debug commands

These need **cheats on** (operator level 2), so create the world with Allow Cheats enabled:

| Command | What it does |
|---|---|
| `/entropystatus` | Shows the run state, Entropy, timer, effects held and deaths |
| `/entropyforcepick` | Opens the next pick now |
| `/entropygrant <effect>` | Gives you one effect by id, without changing Entropy. Tab completes the ids |
| `/entropyforcewin` | Ends the run as a win |
| `/entropyforceloss` | Ends the run as a loss |
| `/entropymixins` | Lists which of the mod's game hooks have run this session, for testing |

These two run on your client and work without cheats:

| Command | What it does |
|---|---|
| `/entropyhistory` | Prints your picks in chat |
| `/entropypreview` | Opens the pick screen with **fake** cards, to check the layout. Choosing one does nothing |

## Build from source

You need JDK 25 and a full git clone. The Gradle wrapper is included, and the first build downloads Minecraft.

```powershell
.\gradlew build        # the mod jar: build\libs\entropymod-0.1.0.jar
.\gradlew harness      # headless checks against the real mod classes
.\gradlew effectsDoc   # regenerates docs/EFFECTS.md
.\gradlew runClient    # starts Minecraft with the mod loaded
```

On macOS or Linux, use `./gradlew`. The `-sources.jar` next to the mod jar is not the mod.

The harness never launches Minecraft, so passing it doesn't show that an effect works in play.

[`CLAUDE.md`](CLAUDE.md) covers the architecture and [`docs/history.md`](docs/history.md) the project history.

## Known gaps

- Some Entropy ranges have few effects to draw from, so late in a run you can be offered effects you already have. The
  coverage tables in [`docs/EFFECTS.md`](docs/EFFECTS.md) show where.
- The pick interval and the Entropy cap can't be changed in the game yet.
- Pick history only prints to chat. There is no screen for it during a run.

## License

CC0 1.0. See [`LICENSE`](LICENSE).
