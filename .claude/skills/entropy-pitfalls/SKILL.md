---
name: entropy-pitfalls
description: Entropy Mod's cross-cutting failure modes and numbered findings (1, 1b-1bv, 2) — why a mixin can apply and still change nothing, MixinProbe firing probes, mob vs player speed rules, entity spawning and idempotency, sampling points, particles and sounds, block placement, attribute stacking, status-effect refresh cadence. Read this BEFORE writing or debugging any mixin, tick service, entity spawn, attribute or status effect, and whenever something builds green but does nothing in game.
---

# Entropy Mod — failure modes and findings that generalise

> Moved out of the root `CLAUDE.md` so it loads on demand. "CLAUDE.md failure
> mode N" and "CLAUDE.md 1e"-style references elsewhere point here. Per-effect
> derivations are in the `entropy-effects` skill.

### When a mixin applies cleanly and STILL changes nothing — read this first
The mixin cluster shipped with javap-verified targets and 116 green headless
checks, and two of its five effects did not work in game. Neither was a broken
injection. **"The mixin applied" and "the behaviour changed" are separate
claims, and the project has now been burned by the gap between them.** Three
distinct failure modes, all real, none visible to the build:

1. **A subclass overrides the method you targeted.** Targeting
   `LivingEntity.foo` does nothing for players if `Player` overrides `foo` and
   never calls `super`. Both of these exist here and were missed on the first
   pass: **`Player` overrides `playStepSound`** and **`ServerPlayer` overrides
   `onChangedBlock`**. Both happen to call `super` on the common path, so those
   two mixins survived — that was luck, not design. Before targeting anything on
   `Entity`/`LivingEntity`, check the whole chain and whether the override
   delegates:

   ```bash
   for c in ...player.Player ...entity.Avatar ...level.ServerPlayer; do
     javap -p -cp <jar> $c | grep -i '<methodName>'; done
   ```

2. **Something downstream re-clamps the value you changed.** The Heavy Footsteps
   case above: `getVisibilityPercent` is genuinely multiplied, and the result is
   genuinely thrown away by a second distance check that does not consult it.
   Modifying a value is not the same as changing the outcome — **trace every
   consumer of the value, not just the one you found.**

3. **The change is real but below the perceptual threshold.** Magnetic Boots at
   1.5x moved pickup reach from 1.3 to 1.8 blocks and read as "may work". Not a
   bug; the wrong magnitude, and indistinguishable from a bug from the player's
   seat.

**The diagnostic that actually resolved all of this was `run/logs/latest.log`.**
*(It was committed then. Since the 2026-11-02 rewrite `run/` is ignored, so the log
exists only locally after a `runClient`. The pre-rewrite copies are in the backup
bundle.)* It is the single highest-value evidence source in the
project and it beats reasoning from the source every time — it proved the
attribute registered, the effects applied with no error, all 28 behaviors wired,
and the entire history round-trip working. **Read it before forming a
hypothesis.** Useful greps:

```bash
grep -iE "entropymod|Entropy" run/logs/latest.log | tail -60
grep -iE "mixin|inject|redirect|does not have|Registered custom attribute" run/logs/latest.log
```

Corollary for future effects: **an effect is not done when the mixin applies.**
It is done when a value has been observed to change in game. Prefer effects whose
result is directly measurable, and when a magnitude is chosen, sanity-check what
it means in blocks/hearts/seconds before shipping it.

### Mixin firing probes — "applied", "reached" and "changed" are three claims
Every handler in both mixin configs calls `MixinProbe.<NAME>.hit()` as its **first
statement**, before any gate. The first call logs `[mixin-probe] FIRED Class#handler`
at INFO; after that it is one volatile read. `/entropymixins` prints which handlers
have run this session and which have not.

This sits between the two claims the section above separates. A handler on a method
a subclass overrides without calling super *applies* and is never *reached* (failure
mode 1); the launch log cannot tell you that and the probe can. It does **not** prove
the behaviour changed -- a value can still be re-clamped downstream (failure mode 2).

- **A "not fired" row is a to-do, not a failure.** Most handlers only run when the
  game does the thing they hook. Do the action, run the command again.
- **State is per JVM.** In singleplayer the client handlers show up in the server
  command; on a dedicated server the nine `CLIENT` rows can never fire.
