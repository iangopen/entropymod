<!-- GENERATED FILE. Regenerate with: ./gradlew effectsDoc   (Windows: .\gradlew effectsDoc) -->

# Effects

## Coverage

114 effects. An effect whose entropy range spans bands counts in every band it overlaps, so the
bands add up to more than "All". One that starts at exactly 25 counts in 0-25.

| Phase     |   0-25 |  26-50 |  51-75 | 76-100 |    All |
|-----------|-------:|-------:|-------:|-------:|-------:|
| GOOD      |     31 |     17 |     21 |     22 |     56 |
| BAD       |     35 |     21 |     22 |     20 |     58 |

| Category  |   GOOD |    BAD |    All |
|-----------|-------:|-------:|-------:|
| MOVEMENT  |     11 |     11 |     22 |
| SURVIVAL  |      9 |     12 |     21 |
| TOOL      |      3 |      3 |      6 |
| COMBAT    |     11 |      7 |     18 |
| GEAR      |      4 |      5 |      9 |
| COMPANION |      5 |      0 |      5 |
| UTILITY   |      8 |      6 |     14 |
| DEBUFF    |      0 |      9 |      9 |
| META      |      5 |      5 |     10 |

## Every effect

**Regenerate with `./gradlew effectsDoc`** (Windows: `.\gradlew effectsDoc`). Generated from
`EffectRegistry` by `EffectsDoc` in `src/harness`. Don't edit this file by hand, except the last
column: the harness fails if anything else differs from the registry.

**In-game tested** is the playtest checklist, and it is yours to fill in: regenerating keeps what is
there. `untested` marks the newest batch in the registry's git history. An empty cell means nothing
has been recorded, not that the effect was tested.

**Introduced in** is the first commit where the effect's id appears in `EffectRegistry.java`, so a
renamed id points at its rename.

