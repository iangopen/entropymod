# Playtest guide: the untested effects

One entry for every effect marked `untested` in [`EFFECTS.md`](EFFECTS.md). Every prediction here comes from reading the
code (the class named in the entry) and the Minecraft 26.1.2 jar. **None of it has been seen in play.** After checking
an effect, change its "In-game tested" cell in `EFFECTS.md`; if it did something else, write down what you saw.

Six findings came out of writing this guide. [Findings](#findings) says which are fixed and which need a decision from Ian.
Marked and Venom changed on 2026-12-22, so **pull and rebuild before Batches 6 and 8**.

## Setup

**There is no command to remove an effect**, and granting one twice is refused. So the batches are split across eight
worlds: effects that would hide each other are never in the same world. Use the same seed each time, with a village
near spawn. For each new world:

1. Create it in Survival, Normal difficulty, with cheats on. Press **Start Run** (the panel blocks chat until you do).
2. Run this block, then close the end screen. Ending the run stops the pick screens; effects can still be granted and
   still work.

```
/entropyforceloss
/gamerule natural_health_regeneration false
/time set noon
/weather clear
```

3. Take the baseline readings you need **before** granting. A number means little without its "before".

These grants are for test worlds. In a real run, a granted effect leaves the card pool and fills its category, which
changes what you're offered. If you do want grants in your full run, use Batches 1 and 2; they only help you.

**Useful commands**

| To read or do | Command |
|---|---|
| Any attribute (stand still for speed) | `/attribute @s minecraft:max_health get` |
| Exact health / hunger cost / burn time left | `/data get entity @s Health` / `foodExhaustionLevel` / `Fire` |
| A fixed hit that ignores armor | `/damage @s 10 minecraft:generic` |
| A fixed hit that armor reduces | `/damage @s 10 minecraft:mob_attack` |
| Heal fully | `/effect give @s minecraft:instant_health 1 10` |
| A target that can't fight back | `/summon minecraft:iron_golem ~ ~ ~3 {NoAI:1b}` |
| That target's health (starts at 100) | `/data get entity @e[type=minecraft:iron_golem,limit=1,sort=nearest] Health` |
| What you hold | `/entropystatus` |

Wait a second between `/damage` commands, because a second hit inside the invulnerability window is dropped. Hit
the golem with a full cooldown and both feet on the ground, or a critical hit will change the number.

**Log lines** (in `latest.log`): each grant logs `Granted '<id>' via debug command`, and each death, relog or dimension
change logs `Re-applied N effect(s) to <player>`. The three mixins these effects use log
`[mixin-probe] FIRED <Mixin>#<handler>` once per game session. That proves the handler ran, not that the value changed.

## What to check on death, relog, portal and /tp

How an effect survives depends on how it is wired. Each entry names its type.

| Type | Death and respawn | Relog | Nether portal | Same-dimension `/tp` |
|---|---|---|---|---|
| **Attribute** | **Applies.** New player entity, modifier gone; `AFTER_RESPAWN` puts it back | **Applies.** Modifier is never saved; `JOIN` puts it back | **Applies.** Same entity, but the hook runs again: the value must not double | Nothing runs, nothing should change |
| **Hook** | Nothing on the player to lose; the run's saved list is the effect | Same: only the saved list matters | Same | Same |
| **Status** | **Applies.** Death clears it; the hook regrants at once | **Applies.** Saved with the player and regranted on join | **Applies.** Same entity, regranted | Nothing runs, timer keeps going |

Per world: note the values, then `/tp @s ~200 ~ ~`, go through a portal, relog, and `/kill @s`, comparing after
each. The icon of a Status effect should never drop below about 25 seconds. Entries only mention state again when they
have an edge of their own.

## Pairs that must not share a world

| Reads the same thing | Effects |
|---|---|
| Maximum health | `titan_hide`, `withered_frame`, `last_thread` |
| Damage you deal | `executioner`, `feeble`, `apex_predator` |
| Attack speed | `whirlwind`, `leaden_swing`, `apex_predator`, `overclocked` (Haste adds 20%) |
| Walking speed | `blur`, `molasses`, `stormstride` |
| Mining speed | `quarry_hands`, `stone_hands`, `overclocked` |
| Reach | `long_arm`, `short_arms` |
| Damage you take | `adamant_plating`, `rusted_plating`, `stoneskin`, `juggernaut`, `paper_skin` |
| Falling | `mountain_goat`, `glass_bones`, `featherfall`, `stormstride` |
| Falling speed and jumping | `featherfall`, `crushing_gravity`, `grounded` |
| Hunger | `bottomless_stomach` (zero wins) and `starving` |
| Experience | `prodigy` and `forgetful` (zero wins) |
| Seeing in the dark | `night_eyes`, `shadow_blind` |
| Fire | `salamander_blood` hides the damage from `sunburn` and `tinderbox`; those two multiply |
| Health ticking on its own | `second_wind`, `venom` |
| Poison as a trigger | `venom` sets off `infested` on every tick; `paper_skin` doubles it |
| Villages | `village_hero`, `marked` (winning a raid grants the real Hero of the Village) |

## World 1

### Batch 1: home base, all upside

Needs a flat 50-block track, a target golem, obsidian and a diamond pickaxe, an iron sword, a dark room and a zombie.

#### `titan_hide`

`/entropygrant titan_hide` · `TitanHideBehavior` · state: **Attribute**

- **Set up:** full health, 20 HP.
- **Watch:** the heart bar, then `max_health`.
- **Predicted:** maximum 20 to 40 HP (two rows). The new hearts arrive **empty**: health stays at 20.
- **Edge:** after a death you should respawn at 40/40, not 20/40. After a relog, health should be what you left with.
  The code for this is `HealthRestore`, also never seen in play.

#### `adamant_plating`

`/entropygrant adamant_plating` · `AdamantPlatingBehavior` · state: **Attribute**

- **Set up:** wear nothing.
- **Watch:** the armor bar, then `/damage @s 10 minecraft:mob_attack` from full health.
- **Predicted:** armor 0 to 10 (5 icons), toughness 0 to 6. The hit costs 7.14 HP instead of 10.

#### `executioner`

`/entropygrant executioner` · `ExecutionerBehavior` · state: **Attribute**

- **Set up:** iron sword, golem at 100.
- **Watch:** golem health after one full hit, and `attack_damage`.
- **Predicted:** x2. The hit takes 12 instead of 6. **The sword tooltip will not change**; the client isn't told.

#### `whirlwind`

`/entropygrant whirlwind` · `WhirlwindBehavior` · state: **Attribute**

- **Set up:** iron sword in hand.
- **Watch:** the cooldown indicator, and `attack_speed`.
- **Predicted:** x2. Sword 1.6 to 3.2; empty hand 4.0 to 8.0.

#### `blur`

`/entropygrant blur` · `BlurBehavior` · state: **Attribute**

- **Set up:** the 50-block track and a stopwatch.
- **Watch:** walking time end to end, and `movement_speed` while standing still.
- **Predicted:** x1.4, 0.1 to 0.14. Walking 50 blocks takes about 8.3 s instead of 11.6 s.

#### `quarry_hands`

`/entropygrant quarry_hands` · `QuarryHandsBehavior` · state: **Attribute**

- **Set up:** unenchanted diamond pickaxe, obsidian, on the ground and out of water.
- **Watch:** time to break one block.
- **Predicted:** x2. Obsidian takes about 4.7 s instead of 9.4 s.

#### `long_arm`

`/entropygrant long_arm` · `LongArmBehavior` · state: **Attribute**

- **Set up:** a wall and a mob, with the floor marked in blocks.
- **Watch:** the farthest block you can break and the farthest mob you can hit, with a sword or empty hand.
- **Predicted:** blocks 4.5 to 7.5, mobs 3.0 to 6.0. **A spear gains nothing**; see [Findings](#findings).

#### `unshakeable`

`/entropygrant unshakeable` · `UnshakeableBehavior` · state: **Attribute**

- **Set up:** a zombie, and a few wind charges.
- **Watch:** let the zombie hit you, then throw a wind charge at your feet.
- **Predicted:** both resistances at 1.0. You take damage but don't move, and the wind charge doesn't lift you.
  They are separate paths, so check both.

#### `bottomless_stomach`

`/entropygrant bottomless_stomach` · `BottomlessStomachBehavior` · state: **Hook**

- **Set up:** full health, so healing costs no food.
- **Watch:** `foodExhaustionLevel`, sprint 30 blocks, read it again.
- **Predicted:** x0, so no change at all. Without it, 30 blocks adds about 3.0. Log: `FIRED PlayerExhaustionMixin#`.
- **Not covered:** natural healing still costs food (turn the gamerule back on to see it). The Hunger effect costs
  nothing; see [Findings](#findings).

#### `prodigy`

`/entropygrant prodigy` · `ProdigyBehavior` · state: **Hook**

- **Set up:** `/xp set @s 0 levels`, then `/xp set @s 0 points`.
- **Watch:** `/xp add @s 100 points`.
- **Predicted:** x3. You land on level 14 with 20 points (300 total); without it, level 7 with 9 points. Adding *levels*
  by command skips the hook. Log: `FIRED PlayerExperienceMixin#`.
- **Edge:** dying is where this gets odd; see [Findings](#findings).

#### `night_eyes`

`/entropygrant night_eyes` · `NightEyesBehavior` · state: **Status**

- **Set up:** a sealed dark room.
- **Watch:** brightness for a full minute.
- **Predicted:** always bright, and **never blinking**. A blink means the renewal stopped, because the client blinks it
  under 10 s left.

```
/entropygrant titan_hide
/entropygrant adamant_plating
/entropygrant executioner
/entropygrant whirlwind
/entropygrant blur
/entropygrant quarry_hands
/entropygrant long_arm
/entropygrant unshakeable
/entropygrant bottomless_stomach
/entropygrant prodigy
/entropygrant night_eyes
```

### Batch 2: water, ledges and lava

Same world as Batch 1. Go to the Nether for the lava and get the portal check done on the way.

#### `gills`

`/entropygrant gills` · `GillsBehavior` · state: **Status**

- **Set up:** water at least three blocks deep.
- **Watch:** stay under for a minute.
- **Predicted:** the air bar never drains (normally empty after about 15 s). Swimming and digging speed don't change.

#### `mountain_goat`

`/entropygrant mountain_goat` · `MountainGoatBehavior` · state: **Attribute**

- **Set up:** a staircase of full blocks, and ledges 10 and 12 blocks up. Take the armor off.
- **Watch:** walk at the full blocks without jumping, then drop from each ledge.
- **Predicted:** step height 0.6 to 1.25, so you walk up full blocks. Safe fall 3 to 10: the 10-block drop costs 0, the
  12-block drop costs 2 HP.

#### `salamander_blood`

`/entropygrant salamander_blood` · `SalamanderBloodBehavior` · state: **Status**

- **Set up:** the Nether, or a lava bucket. Put valuables in a chest first.
- **Watch:** step in lava with health on screen.
- **Predicted:** no damage at all. You still *look* on fire. Dropped items still burn.

```
/entropygrant gills
/entropygrant mountain_goat
/entropygrant salamander_blood
```

## World 2

### Batch 3: in the village, second set of blessings

Before granting, note one villager's price that is 10 or more emeralds or items, and time one obsidian block.

#### `overclocked`

`/entropygrant overclocked` · `OverclockedBehavior` · state: **Status**

- **Set up:** diamond pickaxe and obsidian.
- **Watch:** break time, and `attack_speed` with an empty hand.
- **Predicted:** Haste II. Mining x1.4 (obsidian about 6.7 s instead of 9.4 s) and attack speed 4.0 to 4.8.

#### `stoneskin`

`/entropygrant stoneskin` · `StoneskinBehavior` · state: **Status**

- **Set up:** full health.
- **Watch:** `/damage @s 10 minecraft:generic`, then read health at once, before Second Wind heals you.
- **Predicted:** Resistance II, 40% less: 6 HP lost, not 10. The void and `/kill` ignore it.

#### `second_wind`

`/entropygrant second_wind` · `SecondWindBehavior` · state: **Status**

- **Set up:** natural regeneration off (it is, from the setup block), then take 10 damage.
- **Watch:** `Health` over 25 seconds.
- **Predicted:** Regeneration I, 1 HP every 50 ticks: 10 HP back in 25 s. No food spent.

#### `featherfall`

`/entropygrant featherfall` · `FeatherfallBehavior` · state: **Status**

- **Set up:** a 20-block ledge.
- **Watch:** time to land, and health.
- **Predicted:** about 4 s to land instead of 1.2 s, with 0 damage from any height.

#### `village_hero`

`/entropygrant village_hero` · `VillageHeroBehavior` · state: **Status**

- **Set up:** the price you noted. Reopen the trade after granting.
- **Watch:** the crossed-out price, then stand near villagers for a while.
- **Predicted:** 30% off the base price, rounded down, always at least 1 off: 20 becomes 14, 10 becomes 7. Gifts are random and
  the mod doesn't log them: count gifts over 10 minutes near adult villagers. Zero is a note, not a failure.

```
/entropygrant overclocked
/entropygrant stoneskin
/entropygrant second_wind
/entropygrant featherfall
/entropygrant village_hero
```

## World 3

### Batch 4: the late blessings

#### `stormstride`

`/entropygrant stormstride` · `StormstrideBehavior` · state: **Attribute**

- **Set up:** the 50-block track and a 20-block ledge.
- **Watch:** walking time, then drop off the ledge.
- **Predicted:** speed x1.8 (0.18): 50 blocks in about 6.4 s. Fall damage x0: 0 HP, at normal falling speed.

#### `apex_predator`

`/entropygrant apex_predator` · `ApexPredatorBehavior` · state: **Attribute**

- **Set up:** iron sword, golem at 100.
- **Watch:** golem health after one full hit, then `attack_speed`.
- **Predicted:** damage x3 (18 instead of 6). Attack speed x1.5 (sword 1.6 to 2.4). The tooltip won't show the damage.

#### `juggernaut`

`/entropygrant juggernaut` · `JuggernautBehavior` · state: **Hook**

- **Set up:** full health, no armor.
- **Watch:** `/damage @s 10 minecraft:generic`.
- **Predicted:** x0.4, so 4 HP lost, not 10. It acts before armor. Log: `FIRED LivingEntityDamageMixin#`.

```
/entropygrant stormstride
/entropygrant apex_predator
/entropygrant juggernaut
```

## World 4

### Batch 5: curses you can live with

Same track, golem, obsidian and sword as Batch 1, plus a full set of iron armor.

#### `short_arms`

`/entropygrant short_arms` · `ShortArmsBehavior` · state: **Attribute**

- **Set up:** the marked floor from Batch 1.
- **Watch:** farthest block and farthest mob, with a sword or empty hand.
- **Predicted:** blocks 4.5 to 2.5, mobs 3.0 to 1.5. **A spear keeps its full reach**; see [Findings](#findings).

#### `stone_hands`

`/entropygrant stone_hands` · `StoneHandsBehavior` · state: **Attribute**

- **Set up:** diamond pickaxe and obsidian.
- **Watch:** break time.
- **Predicted:** x0.4. About 23.4 s instead of 9.4 s.

#### `leaden_swing`

`/entropygrant leaden_swing` · `LeadenSwingBehavior` · state: **Attribute**

- **Set up:** iron sword in hand.
- **Watch:** the cooldown indicator, and `attack_speed`.
- **Predicted:** x0.5. Sword 1.6 to 0.8, so 1.25 s between full hits.

#### `feeble`

`/entropygrant feeble` · `FeebleBehavior` · state: **Attribute**

- **Set up:** iron sword, golem at 100. Wait for the full (slower) cooldown.
- **Watch:** golem health after one hit.
- **Predicted:** x0.4: 2.4 instead of 6. The tooltip won't change.

#### `molasses`

`/entropygrant molasses` · `MolassesBehavior` · state: **Attribute**

- **Set up:** the 50-block track.
- **Watch:** walking time.
- **Predicted:** x0.6 (0.06): about 19.3 s instead of 11.6 s.

#### `rusted_plating`

`/entropygrant rusted_plating` · `RustedPlatingBehavior` · state: **Attribute**

- **Set up:** full iron armor, full health.
- **Watch:** the armor bar, then `/damage @s 10 minecraft:mob_attack`.
- **Predicted:** armor 15 to 5. The hit costs 9.6 HP instead of 6.0. With no armor on, nothing changes: it stops at 0.

#### `starving`

`/entropygrant starving` · `StarvingBehavior` · state: **Hook**

- **Set up:** full health.
- **Watch:** `foodExhaustionLevel`, sprint 10 blocks, read it again. It resets by 4 as it passes 4, so keep it short.
- **Predicted:** x3. 10 blocks adds about 3.0 instead of 1.0. Log: `FIRED PlayerExhaustionMixin#`.

#### `forgetful`

`/entropygrant forgetful` · `ForgetfulBehavior` · state: **Hook**

- **Set up:** note your level.
- **Watch:** `/xp add @s 100 points`, then kill a mob and pick up its orbs.
- **Predicted:** x0, no change. Orbs still repair Mending gear, which happens before the hook. Log:
  `FIRED PlayerExperienceMixin#`.
- **Edge:** orbs you drop on death give nothing back.

#### `infested`

`/entropygrant infested` · `InfestedBehavior` · state: **Status**

- **Set up:** do this one last. No other mobs near.
- **Watch:** no message or log line marks a trigger, so count. Run `/damage @s 0.1 minecraft:generic` 40 times, a second
  apart, and count the hits that spawn silverfish. Clear them each time with `/kill @e[type=minecraft:silverfish]`, since
  their bites roll too.
- **Predicted:** a 10% chance per hit, 1 or 2 silverfish each time. Expect about 4 triggers in 40. Zero has a 1.5%
  chance, so treat zero as a likely bug.

```
/entropygrant short_arms
/entropygrant stone_hands
/entropygrant leaden_swing
/entropygrant feeble
/entropygrant molasses
/entropygrant rusted_plating
/entropygrant starving
/entropygrant forgetful
/entropygrant infested
```

## World 5

### Batch 6: falls, fire and a raid

Near a village but outside it. Do Marked last. Keep a water bucket in hand: you have 10 HP.

#### `withered_frame`

`/entropygrant withered_frame` · `WitheredFrameBehavior` · state: **Attribute**

- **Set up:** full health, 20 HP.
- **Watch:** the heart bar.
- **Predicted:** maximum 20 to 10, and current health is cut to 10 at once.
- **Edge:** respawn at 10/10.

#### `crushing_gravity`

`/entropygrant crushing_gravity` · `CrushingGravityBehavior` · state: **Attribute**

- **Set up:** one full block, one slab, and a 20-block ledge over deep water.
- **Watch:** try to jump onto each, then time the drop into the water.
- **Predicted:** gravity 0.08 to 0.16. Jumps peak at 0.77 blocks: the slab works, the block doesn't. The drop takes about
  0.8 s instead of 1.2 s.

#### `glass_bones`

`/entropygrant glass_bones` · `GlassBonesBehavior` · state: **Attribute**

- **Set up:** ledges 1, 2 and 4 blocks up. Take armor off and heal fully before each drop.
- **Watch:** health after each drop.
- **Predicted:** 0, 3 and 9 HP. Without it all but the last cost 0, and the last costs 1. An 8-block drop costs 21, which
  kills even at normal health.

#### `tinderbox`

`/entropygrant tinderbox` · `TinderboxBehavior` · state: **Attribute**

- **Set up:** one block of fire, and water next to it.
- **Watch:** stand in the fire until you catch, step out, read `Fire` at once, then get in the water.
- **Predicted:** x4. About 640 (32 s) instead of 160 (8 s). **Left alone, 32 s of burning kills you.**

#### `shadow_blind`

`/entropygrant shadow_blind` · `ShadowBlindBehavior` · state: **Status**

- **Set up:** a dim place, then daylight.
- **Watch:** the screen for a minute.
- **Predicted:** Darkness I. The view pulses darker and lighter without ever stopping. Note whether it is playable.

#### `marked`

`/entropygrant marked` · `MarkedBehavior` · state: **Status**

- **Set up:** stand outside a village with beds and villagers. Normal difficulty; Peaceful does nothing.
- **Watch:** walk in and **stay**, watching the Raid Omen timer in the inventory screen for a minute.
- **Predicted:** Bad Omen turns into Raid Omen at once and counts down from 30 s. At zero the raid starts **while you are
  still inside**. Bad Omen comes back within 5 s of that. If you stay, it converts again and raises the raid's level.
- **Changed 2026-12-22:** before the fix the countdown never got below 25 s inside a village. If it jumps back up to 30 s
  before a raid starts, the fix isn't working.
- **Edge:** death clears Raid Omen, so a death before the raid cancels that one.

```
/entropygrant withered_frame
/entropygrant crushing_gravity
/entropygrant glass_bones
/entropygrant tinderbox
/entropygrant shadow_blind
/entropygrant marked
```

## World 6

### Batch 7: the ground, the sun and every hit

Grant this one under a roof, wearing any helmet.

#### `grounded`

`/entropygrant grounded` · `GroundedBehavior` · state: **Attribute**

- **Set up:** a slab, a full block, and water.
- **Watch:** press jump on land, walk at the slab and the block, then hold jump in the water.
- **Predicted:** jump strength 0. No jump on land, not even a sprint-jump. The slab works, the block doesn't, and
  swimming up still works. A Jump Boost potion still gives a small hop, because vanilla adds it separately.

#### `paper_skin`

`/entropygrant paper_skin` · `PaperSkinBehavior` · state: **Hook**

- **Set up:** full health, no armor except the helmet.
- **Watch:** `/damage @s 5 minecraft:generic`.
- **Predicted:** x2, so 10 HP lost, not 5. It acts before armor. Log: `FIRED LivingEntityDamageMixin#`.

#### `sunburn`

`/entropygrant sunburn` · `SunburnBehavior` · state: **Hook**

- **Set up:** noon, clear sky, Survival (Creative is exempt), more than 30 s since you joined.
- **Watch:** step out with the helmet on, then take it off.
- **Predicted:** helmet on, nothing. Off, you're on fire within 1 s, and `Fire` reads about 160. A roof, water, rain or
  night stop new ignitions. The burn costs 2 HP a second here because Paper Skin doubles it. Debug log line:
  `Sunburn: ignited <player> at <pos> for 8.0s`; it is DEBUG level, so it may be missing from `latest.log`.
- **Edge:** **death and relog give 30 s without new ignitions. A portal and `/tp` do not.** Check all four.

```
/entropygrant grounded
/entropygrant paper_skin
/entropygrant sunburn
```

## World 7

### Batch 8: Venom alone

#### `venom`

`/entropygrant venom` · `VenomBehavior` · state: **Status**

- **Set up:** full health and food, natural regeneration still off.
- **Watch:** `Health` for 30 seconds. Then turn regeneration back on
  (`/gamerule natural_health_regeneration true`), eat to a full bar, and watch again. Last, drink milk.
- **Predicted:** 1 HP every 1.25 s down to exactly 1 HP (half a heart), and then it stops. **Food never heals you**, even
  with a full bar and saturation, and none is spent trying. Potions and golden apples still heal. Milk helps for 5 s at
  most. Log on the second part: `FIRED FoodDataNaturalHealingMixin#`.
- **Then check it can't kill:** heal up and run `/entropygrant paper_skin`. The drain doubles to 2 HP a hit but still
  stops at 1 HP. Before the fix this killed you.
- **Changed 2026-12-22:** both halves are fixes, so a death or a climbing health bar means one isn't working.
- **Edge:** after a death you start at 20 HP and drain again.

```
/entropygrant venom
```

## World 8

### Batch 9: Last Thread alone

#### `last_thread`

`/entropygrant last_thread` · `LastThreadBehavior` · state: **Attribute**

- **Set up:** put your things in a chest first.
- **Watch:** the heart bar, then drop 4 blocks, then 5.
- **Predicted:** maximum 20 to 2 HP, one heart, and current health is cut at once. The 4-block drop costs 1 HP and you
  survive; heal, and the 5-block drop kills you.
- **Edge:** respawn at 2/2.

```
/entropygrant last_thread
```

## Findings

Six suspicions from writing this guide, settled on 2026-12-22 by running vanilla's own code headlessly
(`PlaytestFindingChecks` in the harness). All six were confirmed. That is stronger than reading, but it is still not play.

### Fixed, because the effect's own text says what should happen

| Finding | Evidence | Now |
|---|---|---|
| **Marked:** no raid while you stay in the village | Five simulated minutes inside: 0 raids, Raid Omen never under 501 of 600 ticks | Bad Omen is not renewed while Raid Omen counts down. Raid at tick 602, still inside |
| **Venom:** can kill you | Reaches 0 HP with Paper Skin and with Fragile | The poison hit is capped so it always leaves some health |
| **Venom:** a full food bar heals you | 5 HP climbed to 11.8 while poisoned | Natural healing is off while Venom is held |

`/entropyforcepick` after a finished run now reports the real result instead of always blaming the cap.

### For Ian to decide

The code does what it does on purpose or by accident, and the effect's text doesn't settle which. Nothing was changed.

**Prodigy: dying pays.** Your own dropped orbs are tripled like any others. Dying at level 5 (55 points) drops 35, which
returns 105. It pays up to level 14.
- **A. Leave it.** "Every source" is what the card says, and a death costs time. Farming deaths stays possible.
- **B. Count your own death orbs once.** Closes the loop. Needs a way to mark those orbs, so it is the most code.
- **C. Leave it and say so on the card.** Turns the quirk into a feature.

**Long Arm and Short Arms: spears ignore both.** Every spear carries its own reach of 2 to 4.5 blocks, and vanilla uses that
instead of the player's. With Long Arm a sword reaches 6 and a spear still 4.5. With Short Arms a sword reaches 1.5 and
a spear still 4.5, so carrying a spear cancels the combat half of the curse.
- **A. Leave both.** A spear is a real answer to Short Arms, and a poor match for Long Arm. Say so on the cards.
- **B. Apply both to spears** (+3 and -1.5: up to 7.5, or down to 3). Consistent, but needs new hooks on client and server.
- **C. Apply only Short Arms.** Closes the escape and leaves Long Arm's blessing weaker with spears.

**Bottomless Stomach: also stops the Hunger effect.** 30 s of Hunger VI takes food from 20 to 16 normally, and to 20 (no loss)
with it. The class comment claimed Hunger still drained, but the card lists only sprinting, jumping, mining and fighting.
- **A. Leave it.** Slightly stronger than the card. The comment is now corrected to match.
- **B. Let Hunger drain.** Matches the old comment, and keeps rotten flesh and husks a threat. Needs a new hook.

**Marked: staying in a raided village makes the raid worse.** This follows from the fix, and is vanilla's rule for an omen
carried into a running raid. Five simulated minutes inside took the raid from level 1 to 5, the maximum. From reading: any
level above 1 adds a bonus wave, and a village you stay in after winning can be raided again.
- **A. Leave it.** Vanilla's own behavior for "Permanent Bad Omen". Leaving after the win ends it.
- **B. Hold Bad Omen back while a raid is running where you stand.** Every raid stays level 1. One more condition in `MarkedBehavior`.
- **C. Raid each village once.** The gentlest, but the mod would have to remember villages.