- **The harness checks the wiring, not the firing.** It decodes every common
  handler's bytecode and asserts it opens with `getstatic MixinProbe.X` /
  `invokevirtual hit`, and checks the client ones by source text (labelled). It does
  not run the Mixin transformer and says so in its own output.
- **A new mixin handler needs a new `MixinProbe` constant.** The harness fails if a
  config entry has no probe, so this cannot be forgotten quietly.
- `MixinProbe` lives in `com.entropymod.entropy.probe`, **not** in a mixin package:
  Mixin refuses to let ordinary code load a class from a package a config declares.

### Tier 3 and 4 — what the 61-100 band is made of, and three findings
*(Per-effect derivations are in the `entropy-effects` skill, "The Tier 3/4 batch".)*

42 effects, **no new mixin**. Every one is an attribute, a term on an existing
`EffectHooks` multiplier, a refreshed vanilla status effect, or (Sunburn) a tick
service. That was a deliberate choice against this project's known failure mode:
an attribute or a real `MobEffectInstance` cannot "apply and never fire".

**1bt. A refreshed status effect must be renewed on a multiple of the effect's own
period.** Vanilla fires periodic effects on `duration % interval == 0` (Poison I 25,
Regeneration I 50). Resetting the duration to 600 every 100 ticks keeps the cadence
exact because both numbers are multiples of both periods; a 90-tick refresh would
make Poison's damage rate drift. Driven against vanilla's own
`shouldApplyEffectTickThisTick`, not restated.

**1bu. Rendering reads REMAINING duration, so "permanent" needs a floor, not just a
refresh.** Night Vision blinks under 200 remaining ticks (`GameRenderer
.getNightVisionScale`, `endsWithin(200)`) and Darkness/Blindness fade over their last
20 (1aa). 600/100 holds the remainder at 500 or more. Same family as 1ah.

**1bv. A counterfactual that marks an id "already taken" is defeated by the repeat
fallback.** When a pool is exhausted, `roll` re-offers the whole eligible pool,
taken ids included. A harness model that wants "this effect is never offered" must
filter the *cards*, not only the taken set -- the first draft of the no-Banked-Entropy
run leaked exactly this way at entropy 51-60 and reported the wrong thing.

**Every new multiplied attribute change is `ADD_MULTIPLIED_TOTAL`**, for the reason
Embrace the Moon established: a product cannot reach zero, and three of these
attributes have a dangerous floor (`ATTACK_SPEED` 0 is unrecoverable, `ATTACK_DAMAGE`
0, `GRAVITY` below 0). The two deliberate zeros are Grounded (`JUMP_STRENGTH` x0 --
cannot jump, `STEP_HEIGHT` untouched) and Stormstride (`FALL_DAMAGE_MULTIPLIER` x0 --
immunity), and both are the attribute's harmless side.

### Two findings from the survival-batch revision that generalise
*(Derivations, tables and javap evidence are in the `entropy-effects` skill, under
Slippery Grip and Phoenix Chambered Heart. These are here because they are not
really about those effects.)*

**1. Grant real vanilla `MobEffectInstance`s rather than imitating them.** Phoenix
Chambered Heart's death save grants Regeneration/Health Boost/Absorption X instead
of setting a health number: **+40.0 max health, 40.0 absorption granted filled,
1.0 HP healed every tick**. The part that generalises is **expiry** —
`LivingEntity.refreshDirtyAttributes()` → `onAttributeUpdated` clamps health and
absorption down when their maxima fall, so **there is no mod-side timer and
nothing to clean up**, and the grants compose with the permanent `MAX_HEALTH`
effects because each modifier carries its own `Identifier`. A hand-rolled version
would have had to get all of that right by hand.

**1b. Changing an attribute is not the same as changing a mechanic — sweep for
every branch that grants the same thing.** Slippery Grip halved sprint speed
through `MOVEMENT_SPEED` and shipped; sprint-jumping ignored it almost entirely.
No injection was broken. Vanilla rewards sprinting in **three** independent
places, and the attribute is only one: `jumpFromGround` adds a **flat 0.2
blocks/tick** forward impulse that reads no attribute, and
`Player.getFlyingSpeed` returns `0.02 -> 0.025999999`. The second is the one that
matters most, because `getFrictionInfluencedSpeed` is
`onGround() ? getSpeed() * ... : getFlyingSpeed()` — **while airborne
`MOVEMENT_SPEED` is not consulted at all**, so for the whole of every jump the
compensator was inert rather than merely outvoted. Measured, the curse's sprint
was 2.16 b/s on the ground and **6.33 b/s while jumping — faster than walking**,
i.e. inverted into a reason to sprint.