| Id | Name | Phase | Entropy | Category | Counterplay | Description | Introduced in | In-game tested |
|---|---|---|---|---|---|---|---|---|
| `sure_footing` | Sure Footing | GOOD | 0-25 | MOVEMENT | yes | +15% movement speed | `4dffd90` | |
| `thick_hide` | Thick Hide | GOOD | 0-25 | SURVIVAL | yes | +2 hearts of maximum health | `3a5528a` | |
| `steady_hands` | Steady Hands | GOOD | 0-25 | COMBAT | yes | +2 attack damage | `3a5528a` | |
| `lucky_find` | Lucky Find | GOOD | 0-25 | UTILITY | yes | +2 Luck | `3a5528a` | |
| `swift_strikes` | Swift Strikes | GOOD | 0-25 | COMBAT | yes | +20% attack speed | `3a5528a` | |
| `featherlight` | Featherlight | GOOD | 0-25 | MOVEMENT | yes | Fall damage reduced by 40% | `4dffd90` | |
| `efficient_miner` | Efficient Miner | GOOD | 0-25 | TOOL | yes | +15% mining speed | `3a5528a` | |
| `moon_walker` | Moon Walker | GOOD | 0-25 | MOVEMENT | yes | Gravity reduced by 30% -- jump higher, fall slower | `a97daea` | |
| `magnetic_boots` | Magnetic Boots | GOOD | 0-25 | UTILITY | yes | Items and XP are pulled in from twice as far | `73b0da6` | |
| `iron_stomach` | Iron Stomach | GOOD | 0-25 | SURVIVAL | yes | Hunger drains 25% slower | `4dffd90` | |
| `iron_skin` | Iron Skin | GOOD | 0-25 | GEAR | yes | All damage taken reduced by 20% | `3a5528a` | |
| `fast_learner` | Fast Learner | GOOD | 0-25 | META | yes | +50% experience gained | `3a5528a` | |
| `frost_walker_innate` | Frost Walker Innate | GOOD | 0-25 | MOVEMENT | yes | Water freezes under your feet -- no boots needed | `73b0da6` | |
| `iron_will` | Iron Will | GOOD | 0-25 | COMBAT | yes | Projectiles no longer knock you back | `73b0da6` | |
| `beast_whisperer` | Beast Whisperer | GOOD | 0-25 | COMPANION | yes | Animals never flee from you | `73b0da6` | |
| `green_thumb` | Green Thumb | GOOD | 0-25 | UTILITY | yes | Crops within 8 blocks of you fully mature in about 90 seconds | `c9f4997` | |
| `second_guess` | Second Guess | GOOD | 0-25 | META | yes | Once per run, reroll the options you are offered | `c9f4997` | |
| `heavy_boots` | Heavy Boots | BAD | 0-25 | MOVEMENT | yes | -15% movement speed | `4dffd90` | |
| `brittle_bones` | Brittle Bones | BAD | 0-25 | SURVIVAL | yes | -2 hearts of maximum health | `3a5528a` | |
| `weak_grip` | Weak Grip | BAD | 0-25 | COMBAT | yes | -2 attack damage | `3a5528a` | |
| `unlucky` | Unlucky | BAD | 0-25 | UTILITY | yes | -2 Luck | `3a5528a` | |
| `sluggish_strikes` | Sluggish Strikes | BAD | 0-25 | COMBAT | yes | -20% attack speed | `3a5528a` | |
| `glass_jaw` | Glass Jaw | BAD | 0-25 | MOVEMENT | yes | Fall damage increased by 40% | `3a5528a` | |
| `dull_blade` | Dull Blade | BAD | 0-25 | TOOL | yes | -20% mining speed | `4dffd90` | |
| `leaden_legs` | Leaden Legs | BAD | 0-25 | MOVEMENT | yes | Gravity increased by 40% -- jump lower, fall harder | `a97daea` | |
| `stone_feet` | Stone Feet | BAD | 0-25 | MOVEMENT | yes | -40% jump strength | `a97daea` | |
| `growling_stomach` | Growling Stomach | BAD | 0-25 | SURVIVAL | yes | Hunger drains 25% faster | `4dffd90` | |
| `fragile` | Fragile | BAD | 0-25 | GEAR | yes | All damage taken increased by 25% | `3a5528a` | |
| `slow_learner` | Slow Learner | BAD | 0-25 | META | yes | -50% experience gained | `3a5528a` | |
| `exposed` | Exposed | BAD | 0-25 | DEBUFF | yes | Loud footsteps -- sneaking no longer hides you from mobs | `c9f4997` | |
| `blight_touched` | Blight Touched | BAD | 0-25 | UTILITY | yes | Every crop you walk through withers into a dead bush | `c9f4997` | |
| `leaky_pockets` | Leaky Pockets | BAD | 0-25 | GEAR | yes | Jumping sometimes spills an item from your inventory | `c9f4997` | |
| `clumsy_digger` | Clumsy Digger | BAD | 0-25 | TOOL | yes | Your mining tools wear out far faster -- the better the tool, the worse | `c9f4997` | |
| `bad_reputation` | Bad Reputation | BAD | 0-25 | DEBUFF | yes | Villagers charge you more | `c9f4997` | |
| `embrace_the_moon` | Embrace the Moon | GOOD | 25-50 | MOVEMENT | yes | Lunar gravity -- jump 4.5 blocks, drift down slowly, and land safely from twice as high | `3939b76` | |
| `creative_flight` | Creative Flight | GOOD | 25-50 | MOVEMENT | yes | You can fly, permanently, in Survival | `5bbda10` | |
| `behemoth_gauntlets` | Behemoth Gauntlets | GOOD | 25-50 | COMBAT | yes | +20 damage bare-handed, but anything you hold hits for a quarter | `5bbda10` | |
| `phoenix_chambered_heart` | Phoenix Chambered Heart | GOOD | 25-50 | SURVIVAL | yes | Once per run, a killing blow is refused: you rise on Regeneration, Health Boost and Absorption X | `cee326a` | |
| `glass_cannon_pact` | Glass Cannon Pact | GOOD | 40-60 | COMBAT | yes | +50% attack damage, but one heart less to survive on | `9043fb4` | |
| `danger_sense` | Danger Sense | GOOD | 25-50 | UTILITY | yes | Hostile mobs within 32 blocks glow -- visible through walls | `48ea2de` | |
| `double_jump` | Double Jump | GOOD | 25-50 | MOVEMENT | yes | One extra jump in mid-air, recharged when you land | `48ea2de` | |
| `crouch_invincibility` | Crouch Invincibility | GOOD | 25-50 | SURVIVAL | yes | Nothing can hurt you while you are sneaking | `5bbda10` | |
| `randomized_controls` | Randomized Movement Controls | BAD | 25-50 | MOVEMENT | yes | Your movement keys are permanently rewired to a random order | `3307f2f` | |
| `upside_down_camera` | Upside-Down Camera | BAD | 25-50 | DEBUFF | yes | Your view is permanently upside-down | `3307f2f` | |
| `random_jump` | Random Jump | BAD | 25-50 | UTILITY | yes | You jump on your own every 5-30 seconds | `3307f2f` | |
| `slippery_grip` | Slippery Grip | BAD | 25-50 | MOVEMENT | yes | Sprinting drops you to half your walking speed | `9043fb4` | |
| `giant_size` | Giant Size | BAD | 25-50 | DEBUFF | yes | Five times your size: +10 hearts, double jump, 2-block steps, -25% damage taken -- but you fit almost nowhere | `5bbda10` | |
| `slashed_pockets` | Slashed Pockets | BAD | 25-50 | GEAR | yes | The top two rows of your inventory are torn open and unusable | `5bbda10` | |
| `flamboyant` | Flamboyant | BAD | 25-50 | SURVIVAL | yes | Catching fire kills you outright | `5bbda10` | |
| `unstable` | Unstable | BAD | 40-60 | SURVIVAL | no | Primed TNT appears at your feet every 30 seconds -- move or die | `f943f38` | |
| `creeper_magnet` | Creeper Magnet | BAD | 25-50 | SURVIVAL | yes | A creeper blinks into existence nearby every 30 seconds to 2 minutes | `f943f38` | |
| `loyal_pack` | Loyal Pack | GOOD | 25-50 | COMPANION | yes | Fifteen armoured wolves, tamed to you forever | `0c7fab0` | |
| `the_entourage` | The Entourage | GOOD | 25-50 | COMPANION | yes | Four iron golems escort you and attack anything that attacks you | `0c7fab0` | |
| `the_audience` | The Audience | GOOD | 25-50 | COMPANION | yes | Ten silent, invincible villagers follow you at a distance, watching | `0c7fab0` | |
| `emotional_support_llama` | Emotional Support Llama | GOOD | 25-50 | COMPANION | yes | An invincible llama follows you, carrying 15 slots of storage | `0c7fab0` | |
| `butterfingers_extreme` | Butterfingers Extreme | BAD | 25-50 | COMBAT | yes | Attacking can fling whatever you are holding out of your hand | `bce8305` | |
| `vampire_rules` | Vampire Rules | GOOD | 25-50 | SURVIVAL | yes | Damage you deal feeds you -- 8 damage restores a hunger shank, overflowing into saturation | `bce8305` | |
| `earthquake` | Earthquake | BAD | 40-60 | DEBUFF | no | Every 45s-3min the ground pins you: no movement, blind, and two half-hearts of unblockable damage you cannot avoid | `bce8305` | |
| `beast_wrath` | Beast Wrath | BAD | 25-50 | COMBAT | yes | Passive animals and fish turn on you -- even wild wolves and cats. Your own tamed animals stay loyal | `ce52655` | |
| `reverse_midas` | Reverse Midas | BAD | 25-50 | UTILITY | yes | Every block you place turns to gold as it leaves your hand | `38cbf3a` | |
| `grave_robber` | Grave Robber | GOOD | 25-50 | COMBAT | yes | Mobs dying near you sometimes give up one extra piece of their loot | `38cbf3a` | |
| `slick` | Slick | BAD | 25-50 | MOVEMENT | yes | Every block you walk on is as slippery as ice | `9aa12ed` | |
| `loose_footing` | Loose Footing | BAD | 25-50 | DEBUFF | yes | Sneaking no longer stops you walking off a ledge | `9aa12ed` | |
| `lethal_hook` | Lethal Hook | GOOD | 25-50 | COMBAT | yes | Longer reach, and everything you hit in melee is dragged toward you instead of knocked away | `9aa12ed` | |
| `human_machinegun` | Human Machinegun | BAD | 25-50 | COMBAT | yes | You swing 90% faster and hit for two fifths as much | `9aa12ed` | |
| `nightmares` | Nightmares | BAD | 25-50 | UTILITY | yes | Beds explode when you try to sleep, wherever you are | `9aa12ed` | |
| `glutton` | Glutton | BAD | 25-50 | SURVIVAL | yes | Every food source restores 75% less hunger and saturation | `9aa12ed` | |
| `banked_entropy` | Banked Entropy | GOOD | 45-60 | META | yes | Entropy now rises half as fast -- every other pick is free | `5063bde` | |
| `twin_fate` | Twin Fate | GOOD | 40-50 | META | yes | Take both of the other two blessings offered with this one | `5063bde` | |
| `all_in` | All In | BAD | 25-50 | META | yes | Two rerolls, banked -- and the next curse you take hits twice as hard | `5063bde` | |
| `debt_collector` | Debt Collector | BAD | 40-60 | META | no | Your next curse is drawn from the worst the run has to offer | `5063bde` | |
| `no_do_overs` | No Do-Overs | BAD | 25-55 | META | yes | Rerolling is forbidden for the rest of the run -- banked charges included | `5063bde` | |
| `titan_hide` | Titan Hide | GOOD | 61-100 | SURVIVAL | yes | +10 hearts of maximum health | `ea77736` | untested |
| `adamant_plating` | Adamant Plating | GOOD | 61-100 | GEAR | yes | +10 armor and +6 armor toughness, with nothing worn | `ea77736` | untested |
| `executioner` | Executioner | GOOD | 61-100 | COMBAT | yes | +100% attack damage | `ea77736` | untested |
| `blur` | Blur | GOOD | 61-100 | MOVEMENT | yes | +40% movement speed | `ea77736` | untested |
| `quarry_hands` | Quarry Hands | GOOD | 61-100 | TOOL | yes | +100% mining speed | `ea77736` | untested |
| `long_arm` | Long Arm | GOOD | 61-100 | UTILITY | yes | +3 blocks of reach for mining, placing and attacking | `ea77736` | untested |
| `unshakeable` | Unshakeable | GOOD | 61-100 | COMBAT | yes | Nothing can knock you back -- not mobs, not explosions | `ea77736` | untested |
| `mountain_goat` | Mountain Goat | GOOD | 61-100 | MOVEMENT | yes | Walk straight up full blocks, and fall 10 blocks unharmed | `ea77736` | untested |
| `whirlwind` | Whirlwind | GOOD | 61-100 | COMBAT | yes | +100% attack speed | `ea77736` | untested |
| `bottomless_stomach` | Bottomless Stomach | GOOD | 61-100 | SURVIVAL | yes | Sprinting, jumping, mining and fighting no longer cost hunger | `ea77736` | untested |
| `prodigy` | Prodigy | GOOD | 61-100 | META | yes | Triple experience from every source | `ea77736` | untested |
| `night_eyes` | Night Eyes | GOOD | 61-100 | UTILITY | yes | Permanent Night Vision | `ea77736` | untested |
| `salamander_blood` | Salamander Blood | GOOD | 61-100 | SURVIVAL | yes | Permanent Fire Resistance -- fire and lava cannot hurt you | `ea77736` | untested |
| `gills` | Gills | GOOD | 61-100 | UTILITY | yes | Permanent Water Breathing | `ea77736` | untested |
| `stoneskin` | Stoneskin | GOOD | 61-100 | GEAR | yes | Permanent Resistance II -- 40% less damage from almost everything | `ea77736` | untested |
| `second_wind` | Second Wind | GOOD | 61-100 | SURVIVAL | yes | Permanent Regeneration -- a heart every five seconds | `ea77736` | untested |
| `overclocked` | Overclocked | GOOD | 61-100 | TOOL | yes | Permanent Haste II | `ea77736` | untested |
| `village_hero` | Village Hero | GOOD | 61-100 | UTILITY | yes | Permanent Hero of the Village -- villagers discount and gift you | `ea77736` | untested |
| `featherfall` | Featherfall | GOOD | 61-100 | MOVEMENT | yes | Permanent Slow Falling -- you drift down and never take fall damage | `ea77736` | untested |
| `apex_predator` | Apex Predator | GOOD | 81-100 | COMBAT | yes | +200% attack damage and +50% attack speed | `ea77736` | untested |
| `stormstride` | Stormstride | GOOD | 81-100 | MOVEMENT | yes | +80% movement speed, and you never take fall damage | `ea77736` | untested |
| `juggernaut` | Juggernaut | GOOD | 81-100 | GEAR | yes | All damage taken reduced by 60% | `ea77736` | untested |
| `withered_frame` | Withered Frame | BAD | 61-100 | SURVIVAL | yes | Your maximum health is halved | `ea77736` | untested |
| `feeble` | Feeble | BAD | 61-100 | COMBAT | yes | -60% attack damage | `ea77736` | untested |
| `molasses` | Molasses | BAD | 61-100 | MOVEMENT | yes | -40% movement speed | `ea77736` | untested |
| `stone_hands` | Stone Hands | BAD | 61-100 | TOOL | yes | -60% mining speed | `ea77736` | untested |
| `short_arms` | Short Arms | BAD | 61-100 | UTILITY | yes | Your reach is cut to 2.5 blocks, and 1.5 for anything alive | `ea77736` | untested |
| `crushing_gravity` | Crushing Gravity | BAD | 61-100 | MOVEMENT | yes | Gravity is doubled -- you cannot jump a full block, and you fall twice as fast | `ea77736` | untested |
| `glass_bones` | Glass Bones | BAD | 61-100 | MOVEMENT | yes | Fall damage is tripled, and a two-block drop already hurts | `ea77736` | untested |
| `rusted_plating` | Rusted Plating | BAD | 61-100 | GEAR | yes | Your armor counts for 10 points less, and loses 8 toughness | `ea77736` | untested |
| `leaden_swing` | Leaden Swing | BAD | 61-100 | COMBAT | yes | -50% attack speed | `ea77736` | untested |
| `tinderbox` | Tinderbox | BAD | 61-100 | SURVIVAL | yes | Once alight, you burn four times as long | `ea77736` | untested |
| `grounded` | Grounded | BAD | 61-100 | MOVEMENT | yes | You can no longer jump | `ea77736` | untested |
| `paper_skin` | Paper Skin | BAD | 61-100 | GEAR | yes | All damage taken is doubled | `ea77736` | untested |
| `starving` | Starving | BAD | 61-100 | SURVIVAL | yes | Everything you do costs three times the hunger | `ea77736` | untested |
| `forgetful` | Forgetful | BAD | 61-100 | META | yes | You no longer gain experience | `ea77736` | untested |
| `shadow_blind` | Shadow Blind | BAD | 61-100 | DEBUFF | yes | Permanent Darkness -- the world pulses black around you | `ea77736` | untested |
| `marked` | Marked | BAD | 61-100 | DEBUFF | yes | Permanent Bad Omen -- every village you enter is raided | `ea77736` | untested |
| `infested` | Infested | BAD | 61-100 | DEBUFF | yes | Permanently Infested -- being hurt can burst silverfish out of you | `ea77736` | untested |
| `last_thread` | Last Thread | BAD | 81-100 | SURVIVAL | no | Your maximum health is cut to a tenth -- one heart | `ea77736` | untested |
| `venom` | Venom | BAD | 81-100 | SURVIVAL | no | Permanently poisoned -- it cannot kill you, and it never lets you heal | `ea77736` | untested |
| `sunburn` | Sunburn | BAD | 61-100 | SURVIVAL | yes | Daylight sets you on fire, like the undead -- unless you wear a helmet | `ea77736` | untested |