This is a **fourth** failure mode alongside the three above, and the diagnostic
that finds it is not a log: it is `javap | grep isSprinting` (or whatever the
condition is) across the *whole* movement path, before writing anything. The fix
generalises too — scale **every** branch by one shared factor read from the live
value, never a second constant. Vanilla's horizontal movement is linear and
homogeneous in (ground accel, air accel, impulse), so one factor scales every
sprinting motion by exactly that factor and preserves vanilla's own internal
ratios (sprint-jumping stays worth the same 27% over flat sprinting).

**1c. An entity query is O(entities); a block sweep is O(volume).** Danger Sense's
32-block radius is a 274,625-position box — 56x Green Thumb's — and is nearly free,
because `getEntitiesOfClass` is served by entity section storage. Never reason
about a proximity effect's cost from its radius without first asking which of the
two it is. Corollary: the query is a *box* and effects are *spheres*, so a missing
`distanceToSqr` filter silently leaks the range by 73% (`r × √3`).

**1d. A tick-driven effect must model its SAMPLING POINT, not the idealised event
order.** Double Jump shipped with a green harness that fed a state
`END_CLIENT_TICK` can never observe: `aiStep` calls `jumpFromGround` at offset 460
but `travel`/`move` — which writes `onGround` — at 615, so on the jump tick
`onGround()` already reads false. The logic was right and wrong in place. Establish
what your hook observes relative to the vanilla code you care about **by offset**,
then test that order. (Fifth failure mode; unlike the others it is not about mixins.)

**1e. A mob's ground acceleration is its `MOVEMENT_SPEED` SQUARED, and its real
`FOLLOW_RANGE` is not the attribute's default.** `Mob.setSpeed(f)` also calls
`setZza(f)`, so a mob's forward input is its speed rather than a player's
normalised 1.0 — read a creeper's 0.25 the player way and you overstate it 4x.
Separately, `Attributes.FOLLOW_RANGE` defaults to 32.0 but
`Mob.createMobAttributes()` overrides it to 16.0. **Always read a mob's attributes
from `DefaultAttributes.getSupplier(EntityType.X)`, never from the attribute.**
Spawning anything also means reusing `SafeSpawn` — see `entropy-effects`.

**1f. The component you can test is not the component that breaks.** Unstable and
Creeper Magnet shipped with the cadence asserted over 200 consecutive cycles and
failed in play as "fired once, then silence" — the schedules were perfect and
`SafeSpawn` was returning null on three triggers in four, because every line of it
needed a `ServerLevel` and none of it was harness-reachable. **Split a scheduled
effect's pure decisions out as Minecraft-free statics so they can be driven, and
make every failure path name its own cause in the log** — the diagnosis here
needed the world save's heightmap only because the log said *that* it failed and
not *why*. See `entropy-effects`.

**1g. Model a mechanic in the quantity the GAME uses, and log what shipped.**
Unstable's spawn band was measured horizontally while vanilla's explosion damage
reads the 3D distance and discards anything past `2 * radius` — so a "5-7 block"
TNT could sit 10.63 blocks away, and 27.6% of spawns did literally nothing. Its
damage table also assumed full exposure, when `ServerExplosion.getSeenPercent`
multiplies `impact` by an occlusion fraction that reaches 0 in ordinary terrain.
**Both drive `impact` to 0, and the formula's trailing `+1` then IS the result —
1.0 damage, which is exactly what got reported.** Only failures were logged, so
there was no record of the distance actually achieved; a tuned number never
compared against what shipped is a number nobody is checking. See
`entropy-effects`.

**1h. Idempotency for an ENTITY-SPAWNING effect is a different property.** Every
effect before the companion cluster rebuilt *derived* state, so "apply ten times,
assert the value didn't move" was the test. Companions are *world state that
already exists*: re-running `apply` is fifteen more wolves. The careful-looking fix
— record UUIDs, resolve them, top up the shortfall — is a bug, because
`ServerLevel.getEntity(UUID)` only finds **loaded** entities, so a player logging in
far from their pack gets a fresh set every relog. **Spawn only on
`EffectContext.isFreshPick()`**, which makes "no duplicates" structural rather than
dependent on a lookup succeeding. See `entropy-effects`.

**1t-1y. Three findings from the Tier 2 combat batch, all in `entropy-effects`.** The
damage-DEALT hook is not the damage-taken hook reversed — only
`CombatTracker.recordDamage`'s argument, inside `actuallyHurt`, is the post-mitigation
number. Vanilla's only true-damage precedent is **sonic boom, not the void**:
`#bypasses_enchantments` has exactly one entry, so void damage is still reduced by
Protection. And `LivingEntity.INVULNERABLE_DURATION` puts a **10-tick floor** under any
effect that promises two hits — closer than that and the second is discarded silently.

**1af/1ag. NO attribute value can immobilise a player, and the lock belongs on the
CLIENT.** `MOVEMENT_SPEED`'s floor really is 0.0 and Slowness 6 reaches it — that is not
the obstacle. A player at zero still jumps and bunny-hops, because `getFlyingSpeed`
(hardcoded `0.02`/`0.026`), `jumpFromGround`'s flat `+0.2` sprint impulse and
`JUMP_STRENGTH` read no `MOVEMENT_SPEED` at all. Use **`Player.isImmobile()`**, vanilla's
own lock: it zeroes `jumping`/`xxa`/`zza` in `aiStep` between `applyInput` (218) and both
consumers (460, 516), which is a **movement-only** lock — attack/mine/interact run off a
different path entirely. It must be **client-side**: `ServerPlayer` never writes those
fields, and vanilla's own `handleMovePlayer` sleeping branch is only a generous
snap-back backstop behind the client lock. See `entropy-effects` 1af-1ah, including why
"blind for the whole 80-tick window" has to be granted as **101**.

**1ac/1ad. TWO ways to ship a cue the TARGETED player never sees, with a green build.**
Both were hit on Earthquake's particles; both are in `entropy-effects`, flagged. **A
`levelEvent` `data` int is an untyped per-event encoding** — for `PARTICLES_SMASH_ATTACK`
it is very nearly a literal particle count, and shipping `2` where vanilla's own caller
passes **750** rendered three particles, two of them 3.5 blocks away. Read the client's
`switch` case for the units *and* vanilla's caller for the scale; the second is the one
that catches it. Separately, **`levelEvent` and `playSound` both take a player to
EXCLUDE** as their first argument (`PlayerList.broadcast`: `if (player == except)
continue`), because vanilla's usual caller is a client-predicted action. Nothing a mod
schedules server-side is predicted, so **it must be `null`** — passing the affected
player delivers the cue to every bystander and never to them. `levelEvent`'s 3-arg
overload is safe by construction; **`playSound` has no safe overload.** Regression-tested
by `Checks.methodPushesExplicitNull`, which decodes bytecode rather than scanning it.

**1aj-1am. Adding a goal is not the inverse of vetoing one, and a MISSING attribute is not
a zero.** Beast Whisperer's shape does not transfer to Beast Wrath: vetoing a goal that has
already resolved a target needs only a predicate, while *adding* aggression needs the goals
to exist, an attribute they can read, and an install point. `ATTACK_DAMAGE` is absent from
`LivingEntity`/`Mob`/`Animal`'s suppliers alike, so `getAttribute` returns **null** (no
instance for `addOrUpdateTransientModifier` to touch) and `getAttributeValue` **throws** —
and `Mob.doHurtTarget` reads it first thing, so an armed cow without it crashes the tick.
See `entropy-effects` 1aj-1am, including why the install point is `Mob`'s constructor
rather than `registerGoals`.

**1ar-1aw. To change what a block PLACEMENT writes, modify the argument at `place`'s one
`placeBlock` call — never `getPlacementState`** (`StandingAndWallBlockItem` overrides it and
never calls super, so torches, signs and banners would silently escape). Replacing the state
*before* `setBlock` means the original block entity is never created, so there is nothing to
destroy; a chest item carries no contents, and the only real casualty is a **shulker box**,
whose contents live in the item. Separately: **item components are datapack-bound, so a
harness cannot construct an `ItemStack` at all** — design item predicates to take the
component value, not the stack. See `entropy-effects` 1ar-1aw.

**1ax/1ay. A BEFORE hook is invisible to the SECOND cell a placement writes, and "has a
golden equivalent" is a registry question.** Doors, beds and double plants write their other
half from `setPlacedBy`, which `place` reaches at offset 171 — *after* the `@ModifyArg` at 63
— and dispatches on the block that reached the world, so a gold state means gold's empty
`setPlacedBy` runs and the second cell is **never written**: one gold block where two belong,
with nothing in the log. Those three families (and only those — `PitcherCropBlock`'s override
is a bare `return`) get a scoped AFTER exception. Separately, the gold-material blocks that
preserve a *function* a gold block would destroy are three, not two: pressure plates, rails,
and **`GOLDEN_DANDELION`**, which only exists in this version. See `entropy-effects` 1ax-1ay.

**1az-1bb. `ADD_MULTIPLIED_BASE`'s "base" INCLUDES the `ADD_VALUE` pass — this file's own
description of it was wrong twice.** `calculateValue` is `e += d * amount` where `d` is base
*plus every `ADD_VALUE` modifier*, so a weapon is already folded in and **for a single modifier
BASE and TOTAL are numerically identical**. The real difference is stacking (additive vs
product), which is the `GRAVITY` argument on a new attribute. Separately: block friction is one
local in `travelInAir` with **two** consumers — the acceleration *and* the decay — and changing
only the first gives a sluggish player rather than a sliding one. See `entropy-effects` 1az-1bh,
including why `@ModifyVariable` is the chainable shape when two sides share a target.

**1an-1aq. FISH ARE NOT `Animal`, and an owner you have to RESOLVE is an owner you can
lose.** `Cod -> AbstractFish -> WaterAnimal -> PathfinderMob` never passes through `Animal`,
so a second attribute injection was needed; `Squid.travel(Vec3)` discards its argument
entirely, so no navigation-driven goal can move a squid and it is excluded rather than
faked; and the aquatic melee precedent is **Dolphin** (stock `MeleeAttackGoal`) not Guardian
(a custom laser goal). For "is this mob mine", use `EntityReference.matches` — a bare UUID
compare — never `OwnableEntity.getOwner()`, which resolves through the level and would read
an owner in an unloaded chunk as *no* owner. See `entropy-effects` 1an-1aq.

**1z. The squared speed rule (1e/1l) is a MOB rule — it does NOT apply to players.**
A mob's forward input is its own speed value (`Mob.setSpeed` also calls `setZza`); a
player's comes from `ClientInput` as a normalised 1.0, so player ground speed is
**linear** in `MOVEMENT_SPEED`. Applying the square to a player effect is wrong by
nearly half. See `entropy-effects` for that, for Blindness's 20-tick fade floor, and
for `DUST_PILLAR` as vanilla's own ground-shatter particle.

**1i. `moveTo(Entity, speed)` has NO stop distance -- it paths to the target's own
block.** It is `createPath(entity, 1)`, so a "follow when further than 6" loop still
delivers the follower to within a block of you; the threshold gates only *when a
path is issued*, not where it ends, and nothing stops a path already running. Any
standoff behaviour must navigate to a computed point on a ring and call
`navigation.stop()` on arrival. See `entropy-effects` for the companion hold bands
and the Audience state machine.

**2. A mixin's *shape* is part of its correctness when two sides share a target.**
Slippery Grip's two mixins used to be `@ModifyVariable`s that both forced
`setSprinting`'s argument false, which chained safely **only because both halves
forced the same value**. Making each half *add or remove* an attribute modifier
destroyed that: the common mixin runs on the client too (where `EffectHooks`
answers "no effect" by design) and would delete what the client half just added,
with the winner decided by injection order. **Rule: when a common and a client
mixin target one method, scope each to the side it is the authority for** — here
`player.level() instanceof ServerLevel` and `instanceof LocalPlayer` — so exactly
one ever acts. This failure mode is invisible to the build.
