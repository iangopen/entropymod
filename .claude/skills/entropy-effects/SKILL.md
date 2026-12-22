---
name: entropy-effects
description: Verified per-effect implementation findings for Entropy Mod — attribute clamps and their floors, the javap-verified mixin target table, the @Shadow inherited-field crash trap, and the full tuning derivation for every shipped effect (Clumsy Digger durability, Bad Reputation pricing, Green Thumb intervals, Giant Size, Embrace the Moon physics, Phoenix Chambered Heart, Slippery Grip, Slashed Pockets). Read this before implementing, tuning, renaming or debugging any specific effect, and before writing any new mixin.
---

# Entropy Mod — per-effect implementation findings

> **Cross-references.** This content was split out of the root `CLAUDE.md`.
> References below to "Part 0", "Part 1", "Part 2" and the mapping table point at
> the root `CLAUDE.md`; references to "Open Question N" and the run lifecycle
> point at the `entropy-design` skill.

Every number here was verified by running it or by reading bytecode, not inferred
from docs or memory. **Do not re-derive these from scratch and do not "simplify"
them** — several are deliberately non-uniform, and the reasons are recorded inline.

### The Tier 1 content batch — 34 effects, first real content
Originally ten GOOD and ten BAD, all permanent, all entropy 0-25; this replaced
the original 11 placeholder stubs. **It is a baseline, not the finished game** —
Tiers 2-4 and the odd/signature effects still slot in the same way.

**The movement/physics batch added three more** (`moon_walker`, `leaden_legs`,
`stone_feet`) and **the mixin cluster added five** (`magnetic_boots`,
`frost_walker_innate`, `iron_will`, `beast_whisperer`, `exposed`),
and the crop/event/meta session added six more (`green_thumb`, `second_guess`
GOOD; `blight_touched`, `leaky_pockets`, `clumsy_digger`, `bad_reputation` BAD),
bringing the registry to **34: 17 GOOD, 17 BAD** — symmetric again. See "Movement
and physics attributes", "The mixin cluster" and the crop/villager/Second Guess
sections below for the verification behind them.

**`heavy_footsteps` was renamed to `exposed`** once its real mechanic was
understood (it cancels sneaking rather than extending mob range). The id changed,
so a save from before the rename carries an effect id this build no longer
defines — that is handled the same way as any other unknown id: skipped with a
warning at load, rest of the run intact.

Eighteen are pure `AttributeEffectBehavior` subclasses (including
`magnetic_boots`, via a mod-registered attribute). Nine need a mixin, because no
vanilla attribute covers them: hunger rate, incoming damage, XP gain, water
freezing, projectile knockback, footstep volume, mob detection range, and animal
fleeing. Two more — `green_thumb` and `blight_touched` — need **neither**: both
are tick services driven from `ServerTickEvents.END_SERVER_TICK`, each having
started life on a mixin and outgrown it. That is now an established third shape
alongside attribute and mixin, and it is the right one whenever the effect is a
schedule or a per-player world query rather than a value vanilla already computes.

**Two effects were originally specced as "custom hook" and are attributes
instead**, which is strictly better and worth knowing before someone "fixes" it:

- **Featherlight / Glass Jaw** use `FALL_DAMAGE_MULTIPLIER` (base 1.0), not a
  damage event.
- **Efficient Miner / Dull Blade** use `BLOCK_BREAK_SPEED` (base 1.0), not a
  block-break-speed hook. This one matters for correctness, not just tidiness:
  the attribute is client-syncable, so the block-cracking animation matches the
  server. A server-only mixin would have desynced the visual from the real
  break time.

Five effects from the old stub set were **dropped**, not ported, because they
don't fit the permanent model or need work beyond this session: `field_repair`
(was duration-0, one-shot — has no home now), `prospectors_eye` (needs a
client-side block-glow renderer), `foggy_head` (FOV is client-side), `night_owl`
(fine as a permanent effect, just not in the specced 20), and `butterfingers`.
All are reasonable to re-add later as proper permanent effects.

#### Attribute clamps — javap-verified, do not re-derive from memory
These were checked by running the real `RangedAttribute` instances, not read
from a wiki. The floors are the part that matters.

| Attribute | default | min | max |
|---|---|---|---|
| `MAX_HEALTH` | 20.0 | **1.0** | 1024.0 |
| `ATTACK_SPEED` | 4.0 | **0.0** | 1024.0 |
| `ATTACK_DAMAGE` | 2.0 | 0.0 | 2048.0 |
| `MOVEMENT_SPEED` | 0.7 | 0.0 | 1024.0 |
| `LUCK` | 0.0 | **-1024.0** | 1024.0 |
| `FALL_DAMAGE_MULTIPLIER` | 1.0 | 0.0 | 100.0 |
| `BLOCK_BREAK_SPEED` | 1.0 | 0.0 | 1024.0 |
| `GRAVITY` | 0.08 | **-1.0** | **1.0** |
| `JUMP_STRENGTH` | 0.41999998688697815 | **0.0** | 32.0 |
| `ENTITY_INTERACTION_RANGE` | 3.0 | 0.0 | 64.0 |
| `BLOCK_INTERACTION_RANGE` | 4.5 | 0.0 | 64.0 |
| `SAFE_FALL_DISTANCE` | 3.0 | -1024.0 | 1024.0 |

- **`MAX_HEALTH` floors at 1.0, not 0.** `sanitizeValue(-5)` and
  `sanitizeValue(0)` both return `1.0`. Max health can never be driven to zero
  by stacked penalties — the worst case is half a heart. This is why
  `brittle_bones` is safely `counterplay = true`.
- **Lowering max health does NOT lower current health automatically.** A player
  at 20/20 becomes 20/16 and displays more hearts than they have until something
  calls `setHealth`. `BrittleBonesBehavior.afterApply` clamps it explicitly.
  Any future max-health penalty must do the same.
- **`ATTACK_SPEED` floors at 0.0, and 0 is unrecoverable** — the attack cooldown
  would never refill. `-20%` of base lands at 3.2, nowhere near it, and
  no-repeat prevents stacking. Check any future attack-speed penalty against
  this floor.
- **`ATTACK_DAMAGE` floors at 0.0 and the player's base is only 1.0**, so
  `weak_grip` (-2) reduces *bare-handed* attacks to 0 damage. Weapons add their
  own modifier and stay positive. That is an intended consequence with obvious
  counterplay (carry a weapon), not an oversight.
- **`LUCK` is the one attribute with real negative headroom** (min -1024), so
  `unlucky` needs no floor handling at all.
- `ATTACK_DAMAGE` is **not client-syncable** — the client tooltip won't reflect
  `steady_hands` / `weak_grip` even though the server applies them.

#### Movement and physics attributes — verified, read this before guessing again
The movement batch (`moon_walker`, `leaden_legs`, `stone_feet`) had to establish
whether gravity, jump and item-pickup range are attribute-driven **for players**
in 26.1.2. They were checked in bytecode and against the live registry, not
assumed — and the three answers are not the same answer, which is the point of
recording them.

- **`GRAVITY` is real and player-applicable.** Granted by
  `LivingEntity.createLivingAttributes()` (so every living entity has it, players
  included), and it is genuinely the value physics uses:
  `LivingEntity.getDefaultGravity()` is literally
  `getAttributeValue(Attributes.GRAVITY)`, and `Entity.applyGravity()` subtracts
  that from vertical motion every airborne tick. No motion mixin needed.
- **`JUMP_STRENGTH` is real and player-applicable — the horse association does
  NOT hold here.** `LivingEntity.getJumpPower(float)` is
  `getAttributeValue(JUMP_STRENGTH) * scale * getBlockJumpFactor() +
  getJumpBoostPower()`, and **neither `Player`, `Avatar` nor `ServerPlayer`
  overrides `getJumpPower`** — `ServerPlayer.jumpFromGround` calls `super` and
  only adds the jump stat and food exhaustion. This was the finding most likely
  to have gone the other way; it did not.
- **There is NO item-pickup-range attribute, and `INTERACTION_RANGE` is not it.**
  `ENTITY_INTERACTION_RANGE` / `BLOCK_INTERACTION_RANGE` feed exactly two
  methods, `Player.entityInteractionRange()` and `Player.blockInteractionRange()`
  — attack and use *reach*. Item pickup is a **separate, hardcoded** mechanic:
  `Player.aiStep()` collects with `getBoundingBox().inflate(1.0, 0.5, 1.0)`,
  literal constants in the bytecode, and `ItemEntity.playerTouch` reads no
  attribute and no range at all. Experience orbs come out of the same inflated
  box. **Do not reach for `INTERACTION_RANGE` to implement a magnet effect — it
  will change reach and not pickup.**

**`GRAVITY`'s floor is dangerous in a way `MAX_HEALTH`'s is not.** It clamps to
`[-1.0, 1.0]`, so unlike max health — whose 1.0 floor makes over-stacking
harmlessly bottom out — driving gravity to `0` leaves the player floating with no
way down, and **negative gravity is legal** and launches them upward permanently.
`JUMP_STRENGTH` floors at `0.0`, i.e. cannot jump at all. Neither is reachable
today because no-repeat prevents a second gravity or jump effect, but any future
tier that adds one **must** be checked against these floors rather than assumed
safe by analogy with the health case.

**Jump apex is not linear in jump strength — it goes as the square of velocity.**
Simulating the real per-tick integration (apply gravity, integrate, apply the
0.98 air drag) against vanilla's 0.42 / 0.08 reproduces the known 1.2522-block
jump, which is what validates the model. Against that:

| effect | apex | clears a 1-block ledge? |
|---|---|---|
| vanilla | 1.2522 | yes |
| Moon Walker, -30% gravity | 1.6573 | yes (clears 1.5) |
| Leaden Legs, +40% gravity | 0.9804 | **no — 2% short** |
| Stone Feet, -40% jump | 0.5140 | **no** |

**Both BAD effects currently block 1-block jumps, and the thresholds are cliffs,
not gradients.** For gravity the break point is between +35% (1.0037, clears) and
+40% (0.9804, does not). For jump strength it is between -10% (1.0474, clears)
and -15% (0.9465, does not) — because of the squaring, jump strength is far more
sensitive than it looks. `STEP_HEIGHT` is untouched, so slabs and stairs still
auto-step and the world stays traversable via ramps; that is why both stay
`counterplay = true`. Ship values are the specced -30/+40/-40. If they read as
broken rather than heavy in play, +30% gravity and -10% jump are the tunings that
keep the effect while preserving normal traversal.

**Leaden Legs and Stone Feet are genuinely different mechanics**, despite both
shortening a jump — worth stating because the obvious "simplification" is to
merge them. Gravity applies every tick in *both* directions, so Leaden Legs also
makes the player fall faster, hit terminal velocity sooner and accumulate fall
distance faster, interacting with fall damage and water landings. Stone Feet
changes only the initial upward impulse and leaves falling byte-identical to
vanilla. Confirmed in bytecode: `JUMP_STRENGTH` is read once, in
`getJumpPower(float)`; `GRAVITY` is read in `getDefaultGravity()` and consumed by
`applyGravity()` on every airborne tick.

#### The original three mixins
`EffectHooks` is the single door between mixins and run state. Mixins are the
most fragile code here, so each is one line: they compute nothing and decide
nothing, they just multiply by what `EffectHooks` returns.

- `PlayerExhaustionMixin` → `Player.causeFoodExhaustion`. **Targets `Player`,
  not `FoodData`**: `FoodData.addExhaustion(float)` holds no reference to the
  player it belongs to, so a mixin there could not tell whose hunger it was.
- `LivingEntityDamageMixin` → `LivingEntity.hurtServer`, HEAD, so the multiplier
  lands *before* armour and enchantments and composes with them multiplicatively.
  The `instanceof Player` guard is load-bearing: `hurtServer` runs for every mob.
- `PlayerExperienceMixin` → `Player.giveExperiencePoints`. Uses
  `EffectHooks.scaleAmount`, which **rounds rather than truncates** — `(int)(1 *
  1.5f)` is 1, so Fast Learner would do nothing at all for the very common 1-XP
  orb.

`EffectHooks` never throws and never returns null; every path falls back to
`1.0f`. An exception escaping a mixin surfaces as a crash blaming vanilla rather
than this mod. It also returns `1.0f` client-side, where the acquired set does
not exist — the `instanceof ServerLevel` check is what makes the mixins safe on
both sides.

### The mixin cluster — 5 effects, 8 more mixins, all targets javap-verified
This session added `magnetic_boots`, `frost_walker_innate`, `iron_will`,
`beast_whisperer` (GOOD) and `exposed` (BAD). **All five shipped**; two
had their implementation route changed by what the investigation found, and those
changes are the valuable part of this record.

Mixin target names are far less guessable than attribute names, and three of the
findings below contradict what the obvious approach would have been. Read this
before writing another mixin.

#### Verified mixin targets

| Mixin | Target | Kind |
|---|---|---|
| `PlayerAttributesMixin` | `Player.createAttributes()` | `@Inject` RETURN |
| `PlayerItemPickupMixin` | `Player.aiStep()` → `AABB.inflate(DDD)` | `@Redirect` |
| `LivingEntityFrostWalkerMixin` | `LivingEntity.onChangedBlock(ServerLevel, BlockPos)` | `@Inject` TAIL |
| `LivingEntityKnockbackMixin` | `LivingEntity.hurtServer` → `knockback(DDD)V` | `@Redirect` |
| `EntityStepSoundMixin` | `Entity.playStepSound` → `playSound(SoundEvent,F,F)` | `@Redirect` |
| `LivingEntityVisibilityMixin` | `LivingEntity.getVisibilityPercent(Entity)` | `@Inject` RETURN |
| `PanicGoalMixin` | `PanicGoal.shouldPanic()` | `@Inject` RETURN |
| `AvoidEntityGoalMixin` | `AvoidEntityGoal.canUse()` | `@Inject` RETURN |
| `ServerPlayerJumpMixin` | `ServerPlayer.jumpFromGround()` | `@Inject` TAIL |
| `ItemStackDurabilityMixin` | `ItemStack.hurtAndBreak(I,ServerLevel,ServerPlayer,Consumer)` | `@ModifyVariable` |
| `VillagerPricesMixin` | `Villager.updateSpecialPrices(Player)` *(private)* | `@Inject` TAIL |

**Compiling proves nothing about a mixin.** Injection targets resolve at runtime,
so a wrong name or descriptor builds green and fails when the game loads. Verify
targets against the jar instead — for a `@Redirect`, confirm the exact
`owner.name:descriptor` string appears *inside the enclosing method*:

```bash
javap -p -c -cp <deobf jar> net.minecraft.world.entity.LivingEntity \
  | awk '/^  [a-zA-Z<@].*\(.*\);$/ { inm = (index($0,"hurtServer(")>0) } inm' \
  | grep -F "Method knockback:(DDD)V"
```

#### Frost Walker is DATA, not Java — the biggest surprise here
**`FrostWalkerEnchantment` does not exist.** The
`onEntityMoved(LivingEntity, Level, BlockPos, int)` that every older guide hooks
is gone. Frost Walker is a **data-driven enchantment**:
`data/minecraft/enchantment/frost_walker.json` declares a
`minecraft:location_changed` effect of type `minecraft:replace_disk` (radius 3 at
level 1, +1/level, clamped 16; 1 block high at offset `(0,-1,0)`; replaces water
with `frosted_ice[age=0]` where the block above is air and the spot is
unobstructed; fires a `block_place` game event; requires on-ground and not
riding).

So there is no Java method to hook and nothing to copy. `LivingEntityFrostWalkerMixin`
instead resolves **vanilla's own enchantment** out of the registry and calls
`Enchantment.runLocationChangedEffects(...)` on it, which evaluates the real
conditions and applies the real effect. A datapack that retunes Frost Walker
retunes this effect too, for free.

- The trigger is `LivingEntity.onChangedBlock(ServerLevel, BlockPos)` — that is
  the method which calls `EnchantmentHelper.runLocationChangedEffects`, i.e.
  vanilla's own schedule for this.
- `runLocationChangedEffects` needs an `EnchantedItemInUse`, but **`ReplaceDisk.apply`
  never reads that parameter** — verified in its bytecode, which never loads the
  slot. `ItemStack.EMPTY` in the feet slot is therefore a faithful stand-in for
  "no boots", which is the whole point of the effect.
- **The general lesson:** when a vanilla mechanic seems to have lost its class,
  check `data/minecraft/...` in the jar before concluding it was removed. Several
  systems moved from code to data in this era.

#### General mobs cannot hear — Heavy Footsteps' scope was redirected
Part (b) of Heavy Footsteps ("mobs notice you from farther away") was specced as
sound-driven. **It cannot be**, and this was the brief's stop condition firing:

- **`Sensing`, the mob perception class, has exactly one query:
  `hasLineOfSight(Entity)`.** There is no hearing, no noise radius, and nothing in
  ordinary hostile AI that reacts to footsteps.
- The only sound-driven perception in the game is the vibration/sculk system
  (Warden, sculk sensors), which reacts to game events. Wiring footsteps to that
  would have covered *one mob*, not "mobs" — a fake version of the effect.

What *does* exist is a general **detectability multiplier**.
`TargetingConditions.test` — the shared gate behind essentially every hostile
targeting goal — computes effective range as
`target.getVisibilityPercent(attacker) * range`, floored at 2. And
`LivingEntity.getVisibilityPercent` is **the same lever vanilla uses for
sneaking**: crouching returns `0.8`, i.e. mobs notice you from 20% closer.

So part (b) ships through that value, which is general across mob AI and composes
with sneaking and armour invisibility instead of overriding them. **It is
honestly not sound propagation.**

**Then in-game testing corrected it a second time, and this is the durable
finding:** a zombie (follow range 35) still acquired the player at 35 blocks with
the multiplier at 1.35, when 47.25 was expected. The cause is an asymmetry in
vanilla:

| step | method | uses visibility? |
|---|---|---|
| acquisition | `TargetingConditions.test` | **yes** — `max(followDistance * visibilityPercent, 2.0)` |
| retention | `TargetGoal.canContinueToUse` | **no** — `distanceToSqr > followDistance²`, raw |

A target acquired beyond the raw follow distance is dropped again immediately, so
**`getVisibilityPercent` can only ever REDUCE effective detection range, never
extend it.** That is exactly why vanilla only ever uses values ≤ 1.0 (sneaking's
0.8, invisibility's armour fraction). Anything above 1.0 is silently discarded.

Consequences, now reflected in the code:

- The multiplier is **1.25**, the exact inverse of sneaking's 0.8, so
  `0.8 × 1.25 = 1.0`: the curse *cancels the sneaking discount* rather than
  punishing the attempt. It is also the **saturation point** — standing behaviour
  is identical for every value ≥ 1.0 (the retention cap), and sneaking behaviour
  is identical for every value ≥ 1.25. Values above it do nothing at all.
- The description was factually wrong and is now "sneaking no longer hides you
  from mobs" rather than "mobs notice you from farther away".
- **Correction to a claim made here earlier: footstep volume does NOT widen the
  audible radius.** `SoundEvent.getRange(volume)` is
  `volume > 1.0f ? 16.0f * volume : 16.0f`, and footsteps are ~0.15 (0.375 at the
  2.5x multiplier) — far below the threshold. Louder, same 16-block radius.
  Widening it would need >6.7x. Note also `Player` overrides `playStepSound` and
  only falls through to `Entity`'s implementation on ordinary ground.

#### "Fleeing" is exactly two mechanisms, both generic — Beast Whisperer
The scope worry was per-species AI patching. It is not needed:

- **`PanicGoal.shouldPanic()`** is
  `mob.getLastDamageSource() != null && ...is(<tag>)`. Keyed on the damage
  *source*, so the attacker is reachable via `getEntity()` and the suppression can
  be scoped to one player. Every panicking mob inherits this one class.
  **Target `shouldPanic`, not `canUse`** — `canUse()` is
  `shouldPanic() || mob.isOnFire() || ...`, so cancelling there would also stop a
  burning animal running for water.
- **`AvoidEntityGoal`** is one generic class parameterised by the type to avoid,
  not a per-species reimplementation. `canUse()` resolves the nearest match into
  the protected `toAvoid` field, so a single mixin covers fox, ocelot and anything
  added later. Gate on the resolved target and rabbit-flees-wolf stays untouched.
  Inject at RETURN, not HEAD — `toAvoid` is only populated during `canUse`.

#### Iron Will: why the call site, and why explosions were never at risk
`LivingEntity.knockback(double, double, double)` **receives no `DamageSource`**,
so a mixin on that method could only ever be blanket knockback immunity.
Redirecting the call *inside* `hurtServer` puts the source in scope — a redirect
handler may capture the enclosing method's parameters after its own.

The three-way split was verified against the shipped tags, not assumed:

- `is_projectile` = arrow, trident, mob_projectile, unattributed_fireball,
  fireball, wither_skull, thrown, wind_charge.
- **`no_knockback` already contains `explosion` and `player_explosion`**, and the
  redirected call sits inside the branch that tag excludes. Explosion shove is
  applied by the explosion itself and never passes through here — so explosions
  are safe *by construction*, not merely by the gate.
- Melee (`player_attack` / `mob_attack`) is in neither tag, so it reaches the
  redirect and passes straight through.

**Known limit, deliberately not hidden:** Punch-enchantment knockback is applied
by a separate call and is *not* suppressed. A Punch bow still moves the player.

#### `@Shadow` does NOT resolve inherited fields — the crash-on-launch trap
**This is a different failure mode from the subclass-override trap below, and it
fails in the opposite direction: it does not silently do nothing, it hard-crashes
the game on every world launch.** It compiled green and shipped.

```
InvalidMixinException: @Shadow field keyPresses was not located in the target
class net.minecraft.client.player.KeyboardInput. No refMap loaded.
```

**The real hierarchy, javap-verified:**

| Class | Declares |
|---|---|
| `ClientInput` | `public Input keyPresses`, `protected Vec2 moveVector`, `tick()`, `getMoveVector()`, `hasForwardImpulse()`, `makeJump()` |
| `KeyboardInput extends ClientInput` | `private final Options options`, `calculateImpulse(ZZ)F`, `tick()` — **and no fields the mixin wanted** |

So **both** shadowed fields were wrong, not just the one named in the crash;
the exception simply reports the first failure and aborts. An earlier note in
this file said `moveVector` lives on `ClientInput` "specifically", implying
`keyPresses` did not — **that was wrong, they are both on `ClientInput`.**

**The rule, read out of Mixin's own source rather than inferred from the message:
`@Shadow` on a *field* resolves only against fields declared directly in the
target class, and never walks the superclass chain.**
`MixinPreProcessorStandard.attachFields` → `MixinTargetContext.findField` →
`TargetClassContext.findAliasedField`, whose entire search is
`for (FieldNode target : this.classNode.fields)` over the target's own declared
fields. There is no traversal parameter and no inherited case. (`@Shadow` on
*methods* is not the same — don't generalise this to methods.)

**The fix: declare the mixin as extending the target's actual superclass.**

```java
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {   // no @Shadow at all
```

Mixin explicitly supports this. `MixinInfo.Standard.validate` takes an early
`continue` when the mixin's `superName` equals the target's superName — the
fully-attached case, not even flagged "detached". The fields then work by plain
Java inheritance with no annotation involved, which **also solves the
cross-package `protected` problem** that made `moveVector` awkward in the first
place: a subclass may touch a protected member through its own `this` from any
package, whereas a cast to the target type cannot.

Verified end to end in bytecode rather than assumed: javac emits
`PUTFIELD KeyboardInputMixin.moveVector` (its own class as owner — the normal
encoding for inherited field access), and `MixinTargetContext.transformFieldRef`
rewrites exactly that case to the target, yielding
`PUTFIELD KeyboardInput.moveVector` in the merged method. JVM resolution walks up
to `ClientInput`, and the access is legal because the merged code lives in
`KeyboardInput` — same package as the protected field.

**Why the two working `@Shadow` fields in this project were never affected:**
`AvoidEntityGoal.toAvoid` and `PanicGoal.mob` are both declared **directly on
their mixin's target class**. That is the only configuration that works. Before
adding a `@Shadow` field, confirm the declaring class with `javap` and target
that class, or extend it.

**"No refMap loaded" is benign here and is not a second problem.** It is only a
status string appended to the message by `context.getReferenceMapper().getStatus()`.
`CameraMixin` applied successfully at `14:36:27` in the very same launch that
crashed on `KeyboardInputMixin` at `14:36:43`, under identical refmap conditions —
which proves the refmap situation is not broken. A Loom dev run uses named
mappings at runtime, so mixin names match source directly and no refmap is
needed. **Do not chase it.**

#### Blight Touched: the trample rewrite, and the death of the shared crop hook
**The `getGrowthSpeed` hook, its mixin and its multiplier are all gone.** Green
Thumb left that hook first; Blight Touched was the last effect on it, and rather
than leave a hook returning 1.0 for nobody, `CropGrowthMixin`,
`EffectHooks.cropGrowthMultiplier`, `cropGrowthMultiplierFor` and
`MIN_CROP_MULTIPLIER` were **deleted**. Same discipline as Green Thumb's
retirement: a neutral code path can be quietly re-wired by a later session that
doesn't know why it was emptied; code that doesn't exist cannot. The harness
asserts all four absences by reflection.

The knowledge that hook produced is still worth having and is preserved below
under "Crop growth timing" — it still describes vanilla, it is what proved Green
Thumb needed a different mechanism, and it is what proved Blight Touched needed
one too. **What it no longer describes is any shipped effect.**

**Why it was replaced: the old version could not be felt.** Halving growth speed
is a shift in a probability the player never observes, over tens of minutes,
against a baseline they have no reading of — failure mode 3 from the mixin-cluster
list above, "real, but below the perceptual threshold". This is the second effect
to fail that way (Magnetic Boots at 1.5x was the first), and the pattern is worth
naming: **an effect that only changes a rate the player cannot measure is
indistinguishable from an effect that does nothing.** Prefer effects whose result
is a discrete, visible event.

**The mechanic now:** every crop the player's feet enter is replaced by a dead
bush on the spot, at any growth stage. Instant, local, visible, obviously caused
by them, and it leaves a permanent scar on the world rather than a temporary
statistical drag.

- **Scope is deliberately wide.** No radius, no ownership check, no "crops you
  planted" test — cutting across a village farm ruins the village's farm. That
  is the intended chaos.
- **It is also much cheaper than the thing it replaced.** One block-state read
  per player per tick, against Green Thumb's 4913-block sweep. No proximity
  query, because the question is only ever "what block am I in".
- Covered blocks are `CropBlock`, `StemBlock` and `PitcherCropBlock` — the same
  three the old hook reached — **plus `AttachedStemBlock`**, which the hook did
  not, so that a stem which has already fruited dies like its neighbours instead
  of standing untouched in a dead field. The fruit block itself is separate and
  is not removed.
- The crop drops nothing. It is a block replacement, not a break.

#### Dead Bush placement — the finding most likely to have gone wrong, and didn't
This was the part of the design that could have silently reverted itself, and it
verifies clean in a stronger way than expected. **Do not re-derive this from
folklore about dead bushes needing sand.**

- **There is no `DeadBushBlock` class in this version.** `minecraft:dead_bush` is
  `net.minecraft.world.level.block.DryVegetationBlock`. Grepping for the old name
  returns nothing, which reads like "the block is gone" rather than "the class was
  renamed" — the same shape of mistake as the Frost Walker and `Villager` package
  findings. Resolved via the `invokedynamic` bootstrap-method table of
  `Blocks.<clinit>`, since the registration site is a lambda:
  `javap -v -p Blocks | awk '/BootstrapMethods:/{f=1} f'`.
- Its only survival rule is `VegetationBlock.canSurvive`, which is exactly
  `below.is(BlockTags.SUPPORTS_DRY_VEGETATION)`. No light check, no water check,
  nothing else.
- **The tag chain makes this safe by construction, not by luck:**

  | tag | contents |
  |---|---|
  | `supports_dry_vegetation` | `#sand`, `#terracotta`, `#supports_vegetation` |
  | `supports_vegetation` | `#substrate_overworld`, **`minecraft:farmland`** |
  | `supports_crops` | **`minecraft:farmland`** — and nothing else |

  Every crop this effect touches requires `SUPPORTS_CROPS` beneath it, which is
  farmland alone, and farmland is inside `SUPPORTS_DRY_VEGETATION`. **So the
  ground under any crop is always ground a dead bush survives on.** More generally
  `SUPPORTS_VEGETATION ⊆ SUPPORTS_DRY_VEGETATION`, so a dead bush survives
  anywhere *any* `VegetationBlock` survives. Tag merging from datapacks is
  additive, so this cannot be narrowed by a pack either.
- It even survives the farmland being trampled back to dirt afterwards, since
  `#dirt` is in `#substrate_overworld`.
- **The one real exception is the pitcher crop's upper half**, which stands on the
  lower half rather than on the ground. A dead bush placed there would have no
  valid support and would pop off on the next update. `BlightTouchedTrample.blight`
  redirects to `pos.below()` for that case; the upper half then breaks itself for
  lack of support, which is what `setBlockAndUpdate` (flag 3, `UPDATE_ALL`) is for
  — Green Thumb's `UPDATE_CLIENTS` would not have notified it.

**World persistence needed no work and cannot be got wrong.** This is a *world*
change, not player state — the first in the project. `Level.setBlockAndUpdate`
reaches `LevelChunk.setBlockState`, which calls `markUnsaved()`, so vanilla writes
it with the chunk like any other block edit. Nothing mod-side persists it, nothing
mod-side can lose it, and it survives the mod being removed.

#### Sweeping the path, not just the feet block
A single "what block are my feet in" check per tick is right for walking (0.28
blocks/tick means three or four ticks land in the same block) and **wrong for
anything faster** — elytra, a horse, and a boat on ice all cover more than a block
per tick, so a player flying over a field would skip most of it.

`TramplePath` sweeps the segment between the previous tick's position and this
one's. It is **free of Minecraft imports**, same discipline as `CropSchedule`,
`AcquiredEffects` and `EntropyPalette`, because a gap in the sweep is invisible in
play — it just looks like a crop that happened not to be trampled — so it needs to
be harness-drivable. Three rules, all asserted:

- Standing still yields exactly one cell, not one per sample.
- A fast move yields every cell on the line, contiguous and in travel order.
- **A move of more than `MAX_SEGMENT` (16 blocks) on any axis yields only the
  destination cell.** A teleport, a portal and a `/tp` all present as an enormous
  single-tick delta, and destroying every crop on the line between two points is
  not the effect. A dimension change is treated the same way.

Sampling is at `MAX_STEP` = 0.25 blocks on the largest axis rather than an exact
voxel traversal. Stated limit: a cell clipped by less than a quarter block at a
corner can be missed. That is deliberate — the exact algorithm is several times
the code for an outcome no player can tell from a near-miss.

**Feedback:** `level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos,
Block.getId(state))` — one line, and it gives the destroyed crop's own break sound
and its own texture's break particles for free. Prefer this over hand-picking a
`SoundEvent` and a `ParticleType`.

#### Crop growth timing — derived, not measured; don't re-derive it from scratch
This is the kind of number a future balance pass would otherwise redo from
zero. The probability model below is **validated against an external known-good
figure** (vanilla row-planted wheat at ~24 minutes) and is asserted by
`./gradlew harness`.

**It no longer governs any shipped effect** — it described the retired
`getGrowthSpeed` hook, which both crop effects have now left. It is kept because
it still describes vanilla's own behaviour correctly, and because it is the
evidence that *both* rewrites were necessary rather than merely preferred: it is
what proved Green Thumb could not reach 90s through the hook, and the same
saturation shape is why a growth multiplier was never going to make Blight Touched
noticeable either.

**Two independent probabilities decide vanilla crop speed, and only one of them
is reachable from an effect.**

1. **The random-tick rate — not reachable.** `ServerLevel.tickChunk` draws
   `random_tick_speed` positions per game tick from each 16³ section, uniformly
   over its 4096 blocks. The gamerule's *registered default is 3*, so one
   specific crop block expects a random tick every `4096/3 = 1365.33` ticks —
   **68.27 seconds**. No per-effect code can change this.
2. **The growth roll — reachable.** `nextInt((int)(25.0F / speed) + 1) == 0`.

**The roll bound saturates at 1 once `speed > 25`**, because of the integer
truncation: `(int)(25/25.1) == 0`, so `nextInt(1) == 0` is always true and the
crop grows on *every* random tick. Above that, larger multipliers do **nothing at
all** — the same saturation shape as Exposed's 1.25 detection multiplier.

Base speeds `getGrowthSpeed` produces: **10.0** row-planted on hydrated farmland,
**5.0** for a fully-planted field (the crossing-neighbour halving), floor **1.0**
for the worst real layout (dry, isolated, crops on both axes). 26 was the
smallest whole multiplier that saturated every layout.

**Beetroot and torchflower both override `randomTick`** with an extra
`nextInt(3) != 0` gate before delegating to `CropBlock`, so only two thirds of
their random ticks reach the growth roll. This applies to the *natural* path
only — a granted advance skips `randomTick` entirely and is not gated.

Vanilla stage counts, javap-verified via `getMaxAge()` and reused rather than
re-derived: **wheat/carrots/potatoes 7, beetroot 3, torchflower 2, stems 7 (+ a
fruit-placement step), pitcher crop 4.**

#### Green Thumb: when vanilla's own systems cannot reach the target
**This is the established pattern for any future effect whose target lies beyond
what vanilla's tick or probability systems can deliver.** Read it before tuning a
multiplier harder.

**The ceiling that forced it.** Green Thumb scaled `getGrowthSpeed` and was tuned
all the way to saturation — one stage per random tick, the most that hook can
ever do. Wheat still took `7 × 68.27 = 478s`. A 90-second target needs a stage
every 257 ticks, 5.3× more often than random ticks arrive at all. **The binding
constraint was the rate, not the chance**, so no value of the multiplier could
reach it. Getting there through the hook would have needed
`/gamerule random_tick_speed 16` — a world setting, not an effect.

**The pattern.** Stop tuning vanilla's parameters; drive the outcome on a
schedule of your own — but still perform the change through **vanilla's own state
transition**, so the result is indistinguishable from a natural (very lucky)
tick. Both halves matter: the schedule is what beats the ceiling, and using
vanilla's transition is what keeps block updates, client visuals and every
subclass quirk correct for free.

`GreenThumbGrowth` grants stage advances directly. **Green Thumb declares no
multiplier constant any more** — removed rather than set to 1.0, because a neutral
constant can be quietly re-wired into the shared hook and double-applied, and a
field that does not exist cannot. The harness asserts its absence. (The shared
hook it left has since been deleted outright, when Blight Touched — the only other
effect on it — left too.)

**Why uniform 90s is achievable now and was not before.** A granted advance is
not rolled for, so the expected total is just `stages × interval`. Differing
stage counts stop mattering: divide the same budget by each crop's `getMaxAge()`.

| Crop | Stages | Interval | Total | |
|---|---|---|---|---|
| Wheat / carrots / potatoes | 7 | 255t | 1785t | **89.3s** |
| Beetroot | 3 | 600t | 1800t | **90.0s** |
| Torchflower | 2 | 900t | 1800t | **90.0s** |
| Pitcher crop | 4 | 450t | 1800t | **90.0s** |
| Pumpkin / melon stem | 7 + fruit | 240t | 1680t + ~120t | **90.0s** |

Intervals are `budget / stages` floored onto the 5-tick advance grid — an
interval the advance pass cannot observe would silently round up to the next grid
step. Stage counts are read from `getMaxAge()` **at runtime**, not a hardcoded
table, so a crop this build has never seen is timed correctly too.

**The stem's last step cannot be granted, and it is the one real irregularity.**
Reaching age 7 is seven ordinary advances, but producing the first fruit is not a
stage change — it is a placement with light, support and free-space conditions,
and **vanilla exposes no deterministic way to trigger it**. Even
`performBonemeal` on a mature stem just calls `randomTick` and re-rolls. So the
fruit step is retried at the scan cadence through vanilla's own `randomTick`,
keeping every condition intact. At an ordinary base speed that is ~6 attempts ≈
120 ticks, and the stem's stage budget is reduced by exactly that so the total
still lands on 90s — a number **derived from the same validated roll model**, not
picked. If nothing can host a fruit it simply keeps trying, at one cheap roll per
scan.

**Which vanilla transition each crop uses** — all public, so no mixin is needed:

| Type | Advance | Why this one |
|---|---|---|
| `CropBlock` | `setBlock(pos, getStateForAge(age+1), UPDATE_CLIENTS)` | Literally `randomTick`'s success branch. `getStateForAge` is **virtual**, so beetroot's shorter age property and torchflower's conversion into the flower are vanilla's problem, not ours |
| `StemBlock` age < 7 | `setBlock(pos, state.setValue(AGE, age+1), UPDATE_CLIENTS)` | The same branch in `StemBlock.randomTick` |
| `StemBlock` age 7 | `state.randomTick(...)` | The fruit step; see above |
| `PitcherCropBlock` | `performBonemeal(...)` | Resolves the lower half itself and grows by **exactly 1** — the only crop whose bonemeal is a single stage |

Three traps this avoided, each checked rather than assumed:

- **`AttachedStemBlock extends VegetationBlock`, not `StemBlock`.** So a stem that
  has already fruited is not matched and drops out of tracking by itself. Had it
  been a subclass, `state.getValue(StemBlock.AGE)` would have thrown on a block
  with no age property. (Blight Touched matches it explicitly and separately, for
  the opposite reason — it *wants* fruited stems.)
- **A pitcher crop is two blocks, and a radius scan finds both** — advancing it
  twice per interval. `PitcherCropBlock.isRandomlyTicking(state)` is vanilla's own
  "is there anything to do here" test (true only for the LOWER half, and only
  below max age), so using it as the eligibility predicate is what prevents that.
- **`BlockPos.betweenClosed` yields a mutable cursor.** Anything stored from the
  sweep must be `.immutable()` or every tracked key aliases one position.

**Cost, stated so it is inspectable:**

- **Rescan: O(players × 4913 block lookups) every 20 ticks** — a 17×17×17 box per
  player, amortising to ~246 block-state reads per player per tick. Vanilla's own
  random ticking reads ~1300 block states per second in a *single* loaded section.
- **Advance pass: O(tracked crops) every 5 ticks**, and the tracked set holds only
  immature crop blocks actually in range. Each entry costs one long compare; only
  entries genuinely due pay for a block read and a nearest-player query.
- **Nothing runs at all when no player holds the effect** — the acquired set is
  checked once per pass, before anything is scanned.

**`CropSchedule` is deliberately free of Minecraft imports**, the same discipline
`AcquiredEffects` and `EntropyPalette` follow. The two rules easiest to get wrong
— a crop that leaves the radius stops being advanced, and a fully-grown crop
stops being tracked — are therefore driven by the harness against the real class.
Both fall out of one mechanism: `refresh` keeps only the keys the caller reports
as eligible, so out-of-range, harvested and matured crops are forgotten by the
same path with no separate expiry to keep in sync. Eligibility is **re-verified
at the moment of each advance**, never trusted from the scan.

Scheduling state is **not persisted and is cleared on `SERVER_STOPPED`** — it is
about a player standing in a field right now, not part of the run, and in
singleplayer the next world is one trip through the main menu away.

**Blight Touched interaction: there is none any more, and that is the point.**
The two effects once composed through a single multiplier; both have since left
that hook and it has been deleted. They now operate on different axes entirely —
Green Thumb grants stage advances on a schedule, Blight Touched destroys blocks
the player steps on — so a run holding both grows crops to maturity in 90 seconds
*and* kills any of them the player walks over. Nothing about Green Thumb's timing
depends on Blight Touched, which the harness asserts directly rather than leaving
to inspection: the whole 90s interval table is re-derived in a section named for
that regression.

#### Leaky Pockets: 4% → 7% per jump
Retuned after play testing. At 4% the mean gap was 25 jumps, rare enough that the
curse could be held for a long stretch without ever being noticed — failure mode
3 from the mixin-cluster list ("real, but below the perceptual threshold"). 7%
means a mean gap of ~14 jumps, roughly every other minute of ordinary movement.
One constant, `LeakyPocketsBehavior.CHANCE`, asserted by the harness.

#### Clumsy Digger: "doesn't work, or is too rare" — neither, as it turns out
Diagnosed before tuning, per the "when a mixin applies cleanly and still changes
nothing" rule. **No bug was found, and the trigger path is fully correct:**

- `run/logs/debug-*.log.gz` shows `Mixing ItemStackDurabilityMixin ... into
  net.minecraft.world.item.ItemStack` — the injector matched. (`defaultRequire: 1`
  would have failed launch otherwise, so this was never really in doubt.)
- `ItemStack.hurtAndBreak(I, ServerLevel, ServerPlayer, Consumer)` **is** the real
  choke point: the `(I, LivingEntity, EquipmentSlot)` overload's bytecode ends in
  `invokevirtual hurtAndBreak:(ILServerLevel;LServerPlayer;LConsumer;)V`.
- Block mining genuinely reaches it: `Item.mineBlock` calls
  `hurtAndBreak(damagePerBlock, entity, MAINHAND)`, gated only on
  `getDestroySpeed != 0` (instant-break blocks cost no durability — vanilla) and
  `damagePerBlock > 0`.
- Vanilla consumes the modified value: the 4-arg body passes `amount` into
  `processDurabilityChange`, which is where Unbreaking is applied. The `+1` lands
  *before* Unbreaking, so an enchanted tool composes rather than double-counting.

**The finding that mattered: `CHANCE` was the wrong lever, and no value of it
could have fixed this.** The observable magnitude is entirely
`1 + CHANCE × EXTRA_DAMAGE` as a share of a tool's lifetime, and with a flat
`EXTRA_DAMAGE` of 1 even a **guaranteed** trigger only doubles wear — the same
saturation shape as Exposed's 1.25 detection cap and the crop hook's 26x. 0.04
cost 4% of an iron pickaxe; 0.07 cost 6.5%. Both are inside the range a player
cannot detect without counting blocks.

#### Clumsy Digger's per-tier cost — deliberately NON-UNIFORM, do not normalise it
`EXTRA_DAMAGE` is no longer a flat number. It scales with the tool's own maximum
durability against a 200-point reference:

```
extraDamage = round(BASE_EXTRA × maxDamage / REFERENCE_DURABILITY)
            = round(40 × maxDamage / 200)
```

**Better tools lose a larger share of their life, and that is the design.** A
curse that costs netherite 97% and gold 32% is a curse that punishes bringing out
the good gear. A future session must not "correct" the non-uniformity — the
harness asserts `netheriteShare > goldShare` specifically to stop that.

Real durabilities, read from `ToolMaterial` itself rather than typed in (**note
this version has a COPPER tier at 190**, between stone and iron):

| Tier | Max durability | +damage per proc | Blocks survived | vs. normal |
|---|---|---|---|---|
| Gold | 32 | +6 | 21.6 | **−32.4%** |
| Wood | 59 | +12 | 30.1 | −49.0% |
| Stone | 131 | +26 | 42.5 | −67.5% |
| Copper | 190 | +38 | 47.0 | −75.2% |
| Iron | 250 | +50 | 50.0 | −80.0% |
| Diamond | 1561 | +312 | 60.1 | −96.1% |
| Netherite | 2031 | +406 | 60.7 | **−97.0%** |

**The structural consequence, and the most important thing to know before
retuning: durability cancels out, so blocks survived is asymptotically capped.**

```
blocks = maxDur / (1 + CHANCE × BASE_EXTRA × maxDur / REFERENCE)
       → REFERENCE / (CHANCE × BASE_EXTRA) = 200 / (0.08 × 40) = 62.5 blocks
```

So `BASE_EXTRA` is really a control on **"how many blocks does any good tool
get"**, not on a percentage. At 40 the ceiling is ~62 blocks; at 20 it would be
~125; at 80, ~31. Three consequences fall straight out of that and are all
asserted:

- **Diamond and netherite are within 0.5 blocks of each other** (60.1 vs 60.7).
  Netherite's 30% durability advantage is completely erased — both are simply
  sitting on the ceiling.
- **Tier progression is compressed roughly 22-fold.** Normal durability spans 63x
  (gold 32 → netherite 2031); under the curse the span is 2.8x (21.6 → 60.7).
  Order is preserved and never inverted, but the tiers stop meaning much.
- **A cursed netherite pickaxe (60.7) is worth about an uncursed wooden one
  (59).** That is the single sharpest way to read the table.

**Flagged outliers, stated rather than left to be noticed in a table:**

- **Netherite at −97% is the extreme.** 2031 blocks becomes 61. If that reads as
  too much in play, lower `BASE_EXTRA` — it moves the ceiling directly.
- **Gold at −32% is the mild end**, and cursed gold (21.6) is the only tier that
  drops below cursed wood (30.1) — because gold's real durability is genuinely
  worse than wood's. Not a formula artefact.
- **Nothing is "barely affected".** Even wood loses half its life, so the bottom
  of the table is not a dead zone.

#### Clumsy Digger is scoped to mining tools — the hook is broader than the effect
`ItemStack.hurtAndBreak` is *every* source of durability loss, and for a while
this effect took all of it. Armour and the elytra were being hit at the tool
severity: a netherite chestplate lost ~90% of its life, an elytra managed under a
minute of flight. **The hook's breadth had been mistaken for the effect's scope.**

**The gate is a vanilla tag, `#minecraft:enchantable/mining`**, held as
`ClumsyDiggerBehavior.AFFECTED_ITEMS`. Why a tag and not a class check:

- **There is no class hierarchy left to test.** `DiggerItem` / `PickaxeItem` /
  `ShovelItem` are gone — tools are data-driven now (an `Item.Properties` carrying
  a `TOOL` data component). A hardcoded list of item classes has nothing to bind
  to.
- **There is no `#minecraft:tools` tag either.** The candidates are
  `#pickaxes` / `#axes` / `#shovels` / `#hoes` individually, or one of the
  `enchantable/*` tags.
- `enchantable/mining` = those four families **plus shears**, and is the closest
  vanilla concept to "mining implement". One tag rather than a union of four, and
  a modded or datapack-added pickaxe joins it for free.
- `enchantable/mining_loot` is the identical tag **minus shears** — a one-word
  change if shears should be excluded. Shears are kept deliberately: they are a
  tool and they break blocks.
- For contrast, `#minecraft:enchantable/durability` is what "anything with
  durability" actually means, and it contains all four armour slots, elytra,
  shield, swords, bow, crossbow, trident, mace, flint and steel, brush and fishing
  rod. That is the set this effect used to hit.

**Out of scope now, and asserted individually:** every armour item of every slot
(29 of them), elytra, shield, all weapons, flint and steel, brush, fishing rod.
The affected set is 29 items; all-damageable is 83.

**API note — `ItemStack.is(TagKey)` does not exist in this version.** This is the
idiom in every tutorial and it is gone; the only `is` overload takes a
`Predicate<Holder<Item>>`, and `TagKey` is a plain record, not a `Predicate`. Tag
membership goes through the item's holder, which is also renamed:

```java
stack.typeHolder().is(ItemTags.MINING_ENCHANTABLE)   // getItemHolder() -> typeHolder()
```

This is the form vanilla itself uses (`Holder.is(TagKey)` in `Enchantment`).

**The scope gate runs before the random roll**, deliberately — verified in
bytecode as `appliesTo` → `nextFloat` → `extraDamageFor` → `LOGGER.debug`. If it
ran after, the DEBUG line would report procs on armour that were then discarded,
which is exactly the kind of misleading diagnostic that caused this effect's
original misdiagnosis.

**How the harness checks this without a loaded tag set.** Evaluating
`typeHolder().is(tag)` for real needs a bootstrapped registry and loaded tags,
which the harness does not have. Instead it **reads the shipped tag JSON out of
the Minecraft jar on the classpath** (`/data/minecraft/tags/item/...`) and
resolves the nested `#minecraft:` references itself. That checks the claim that
actually matters — what the tag *contains* — against real game data rather than
restating the constant. Copy this for any future tag-scoped effect.

**A DEBUG log line fires on each successful roll**, naming the item and its max
durability, and — since the scope gate runs first — **only ever for tools**. This
effect has no sound, no message and no visible change, only a durability bar
moving faster, which is precisely why "not firing" and "firing rarely" were
indistinguishable in the original report.
`grep "Clumsy Digger" run/logs/debug-*.log.gz` shows every proc and what it hit;
an armour piece appearing there would itself be the bug. It costs nothing for
players without the effect, since the early returns precede it.

#### Villager pricing: mixin-only, and the class moved (Bad Reputation)
Two findings, both worth having permanently:

- **Fabric API has no trade-price event — it has no trade-related classes at all
  in this version.** So this is mixin-only. That was the brief's flagged risk and
  it resolved to "yes, mixin", not to a stop.
- **`Villager` moved package**: it is
  `net.minecraft.world.entity.npc.villager.Villager`, not
  `net.minecraft.world.entity.npc.Villager`. Grepping the old path returns
  nothing, which reads like "the class is gone" rather than "it moved" — the same
  shape of mistake as the Frost Walker finding. Villager *trades* are also
  data-driven now (`data/minecraft/villager_trade/...`).

The hook is `Villager.updateSpecialPrices(Player)`, which is **vanilla's own
per-player pricing pass** — where gossip reputation and Hero of the Village are
turned into `MerchantOffer.addToSpecialPriceDiff` adjustments. Injecting at TAIL
makes the surcharge additive with reputation instead of clobbering it, and the
vanilla trading UI renders the adjusted price for free.

**Subclass-override risk: structurally impossible here**, and checked explicitly
per the rule above. The method is `private` (so it cannot be overridden) *and*
there are no subclasses of `Villager` in the jar. Two independent guarantees.

**Scope:** wandering traders are unaffected — `WanderingTrader` extends
`AbstractVillager`, not `Villager`, and has no special-price mechanism. Out of
reach, not overlooked. Vanilla clamps the final cost to `[1, maxStackSize]`, so
a surcharge can never make a trade impossible.

#### Bad Reputation pricing: it is ADDITIVE, and the basis matters as much as the number
Retuned to 1.5–1.75x. The number alone would not have got there, because **this is
not a multiplier and cannot be made into one by scaling a constant.**

Vanilla's price, verified in `MerchantOffer.getModifiedCostCount`:

```
finalCount = clamp(baseCount
                 + max(0, floor(baseCount × demand × priceMultiplier))
                 + specialPriceDiff,          // ← flat int; this is our channel
                   1, maxStackSize)
```

`specialPriceDiff` is a **flat integer**. So a surcharge only behaves like a
multiplier if it is computed against the same denominator the player experiences.
The old version took `0.25 ×` **`getBaseCostA()`** — the raw base, before demand
and gossip — which drifted: the ratio the player felt depended on how much demand
and reputation had already moved the price.

**Fix: take the fraction of `getCostA()` instead.** At TAIL, `getCostA()` is
already exactly "the price this player would otherwise have paid" — demand and
the gossip/Hero-of-the-Village adjustment are both folded in by then. At
`SURCHARGE = 0.65` that holds the ratio steady regardless of demand or reputation:

| normal | with curse | ratio | | normal | with curse | ratio |
|---|---|---|---|---|---|---|
| 2 | 3 | 1.500x | | 12 | 20 | 1.667x |
| 3 | 5 | 1.667x | | 16 | 26 | 1.625x |
| 4 | 7 | 1.750x | | 20 | 33 | 1.650x |
| 5 | 8 | 1.600x | | 24 | 40 | 1.667x |
| 6 | 10 | 1.667x | | 32 | 53 | 1.656x |
| 8 | 13 | 1.625x | | 36 | 59 | 1.639x |

Two boundaries, both **vanilla's, not tuning misses**, and both asserted so they
are not refiled as bugs:

- **A 1-emerald trade becomes 2, i.e. 2.00x.** Prices are integers, so +100% *is*
  the smallest possible increase on a 1-emerald trade. There is no value of
  `SURCHARGE` that lands 1 emerald in the 1.5–1.75 band.
- **Above ~39 emeralds the single-stack clamp starts absorbing the surcharge**,
  and a trade already costing 64 is completely unaffected. That is vanilla's hard
  ceiling on trade cost.

**Counterplay got stronger, not weaker.** Because the surcharge is a fraction of
the already-discounted price, good reputation is worth more under this curse than
it was under the old flat-from-base version.

#### Second Guess: the first state-bearing effect
Everything before this was a pure function of membership in `AcquiredEffects`.
Second Guess carries one boolean of its own, `rerollUsed`, and the rules it
follows are the template for any future meta effect:

- **The flag lives in `EntropyManager`'s existing codec**, not in a parallel
  store. One `optionalFieldOf("reroll_used", false)` line — which also means a
  save written before this effect existed still loads, and a run with the reroll
  unspent omits the field entirely (that is `optionalFieldOf` working as
  intended, not a bug; asserting the field is always present would assert the
  opposite of the design).
- **The trigger has to be a button, not a command.** `ChoiceScreen` is modal and
  `isPauseScreen()` is true, so chat cannot be opened while a pick is pending —
  a `/entropyreroll` command would be untypeable exactly when it is needed. The
  button is part of the centred layout block so it cannot push off-screen at
  small GUI scales (`shouldCloseOnEsc()` is false; nothing may ever clip).
- **`requestReroll` delegates to the real `triggerPick`** and contains no roll
  logic — verified in bytecode the same way `/entropyforcepick` is: exactly one
  `triggerPick` call, zero references to `EffectRegistry.roll`,
  `OpenChoicePayload`, `ServerPlayNetworking` or `shuffle`.
- **It does not advance the loop.** No entropy, no pick count, no history entry,
  no interval reset — those only move in `onChoiceMade`, which a reroll never
  reaches. The reroll is consumed *only* if new choices actually opened, so an
  exhausted pool does not eat it for nothing.
- **"Once" does not depend on no-repeat.** The flag is on the run, so
  re-acquiring the effect cannot refund it. No-repeat is treated as a second line
  of defence only, because the repeat fallback can legitimately re-offer an
  already-taken effect once a phase's pool empties — a design resting on
  no-repeat alone would eventually be wrong.
- `rerollState` rides on `OpenChoicePayload` so the client knows how to draw the
  button, but it is **not authorisation**: `requestReroll` re-checks ownership,
  spent-ness and a pending pick server-side. A client sent `SPENT` that asks
  anyway is still refused.

#### Second Guess's button stayed live after use — an ORDERING bug, not a missing field
Reported as "the button remains clickable after a reroll, and clicking does
nothing". The instinct is that the client was not being told the truth. **It was
being told the truth one statement too early.**

`requestReroll` did this:

```java
PickTrigger result = triggerPick(server);   // builds AND SENDS the payload
if (result != OPENED) return false;
rerollUsed = true;                          // ← too late; already on the wire
```

`triggerPick` builds `OpenChoicePayload` from the reroll state, which reads
`rerollUsed`. So the replacement screen — **the one screen where it matters** —
advertised a reroll that had just been spent. Every *later* pick was already
correct, which is what made this look like a client rendering fault rather than a
server one.

Fix: spend first, refund on failure. The "not consumed if nothing opened"
guarantee is preserved by the refund rather than by the late assignment, and the
ordering is verifiable in bytecode — `putfield rerollUsed` (true) precedes
`invokevirtual triggerPick`, with a second `putfield` (false) on the failure path.

**The second half was a real payload change, though: a boolean could not express
the state.** `rerollAvailable` conflated "never had Second Guess" with "had it and
spent it", and those want opposite rendering — nothing at all vs. a visibly
greyed-out button. It is now a three-state `RerollState` enum
(`NOT_OWNED` / `AVAILABLE` / `SPENT`), sent **by name** like `EffectPhase`. This is
the shape the `EffectDuration` note argues for: when one value carries several
meanings, make it an enum so the compiler forces every call site to handle each
case.

Note the two accessors are deliberately different and must stay so:
`rerollState()` answers a *rendering* question and goes on the wire;
`isRerollAvailable()` answers an *authorisation* question and additionally
requires `waitingOnChoice`. Collapsing them would make the wire value depend on
when it was asked.

#### Become Hardcore — INVESTIGATED, NOT BUILT. Verdict: buildable as specified
> **Superseded as the implementation approach** — see "Run Lifecycle: FULLY BUILT"
> in the `entropy-design` skill, and the run-lifecycle section of CLAUDE.md. The
> findings here remain accurate and are kept as reference; the effect will use a
> mod-tracked flag instead.
>
> **The state it plugs into now exists and is finished.** `RunState.ENDED`,
> `RunOutcome`, and `EntropyManager.endRun(server, outcome)` are all built, and
> `endRun` is idempotent, persists the outcome, stops the loop, voids any pending
> pick and pushes the end screen. Building this effect is **one `RunOutcome`
> constant (`LOSS_HARDCORE_DEATH`, `win = false`) plus one `endRun` call from the
> `ServerLivingEntityEvents.AFTER_DEATH` listener in `RunEndDetector` that already
> exists for the death counter.** No architecture in `EntropyManager`, `RunState`
> or the end screen needs to change, and the harness asserts both the constant's
> absence and the presence of every piece it will use.
>
> Note the spectator-related caveats below are **moot** under the mod-tracked
> approach: vanilla death and respawn proceed normally, so there is no permanently
> spectating player, and the two tick services this section says would need a
> spectator guard are unaffected by it.

Full javap investigation, no code written. Recorded because the answer is
non-obvious in both directions and re-deriving it would cost a session.

**Verdict: real vanilla hardcore is reachable.** The flag can be flipped at
runtime, it is read *live* at the moment that matters, and it persists to
`level.dat`. This does not need a mod-built imitation.

**Where the flag lives.** `MinecraftServer.isHardcore()` → `WorldData.isHardcore()`
→ `PrimaryLevelData.isHardcore()` → `settings.difficultySettings().hardcore()`.

- `LevelSettings` is in **`net.minecraft.world.level`**, *not*
  `net.minecraft.world.level.storage` where the rest of the level-data classes
  live. Both it and the nested `LevelSettings$DifficultySettings`
  (`difficulty`, `hardcore`, `locked`) are **records**.
- **There is no `withHardcore()`.** Vanilla ships `withGameType`,
  `withDifficulty`, `withDifficultyLock`, `withDataConfiguration`, `copy()` — and
  deliberately no way to rebuild settings with a different hardcore value. So
  there is no public API path.
- **But `PrimaryLevelData.settings` is `private` and NOT final**, and vanilla
  itself rewrites it with `putfield` in `setDifficulty`, `setDifficultyLocked`,
  `setGameType` and `setDataConfiguration`. Replacing the record with one carrying
  `hardcore = true` is therefore an ordinary field write on the server — an
  accessor mixin, no `@Mutable` needed.
- **It persists.** `PrimaryLevelData.setTagData` writes `difficulty_settings`
  through `DifficultySettings.CODEC`, which includes `hardcore`. The flip lands in
  `level.dat` at the next save and the world is genuinely, permanently hardcore.

**The critical question — is it read live at death? YES.** This was the finding
that decided buildability, and it went the good way.

- **`ServerPlayer` does not reference `isHardcore` anywhere.** Death itself does
  not check it.
- **`PlayerList.respawn` does not reference it either.**
- In the entire common jar there are exactly **two** reads:
  `PlayerList.placeNewPlayer` (building `ClientboundLoginPacket` at join) and
  `ServerGamePacketListenerImpl.handleClientCommand` (the `PERFORM_RESPAWN`
  handler).
- In `handleClientCommand` the order is: bail if `getHealth() > 0`;
  `PlayerList.respawn(player, false, KILLED)`; `resetPosition()`;
  `restartClientLoadTimerAfterRespawn()`; **then `server.isHardcore()` at offset
  174**; and only then the hardcore branch.

So the decision is made **after death, when the player clicks the button**, from a
live read with nothing cached. An effect that flips the flag at any earlier point
takes effect on the very next death.

**What vanilla's hardcore death actually is** — the whole server-side mechanism,
not the reputation:

1. The player **respawns normally first** (`PlayerList.respawn` builds a new
   `ServerPlayer`).
2. `player.setGameMode(GameType.SPECTATOR)`.
3. `level.getGameRules().set(SPECTATORS_GENERATE_CHUNKS, false, server)`.

That is all of it. **No world deletion, no world-level "game over" flag, no
locking of the save.** Permanence is ordinary gamemode persistence:
`ServerPlayer.storeGameTypes` writes `playerGameType`, and
`calculateGameModeForNewPlayer` only overrides it when
`MinecraftServer.getForcedGameType()` is non-null — which `IntegratedServer`
returns only when the world is LAN-published *and not hardcore*. `PlayerList
.respawn` sets no gamemode at all. So Spectator survives relog with nothing
undoing it.

**Nothing is gated on how the server was launched.** No launch-time or
world-creation-time precondition exists that a later flip could fail to satisfy.

**The one real caveat: the client is told exactly once, at login.**

- `hardcore` is a component of `ClientboundLoginPacket` **only**. It is *not* on
  `ClientboundRespawnPacket`, and *not* in `CommonPlayerSpawnInfo`. No vanilla
  packet updates it mid-session.
- `ClientLevel$ClientLevelData.hardcore` is **`private final`** client-side.
- **This does not block the effect**, because `DeathScreen.init` wires *both* the
  "Spectate" and "Respawn" buttons to `LocalPlayer.respawn()`, which sends the
  identical `ServerboundClientCommandPacket(PERFORM_RESPAWN)`. Only the label
  differs. Even "Title Screen" calls `LocalPlayer.respawn()` first
  (`lambda$handleExitToTitleScreen$0`).
- Net effect of a stale client: for **that one death only**, the screen says "You
  died!" with a "Respawn" button instead of the hardcore title and "Spectate
  World" — the player clicks it and the server puts them in Spectator regardless.
  Outcome correct, cosmetics wrong. After any relog the login packet carries the
  flipped flag and hearts, death screen and the world-list label
  (`LevelSummary.isHardcore`, red "Hardcore") are all correct permanently.
- Closing that cosmetic gap is optional polish: a `@Mutable` shadow on
  `ClientLevelData.hardcore` plus a one-boolean payload, which this project's
  networking layer already supports.

**Interactions with what is already built:**

- **Re-application hooks need no change, and suppressing them would be worse.**
  Verified ordering: `PlayerList.respawn` is offset 156, `setGameMode(SPECTATOR)`
  is offset 187 — so `ServerPlayerEvents.AFTER_RESPAWN` (and therefore
  `reapplyAll`) fires *before* the spectator switch, exactly once, on a player who
  is still nominally alive. Leaving it alone keeps the invariant that attributes
  are always derived from `AcquiredEffects`; a spectator simply ignores max
  health, damage, fall damage and block-break speed.
- **The two tick services DO need a spectator guard, and currently lack one.**
  `BlightTouchedTrample` keys only on the acquired set and the player's position,
  so a dead player ghosting through a village farm would still trample it, and
  `GreenThumbGrowth` would still grow crops around a spectator. Both are small and
  neither is caused by this effect — but this effect is what makes a
  permanently-spectating player a normal state rather than a curiosity. Add
  `player.isSpectator()` checks when this is built.
- **Entropy cap and hardcore death are independent end states that do not know
  about each other.** `EntropyManager.triggerPick` sets `gameOver` on
  `entropy >= entropyCap`; hardcore death is pure vanilla and touches no mod
  state. Left as-is, **the loop keeps opening pick GUIs every interval for a dead
  spectator**, which is a visible wart and a design decision rather than a bug.
  See Open Question 12.
- **This is the first effect whose real state lives outside `AcquiredEffects`.**
  Every other effect is derived from that set and would vanish if the set were
  cleared; this one writes to `level.dat` and **cannot be undone by the mod at
  all** — not by clearing the acquired set, not by removing the mod. Worth stating
  plainly because it breaks the "AcquiredEffects is the single source of truth"
  invariant in a way nothing else does.
- **`/entropygrant become_hardcore` would irreversibly convert the test world.**
  This is the first debug grant with permanent consequences outside the mod's own
  state. Whatever else happens, that command needs a guard or a very loud warning.

#### Client-side effects need infrastructure that did not exist — read this first
**Before Tier 2 the client had no idea which effects the run held**, and there was
no reason for it to: every effect was server-authoritative (attributes, or mixins
on server classes). Tier 2's three effects all act on systems that exist *only* on
the client — `KeyboardInput` and `Camera` — so none of them could work at all
without a new channel.

`ClientEffectsPayload` (S2C) carries the acquired effect ids plus the movement
scramble. Sent by `EntropyManager.syncTo` / `syncToAll` from exactly three places:
player join, `onChoiceMade`, and `grantEffect`.

- **Deliberately not ridden along on `OpenChoicePayload`.** That only fires when a
  pick opens, so a `/entropygrant`-ed client effect would sit inert until the next
  interval — precisely the "is it broken or just slow" ambiguity this project has
  already been burned by twice.
- **Sent unconditionally on join, including for an empty run.** The client has to
  be told "you have nothing" too, or a cached set from a previous world survives
  into the next one.
- **It is state, not authorisation.** These effects change what the player's own
  inputs and camera do; the resulting movement still goes through vanilla's
  ordinary client-to-server validation.
- `ClientRunState` is a cache with the same discipline as `EntropyHud`: cleared on
  `DISCONNECT`, and every reader degrades to vanilla behaviour when it is empty.

#### Input handling: `KeyboardInput.tick()` is the whole story
Verified in bytecode. `KeyboardInput.tick()` does exactly two things:

```java
this.keyPresses = new Input(up, down, left, right, jump, shift, sprint); // from KeyMappings
this.moveVector = new Vec2(calculateImpulse(left, right),
                           calculateImpulse(forward, backward)).normalized();
```

So an `@Inject` at RETURN that rewrites both fields is indistinguishable from the
player having pressed different keys — everything downstream follows from those
two values.

- **Both fields must be rewritten, not just `keyPresses`.** They are derived
  together and then read independently: `moveVector` drives movement,
  `keyPresses` drives sprint/sneak logic and is what gets sent to the server.
  Permuting one alone desyncs them.
- `calculateImpulse(a, b)` is `a == b ? 0 : (a ? 1 : -1)` — private static, so it
  is reproduced in `MovementScramble.impulse`.
- **`Vec2`'s argument order is (strafe, forward).** Swapping that pair silently
  rotates all movement 90°, which would read as a bizarre scramble rather than a
  bug.
- `keyPresses` is public but `moveVector` is `protected` on the superclass
  `ClientInput`, so the mixin uses `@Shadow` for both — protected access across
  packages does not compile in mixin source even though the merged result is
  in-class.
- Class locations that are not guessable: **`ClientInput` and `KeyboardInput` are
  in `net.minecraft.client.player`**, not a `client.input` package (that package
  exists but holds only event/modifier types). The `Input` record itself is
  **common**, at `net.minecraft.world.entity.player.Input`.

#### Triggering a jump: use vanilla's own synthetic key-press
**`ClientInput.makeJump()` exists and is exactly this** — it rebuilds `keyPresses`
with `jump = true`, and `LocalPlayer.aiStep` calls it for auto-jump. So faking the
press is vanilla's own idiom, not a hack, and velocity injection is unnecessary.

Random Jump sets the same bit from `KeyboardInputMixin` rather than calling
`makeJump()` from a separate tick hook, because **timing is load-bearing**:
`LocalPlayer.aiStep` calls `input.tick()` and *then* reads
`input.keyPresses.jump()` later in the same method. Any other per-tick hook is
either overwritten by `tick()` or lands a tick late.

**The edge cases are handled by vanilla, and this was verified rather than
assumed.** `LivingEntity.aiStep`'s jump block dispatches on the player's actual
situation:

| Situation | What vanilla does | Result |
|---|---|---|
| In lava | `jumpInLiquid(FluidTags.LAVA)` | bob upward, as if holding space |
| In water | `jumpInLiquid(FluidTags.WATER)` | **swim up** — not a jump, not a no-op |
| On ground | `jumpFromGround()` | the real jump: correct height, sprint boost, exhaustion |
| Mid-air | nothing | the ground branch is gated on `onGround()` — **cannot double-jump** |
| On a ladder/vine | nothing | climbing is not `onGround()`; climb handling is in `travel`, untouched |

`noJumpDelay` still rate-limits to one jump per 10 ticks, and the forced press
ORs with the player's own key so it can never *cancel* a jump they were making.

#### Upside-Down Camera — VERDICT: ship. One argument, and targeting is unaffected
The stop condition did not fire. Evidence, all from bytecode:

**`Camera.setRotation(yRot, xRot)`** — whose single call site is
`Camera.alignWithEntity(float)` — is:

```java
this.rotation.rotationYXZ(PI - yRot*DEG2RAD, -xRot*DEG2RAD, 0.0f);
FORWARDS.rotate(rotation, forwards);
UP.rotate(rotation, up);
LEFT.rotate(rotation, left);
```

**The third argument of `rotationYXZ` is roll, and vanilla hardcodes it to zero.**
There is already a roll slot in the camera's own quaternion; the effect just fills
it. A single `@Redirect` on that call is the entire implementation, and every
derived value — the forward/up/left basis, `cachedViewRotMatrix`,
`cachedViewRotProjMatrix`, and the cull frustum — is recomputed by vanilla's own
unchanged code from the quaternion.

**Why it is playable, not broken.** `rotationYXZ(y, x, z)` is `Ry·Rx·Rz`, and
`Camera.FORWARDS` is `(0, 0, -1)` — which lies *on* the Z axis, so `Rz` leaves it
unchanged while `UP` and `LEFT` flip. This is a pure roll about the view axis, and
the consequence that matters is:

- **The centre of the screen still points at the same block.** Crosshair
  targeting, mining, attacking and item use are unaffected — the raycast comes
  from the *entity's* view vector, not the camera's roll. Nothing becomes
  unreachable or untargetable.
- **The HUD is unaffected**, being screen-space, so health, hunger and the hotbar
  stay upright and readable.
- Mouse look still works with both axes reading inverted, which is coherent for an
  upside-down view rather than broken.

So it is "hard but functional", which is the intended chaos, not "unplayable".
**Residual risk, stated plainly:** motion sickness is a real possibility that no
amount of bytecode reading can settle, and the effect is permanent with no removal
mechanism. **The revert is one constant** — `CameraMixin.ROLL_RADIANS` to `0.0f`
makes it a no-op with no other code change. If in-game testing says sickening
rather than disorienting, that is the lever.

#### The movement scramble is run state, and is persisted like Second Guess's flag
`MovementScramble` is a 4-character string over `F B L R`, where `charAt(i)` is
where input direction `i` actually sends you (`"FBLR"` is the identity). It lives
in `EntropyManager`'s existing codec as one `optionalFieldOf("move_scramble", "")`
— the same one-store rule Second Guess follows.

- **Assigned exactly once**, by `assignMoveScrambleIfAbsent`, which is idempotent
  *by construction* so it is safe to call from `apply()` — that runs again on every
  respawn, rejoin and dimension change, and a re-roll there would hand the player a
  different scramble on every death.
- **The identity is excluded from the roll.** 1 run in 24 would otherwise acquire a
  curse that does nothing, which is indistinguishable from it being broken. 23
  permutations remain, and the harness asserts all 23 are reachable and none is the
  identity.
- **A malformed value degrades to vanilla controls rather than throwing** — this is
  read inside input handling every client tick, so a load-time or wire-level
  garbage value must not be able to crash movement.
- `RandomizedControlsBehavior` is **the first effect with a non-empty `apply` that
  is not an attribute**, so it implements `EffectBehavior` directly rather than
  extending `HookEffectBehavior` (whose `apply` is final and empty).

#### Randomized Controls is anchored to a KEYBIND SNAPSHOT — the rebind exploit
**Permuting vanilla's direction booleans is completely counterable from the
Controls menu, and that was the original design's real flaw.** This effect
permutes *directions*; rebinding permutes *keys to directions*. Composed, they
cancel — a player under `"LFRB"` rebinds their four movement keys by the inverse
permutation and is playing vanilla again in about twenty seconds, at no cost.

So the presses fed to `MovementScramble.apply` no longer come from vanilla's
`Input` record. They come from `KeybindCapture.pressesFor`, which reads the
**physical keys as they were bound when the run started** (`KeybindSnapshot`,
captured at Start — see the run-lifecycle section). Rebinding afterwards cannot
reach the curse, because the keys it is defined over stopped moving when the run
began.

**Note this supersedes the raw-physical-WASD plan, which was never built.** The
snapshot is not hardcoded W/A/S/D — it is whatever the player had bound at Start,
so a player who plays on ESDF or arrows is cursed on *their* keys.

Two consequences that are visible behaviour, not implementation detail:

- Keys that were movement at Start keep doing exactly what the curse says, no
  matter what the Controls menu says later.
- **A key newly bound to a movement action after Start does nothing.** Vanilla
  would move the player; this does not, because that key is not one of the four
  the curse is defined over.

**Fallback, and the one genuinely reachable edge case.** With no usable snapshot
the code permutes vanilla's live directions — the old behaviour, still a working
curse, just not rebind-proof. Reachable two ways:

- **Before the run has started.** `/entropygrant randomized_controls` has no run-
  state gate, and the snapshot is only taken at Start. In ordinary solo play this
  is barely reachable — the start panel is modal, so chat cannot be opened — but a
  server console or a second player can do it. Handled, not prevented.
- A movement key bound to a `SCANCODE` key, which `glfwGetKey` cannot poll. One
  unpollable key discards the whole snapshot rather than honouring three of four
  directions, which would be a third behaviour nothing accounts for.

#### Reading raw key state: the accessors, and the guard vanilla gets for free
All javap-verified. Three of these contradict the obvious guess.

- **`Options.keyUp/keyDown/keyLeft/keyRight` are `public final KeyMapping`.** No
  accessor mixin needed.
- **`KeyMapping.getKey()` does not exist** — the current binding is a `protected`
  field. The public reader is **`saveString()`**, whose bytecode is exactly
  `this.key.getName()`. That is also the string `options.txt` stores, which is
  what makes it a good persisted form. **`getDefaultKey()` is public and is the
  wrong one** — it reports the factory binding, not the player's.
- **`InputConstants.getKey(String)` throws `IllegalArgumentException`** on an
  unknown name rather than returning null.
- **`InputConstants.isKeyDown` takes a `Window`, not a `long` handle**, in this
  version. Its body is `glfwGetKey(window.handle(), value) == GLFW_PRESS`, so it
  is **KEYSYM-only** — passing a mouse button through it queries an unrelated key.
  Mouse bindings go through `glfwGetMouseButton` instead.

**The guard that matters: `KeyboardInput.tick()` contains no screen check.**
Verified in bytecode — it is seven `KeyMapping.isDown()` calls and nothing else.
Vanilla's "typing in chat doesn't walk you into lava" behaviour comes entirely
from **`Minecraft.setScreen` calling `KeyMapping.releaseAll()`** (offset 188,
right after `screen.added()`), which clears the per-mapping down flags.
**`glfwGetKey` knows nothing about that** and reports W as held while the player
types "w" in chat. So `KeybindCapture.pressesFor` checks `screen == null` and
`isWindowActive()` itself. Losing that guard would not fail loudly — it would
make the player walk while typing.

#### There is NO client-side per-world persistence — investigated, and it changed the design
The brief called for the snapshot to be persisted **client-side**. It is not, and
this is the finding rather than a shortcut.

**Nothing in this version or in Fabric provides durable per-world client-side
storage.** `SavedData`/`SavedDataStorage` are server-side only. The client's own
durable state is *global*, not per-world (`options.txt`). The only per-world
client-reachable directory is the save folder itself, via
`Minecraft.getLevelSource()` — **which exists in singleplayer only**, so it
cannot serve the multiplayer case at all.

The nearest workable imitation would be a mod-managed file under
`Minecraft.gameDirectory` keyed by some world identity — `getSingleplayerServer()`
for local worlds, `getCurrentServer()` for remote ones. That identity is
unreliable in exactly the ways that matter: a renamed or copied world, two
servers behind one address, a world played from a second machine.

**So the snapshot is client-captured and server-persisted**, in `EntropyManager`'s
existing codec as `Map<UUID-string, KeybindSnapshot>`, and mirrored back to its
owner on `RunSyncPayload`. Three things this buys beyond correctness:

- Per-world **by construction**, with no world-identity guessing.
- Works identically in singleplayer and multiplayer.
- **Testable headlessly.** Requirement "the snapshot survives a relog" is a codec
  round-trip in the harness; a client-side file store could not be driven by it
  at all, since the harness classpath is the main source set only.

Keyed by **UUID string**, not `java.util.UUID`, so the codec needs nothing but
`Codec.STRING` and `KeybindSnapshot` stays Minecraft-import-free like
`MovementScramble` and `TramplePath`.

**Write-once per player is the anti-exploit guarantee, not tidiness.** If a later
capture could overwrite an existing snapshot, a client could re-anchor its curse
at will and rebinding would counter it again with one extra step. So
`storeKeybindSnapshotIfAbsent` refuses rather than replaces, exactly like
`assignMoveScrambleIfAbsent`.

**No "send me your keybinds" request packet exists**, and that is a design choice
worth keeping: `RunSyncPayload` carries the player's own stored snapshot, so a
client can see for itself that the server holds nothing for it and capture
unprompted. That one predicate covers every case except the player who clicks
Start — a second player already online, and anyone joining mid-run.

#### The Tier 2 content batch — 7 effects, and what each one needed
The first Tier 2 *content* batch, after the three input/camera effects. Registry
is now **47 effects: 23 GOOD, 24 BAD** (three added by the survival batch). All seven are entropy 25-50, permanent,
and wired through the ordinary three-step recipe.

| Effect | Phase / category | Mechanism |
|---|---|---|
| Embrace the Moon | GOOD / MOVEMENT | attributes (gravity + jump + safe fall) |
| Creative Flight | GOOD / MOVEMENT | `Abilities.mayfly` |
| Behemoth Gauntlets | GOOD / COMBAT | mixin on `Player.attack` |
| Crouch Invincibility | GOOD / SURVIVAL | mixin on `ServerPlayer.hurtServer` |
| Giant Size | BAD / DEBUFF | six attributes + collision fixup + Iron Skin's hook |
| Slashed Pockets | BAD / GEAR | two mixins + a tick sweep |
| Flamboyant | BAD / SURVIVAL | mixin on `ServerPlayer.hurtServer` |

**None of the seven needed client-side awareness**, and that was checked per
effect rather than carried over from the input/camera cluster. The reason is
uniform: each is either a **client-syncable attribute** (`GRAVITY` and `SCALE`
both report `isClientSyncable() == true`, verified against the live registry, so
the client predicts movement and renders the giant model for free), vanilla
state vanilla already syncs (`ClientboundPlayerAbilitiesPacket` for flight), or
purely server-authoritative damage. **`ClientEffectsPayload` was not touched.**
The one partial exception is recorded under Slashed Pockets below.

#### Extreme Gravity: the attribute OPERATION is a safety property (SUPERSEDED)
> **Renamed to Embrace the Moon and retuned to -78%** — see the section above.
> The reasoning below still holds; its NUMBERS are the old -65% version and
> are kept only to show how much the stacking margin shrank.

Ships at **-65% via `ADD_MULTIPLIED_TOTAL`**, giving gravity **0.028** (35% of
vanilla's 0.08). Apex numbers from the same per-tick simulation that reproduces
vanilla's known 1.2522-block jump:

| | gravity | apex | airtime | terminal velocity |
|---|---|---|---|---|
| vanilla | 0.0800 | 1.252 | 12t | 3.92/t |
| Moon Walker (Tier 1) | 0.0560 | 1.657 | 16t | 2.74/t |
| **Extreme Gravity** | **0.0280** | **2.866** | **29t** | **1.37/t** |

So it clears a **2.5-block ledge** where Moon Walker clears 1.5 — **173% of Moon
Walker's apex** and nearly double the airtime. Distinct mechanics, not two points
on one slider.

**The operation differs from Moon Walker's deliberately, and this is the durable
finding.** Verified in `AttributeInstance.calculateValue`'s bytecode:

- `ADD_MULTIPLIED_BASE` accumulates **additively** (`value += base * amount`), so
  two reductions sum: -30% and -65% together are -95%.
- `ADD_MULTIPLIED_TOTAL` composes **multiplicatively** (`value *= 1 + amount`),
  which for any amount > -1 **can never reach zero however many stack**.

That matters because **`GRAVITY`'s clamp gives no protection in the dangerous
direction** — its floor is -1.0, so `sanitizeValue` passes 0.0 straight through
(float forever, no way down) and negative values through unchanged (launched
upward permanently). Anti-stacking normally keeps two MOVEMENT effects apart, but
it is a *soft* rule dropped first when the pool empties, so the pairing is
genuinely reachable. Measured:

| stacked with Moon Walker | gravity | apex | airtime |
|---|---|---|---|
| as shipped (`TOTAL`) | 0.0196 | 3.755 | 40t |
| had it used `BASE` | 0.0040 | **9.891** | **150t** (7.5s) |

**Any future gravity effect should use `ADD_MULTIPLIED_TOTAL`.** Moon Walker is
left on `BASE` on purpose — it ships, it is tuned, and changing it would alter an
effect already played.

#### Giant Size: SCALE exists, and vanilla will NOT save you from it
**Verdict: buildable, no blocker.** `minecraft:scale` is a real registered
`RangedAttribute` — **default 1.0, min 0.0625, max 16.0** — read out of the live
registry, not a wiki. It is granted by `LivingEntity.createLivingAttributes()`,
so **players have it**; confirmed by querying
`DefaultAttributes.getSupplier(EntityType.PLAYER)` directly rather than reasoning
from the builder chain. 5x sits well inside the range. No mixin, no faked scaling.

It is also **client-syncable**, so model, hitbox and camera height follow with no
payload of this mod's own.

**The apply-time collision risk is real, and this is the finding that mattered:**

> `Entity.refreshDimensions()` calls `fudgePositionAfterSizeChange(...)` — the
> routine that nudges a grown entity out of blocks it now overlaps — **only after
> an `instanceof Player` check that branches past it for players.** Verified in
> bytecode.

So vanilla explicitly declines to rescue a player who grows inside terrain.
Growing 5x in a 2-block corridor leaves them embedded and suffocating, caused
entirely by the mod. `GiantSizeBehavior.afterApply` mitigates: refresh
dimensions, and if the new bounding box collides, search **upward** a block at a
time (bounded, `MAX_LIFT_BLOCKS = 8`) for a free position and `snapTo` it.

- **Idempotent**, which is mandatory — a player already free collides with
  nothing and is not moved. `apply` runs again on every respawn and rejoin.
- **Upward only**: downward pushes into the ground, sideways has no principled
  search order.
- **Giving up is a valid outcome.** Walled in deep underground, the player
  suffocates — the honest consequence of becoming enormous in a tunnel. Logged,
  not silently swallowed.

#### The survival batch — 3 effects, plus Embrace the Moon's second fall mechanic
Registry is now **47 effects: 23 GOOD, 24 BAD**.

| Effect | Phase / category | Entropy | Mechanism |
|---|---|---|---|
| Slippery Grip | BAD / MOVEMENT | 25-50 | two `setSprinting` mixins |
| Glass Cannon Pact | GOOD / COMBAT | **40-60** | two attributes |
| Phoenix Chambered Heart | GOOD / SURVIVAL | 25-50 | `checkTotemDeathProtection` mixin + run flag |

Glass Cannon Pact sits **above the rest of Tier 2** deliberately: the health cost
is permanent and compounds with whatever a long run has already accumulated.

**Two of the three were revised after their first ship**, and both revisions are
recorded in place below rather than as a separate history: Slippery Grip stopped
blocking sprinting and started punishing it, and Second Chance became **Phoenix
Chambered Heart** with a real vanilla effect stack instead of a bare `setHealth`.
Both id changes follow the established rule — a save from before carries an id
this build no longer defines, skipped with a warning at load.

#### Embrace the Moon now has BOTH fall mechanics, and they don't collide
The doubled `SAFE_FALL_DISTANCE` threshold is joined by a **-50%
`FALL_DAMAGE_MULTIPLIER`**. Stacked, not swapped: the threshold decides *whether*
there is damage, the multiplier scales *how much*.

| fall | vanilla | threshold only | as shipped |
|---|---|---|---|
| 6 blocks | 3 | 0 | **0** |
| 10 blocks | 7 | 4 | **2** |
| 20 blocks | 17 | 14 | **7** |
| 40 blocks | 37 | 34 | **17** |

**Three effects now write to `FALL_DAMAGE_MULTIPLIER`** — this, Featherlight and
Glass Jaw — and no-repeat permits holding them together. Checked on a real
`AttributeInstance` rather than reasoned about:

- **They cannot clobber each other.** Each effect's modifier is keyed on its own
  `Identifier` (`entropymod:effect/<id>`), so the instance holds three distinct
  modifiers and vanilla's `calculateValue` combines all of them.
- **No double-application.** `addOrUpdateTransientModifier` replaces by id, so ten
  re-applications leave *two* modifiers, not twenty — asserted directly.

**The operation differs on purpose, and it matters.** Featherlight (-0.40) and
Glass Jaw (+0.40) are `ADD_MULTIPLIED_BASE`, accumulating additively — exact
inverses that cancel to 1.0, which is their design. The new term is
`ADD_MULTIPLIED_TOTAL`, applied after that pool:

| held | multiplier | effective |
|---|---|---|
| this alone | 1.0 × 0.5 | **0.50** |
| + Featherlight | (1 − 0.4) × 0.5 | **0.30** |
| + Glass Jaw | (1 + 0.4) × 0.5 | **0.70** |
| + both | (1 − 0.4 + 0.4) × 0.5 | **0.50** |

As `ADD_MULTIPLIED_BASE` it would have landed at **0.10** with Featherlight — a
90% reduction neither effect claims. Note the stacking *risk* here is nothing
like `GRAVITY`'s: this attribute floors at 0.0, which is merely full immunity.

#### Slippery Grip: sprinting is a single attribute modifier, and that is the whole effect
**Revised.** It used to force `LivingEntity.setSprinting(boolean)`'s argument to
`false`, so the player simply could never sprint. It now lets the sprint happen
and makes it **half the player's own walking speed**. Walking is untouched.

**Vanilla's sprint boost, javap-verified.** `LivingEntity.setSprinting(boolean)`
is four steps and nothing else:

```java
super.setSprinting(sprinting);                       // the shared entity flag
AttributeInstance i = getAttribute(MOVEMENT_SPEED);
i.removeModifier(SPRINTING_MODIFIER_ID);             // unconditionally
if (sprinting) i.addTransientModifier(SPEED_MODIFIER_SPRINTING);
```

and from `LivingEntity`'s `<clinit>`, `SPEED_MODIFIER_SPRINTING` is
`AttributeModifier(minecraft:sprinting, **0.30000001192092896**,
**ADD_MULTIPLIED_TOTAL**)`.

**So sprinting is not a movement mode — it is one ordinary attribute modifier,
added and removed at a single choke point.** That is the finding that decided the
implementation: this is reachable through attribute modifiers alone, with no
movement mixin and no per-tick correction.

**One modifier does both jobs.** `calculateValue`'s third pass is a *product*
(`e *= 1 + amount` per `ADD_MULTIPLIED_TOTAL` modifier), and every factor is
independent of every other. Writing `W` for the walking total — whatever it is,
including other speed effects in any pool — sprinting is
`W × (1 + 0.3) × (1 + c)`, so choosing `c` with `(1 + 0.3)(1 + c) = 0.5` collapses
the bracket to a constant `0.5` **whatever `W` is**. Cancelling vanilla's +30% and
applying the −50% are the same multiplication; splitting them into two modifiers
would be two numbers that have to agree.

`c = 0.5 / (1 + 0.30000001192092896) − 1 ≈ **−0.6153846**`, and it is computed
from the modifier vanilla has *just added*, read live off the instance, rather
than from the constant. A retune of vanilla's sprint bonus is then absorbed
instead of silently putting the effect off target; the recorded constant is only
the fallback. Measured, both baselines asserted:

| baseline | walking | vanilla sprint | cursed sprint |
|---|---|---|---|
| plain player | 0.1 | 0.13 | **0.05** |
| + Sure Footing (+15%, a *different* pool) | 0.115 | 0.1495 | **0.0575** |

**Walking is untouched by construction, not by care.** The compensator exists
only while sprinting — added at the tail of the same `setSprinting` call that adds
vanilla's, removed at the tail of the one that removes it — so a non-sprinting
player's attribute holds no modifier of this effect at all. The harness asserts
that as **raw bit equality** against a player without the effect, not a tolerance.

**The shape of the two mixins had to change with the mechanism, and this is the
durable lesson.** The old pair were `@ModifyVariable`s that both forced `false`;
chaining was safe *precisely because* both halves only ever forced the same value,
so order could not matter. An action that both **adds and removes** has no such
property: run the server half on the client (where `EffectHooks` answers "no
effect" by design) and it would delete the modifier the client half just added,
with the outcome decided by mixin ordering between two configs. The fix is to
scope each half to the side it is the authority for — the common mixin now checks
`player.level() instanceof ServerLevel`, the client mixin checks `LocalPlayer` —
so exactly one of them ever acts on a given entity. **Order-independent by
construction rather than by luck.**

The client half is still load-bearing, but its job is narrower than before: since
`MOVEMENT_SPEED` is client-syncable, the server's modifier set (vanilla's sprint
modifier *and* the compensator) reaches the client anyway. The client mixin is a
**prediction** fix — it stops the one-packet-latency speed pop at the start of
every sprint, and computes exactly what the incoming sync will confirm.

Two smaller rules the shared `SlipperyGripSprint` helper exists to hold:

- **`addOrUpdateTransientModifier`, never `addTransientModifier`.** `setSprinting(true)`
  is called repeatedly with the same value — vanilla's own line removes and re-adds
  every time — and the plain add throws `IllegalArgumentException` on a duplicate id.
  Here the project-wide idempotency rule is load-bearing on the *ordinary* path,
  not only on respawn.
- **The effect is no longer a `HookEffectBehavior`.** It has one thing to do on
  `apply`: a player who acquires the curse *while already sprinting* would keep
  vanilla's untouched bonus until the next state change. `apply` re-runs the same
  update, which is "set to X" rather than "adjust by X", so respawn/rejoin
  re-application needs no freshness check.

#### Phoenix Chambered Heart: ride the Totem of Undying's own escape hatch
The hook is **`LivingEntity.checkTotemDeathProtection(DamageSource)`**. Its
caller in `hurtServer` is, javap-verified:

```java
if (this.isDeadOrDying()) {
    if (!this.checkTotemDeathProtection(source)) {
        ... death sound, die(source) ...
    }
}
```

So **returning `true` skips the death branch outright** — no death message, no
drops, no respawn screen — because vanilla's own control flow says so, rather
than because each was suppressed individually.

**Two consequences that decide the implementation:**

- **Restoring health is mandatory, not decoration.** This runs *after* health has
  been reduced to zero. A `true` return with no `setHealth` leaves the player
  alive on an empty bar and dead again next tick. Vanilla's own totem branch does
  the same `setHealth` for the same reason.
- **The `BYPASSES_INVULNERABILITY` check is kept**, mirroring vanilla's own first
  line: `/kill` and the void still kill. An effect that survived `/kill` would be
  a debugging trap.

Injected at HEAD and cancelling, so the Heart is checked **before** a totem in
hand — the run's one-shot is spent and the totem is kept. `checkTotemDeathProtection`
is `private`, so the subclass-override trap cannot apply; it does run for every
living entity, which is what the `instanceof Player` guard is for.

#### The granted outcome is three real vanilla effects — the numbers, verified
**Revised.** The first version set the player to one heart and stopped. The
trigger, the hook and the run flag are unchanged; only the outcome is different,
and it is now three ordinary `MobEffectInstance`s — the same objects a potion or a
beacon hands out. **Nothing here reimplements healing or absorption.**

| effect | amplifier | duration | what vanilla's formula actually produces |
|---|---|---|---|
| Regeneration X | 9 | 100t (5s) | **1.0 HP every tick** — up to **100 HP** healed |
| Health Boost X | 9 | 600t (30s) | **+40.0 max health** (20 → **60**, 30 hearts) |
| Absorption X | 9 | 600t (30s) | **40.0 absorption HP** (20 gold hearts), instantly |

Net: a **100 HP pool** at the instant the killing blow is refused — 60 max health,
filled in about 3 seconds, on top of 40 absorption available immediately.

**Amplifier 9 is level X, confirmed not assumed.** Vanilla builds the label as
`"potion.potency." + amplifier` — from the `makeConcatWithConstants` bootstrap
entry in `PotionContents.getPotionDescription`, since the string is only reachable
through the bootstrap-method table — and the shipped lang has
`potion.potency.1 = "II"`. So displayed level = amplifier + 1. The arithmetic below
says the same thing independently.

- **Health Boost and Absorption scale by one shared rule.**
  `MobEffect$AttributeTemplate.create(int amplifier)` is exactly
  `new AttributeModifier(id, amount * (amplifier + 1), operation)`. Both register
  `amount = 4.0` with `ADD_VALUE` — Health Boost on `MAX_HEALTH`, Absorption on
  `MAX_ABSORPTION` — so both are `4.0 × 10 = 40.0` at level X.
- **Absorption also *fills* what it grants.** `AbsorptionMobEffect.onEffectStarted`
  is `setAbsorptionAmount(max(getAbsorptionAmount(), 4 * (amplifier + 1)))`, so the
  40 HP arrive immediately. Health Boost does **not** — it raises the ceiling only,
  which is why Regeneration is a third grant rather than a flourish.
- **Regeneration X ticks every single tick, and this saturates.**
  `shouldApplyEffectTickThisTick(duration, amplifier)` is
  `int i = 50 >> amplifier; return i > 0 ? duration % i == 0 : true`. At amplifier
  9, `50 >> 9 == 0` → the `true` branch, i.e. every tick; `applyEffectTick` heals
  `1.0f` while `health < maxHealth`. **Saturation begins at amplifier 6**, so level
  X is well past it and a larger amplifier would change nothing — the same
  saturation shape as Exposed's 1.25 detection cap and the retired crop hook's 26x.

**The `setHealth` is still mandatory, and none of the three can replace it.** The
hook runs *after* health has hit zero: Health Boost raises the ceiling without
raising current health, Absorption is a separate pool the death check does not
consult, and Regeneration's first tick has not happened yet. The player is put on
**1.0** first — the same value and the same reason as vanilla's own totem branch —
and Regeneration fills the boosted bar from there in ~59 ticks, inside its 100-tick
window.

**Composition with the permanent health effects: additive, no conflict.** Health
Boost is an ordinary `ADD_VALUE` modifier on `MAX_HEALTH` — the same attribute and
operation Thick Hide (+4.0), Brittle Bones (−4.0) and Glass Cannon Pact (−2.0) use.
They cannot clash, for the reason already recorded for the fall-damage trio:
**every modifier carries its own `Identifier`** (`minecraft:effect.health_boost`
against `entropymod:effect/<id>`), so they coexist on one `AttributeInstance` and
`calculateValue` sums the whole `ADD_VALUE` pool. A run holding Glass Cannon Pact
and Brittle Bones sits at 14.0 normally and **54.0** for the 30 seconds this is up,
and drops cleanly back to 14.0 after — asserted in both directions.

**Expiry is vanilla's, and leaves nothing dangling.** Verified end to end, because
a temporary max-health bonus is exactly the shape that strands a player above
their own ceiling. On the tick an effect expires,
`MobEffect.removeAttributeModifiers` drops its modifier **strictly by the
template's own id** (so the mod's modifiers are untouched), which marks the
instance dirty; `LivingEntity`'s effect loop ends in `refreshDirtyAttributes()` →
`onAttributeUpdated(...)`, whose first two branches are:

```java
if (MAX_HEALTH)     { if (getHealth() > max) setHealth(max); }
if (MAX_ABSORPTION) { if (getAbsorptionAmount() > max) setAbsorptionAmount(max); }
```

`MAX_ABSORPTION`'s registered default is **0.0**, so the absorption pool drains
itself. Regeneration holds no modifier at all and simply stops. **There is no
mod-side timer and nothing to clean up** — which is the whole reason for granting
real effects instead of imitating them.

**One cosmetic gap, and its fix.** Vanilla's lang defines `potion.potency.0`
through `.5` only, because no vanilla source produces an amplifier above 5 — so
level X would render as the raw key `potion.potency.9` in the inventory effect
list. Lang files from *every* namespace are merged into one map, so the mod's own
`assets/entropymod/lang/en_us.json` defines `.6`–`.9`. Worth knowing generally:
**a mod can supply missing `minecraft:` translation keys.**

**"Once per run" is a run flag, not the acquired set** — one
`optionalFieldOf("second_chance_used", false)` in `EntropyManager`'s existing
codec, exactly the store and shape Second Guess uses. **The key keeps its
pre-rename spelling deliberately:** renaming it would hand a fresh save back to
every world that had already spent one, since `optionalFieldOf` would find nothing
under the new name and default to `false`. The Java field name is cosmetic; the
codec key is not. Consuming does two things and **only the first enforces
"once"**:

1. The persisted flag is set. Survives respawn, relog and save/reload, and
   **re-acquiring cannot refund it**.
2. The id is dropped from `AcquiredEffects` — presentation, not enforcement, and
   it deliberately makes the effect eligible to be offered again, which the flag
   renders inert.

A design resting on the acquired set alone would eventually be wrong: the repeat
fallback can legitimately re-offer an already-taken effect once a phase's pool
empties. All of this is asserted, including that an *unspent* Heart also survives
a reload — the flag is not quietly defaulting to spent.

**`AcquiredEffects.remove` is new and is not a general un-pick.** Effects are
permanent; it exists for the one shape that consumes itself. Do not reach for it
to build a temporary effect.

#### Slippery Grip: the sprint-jump bypass, and the sweep that should have happened first
**Reported as "sprint-jumping ignores the curse". It did, and the cause was not a
broken mixin.** The hypothesis going in was a separate forward-velocity boost on
sprint-jumps; that was **confirmed**, and a second bypass was found alongside it
that turned out to matter more.

**Vanilla rewards sprinting in three independent places** — found by sweeping
`isSprinting()` across the movement path, which is the diagnostic that should
precede any attribute-based movement effect:

| # | site | what it grants | reads the attribute? |
|---|---|---|---|
| 1 | `LivingEntity.setSprinting` | `MOVEMENT_SPEED` x1.3 | yes — this is the modifier |
| 2 | `LivingEntity.jumpFromGround` | **flat +0.2 blocks/tick** forward | **no** |
| 3 | `Player.getFlyingSpeed` | air accel `0.02 -> 0.025999999` | **no** |

Bonus 2, javap-verified — the `isSprinting` branch of `jumpFromGround`:

```java
addDeltaMovement(new Vec3(-sin(g) * 0.2, 0.0, cos(g) * 0.2));   // g = yRot * 0.017453292f
```

**Bonus 3 is the one that made this severe**, and it is the durable finding:

```java
getFrictionInfluencedSpeed(f) =
    onGround() ? getSpeed() * (0.21600002f / (f*f*f))
               : getFlyingSpeed();
```

**While airborne `MOVEMENT_SPEED` is not consulted at all.** For the twelve-odd
ticks of every jump the compensator was not outvoted, it was *switched off* — and
a player who jumps continuously spends most of their time in that state. Note
`0.025999999 / 0.02` is `1.3`, the same 1.3 as the modifier, so vanilla applies
its sprint bonus twice by two unrelated routes.

**The magnitudes, from a per-tick model validated against three published vanilla
figures before anything was concluded from it** (walking 4.3172, sprinting
5.6123, sprint-jumping 7.1263 b/s — all reproduced from javap-verified constants;
the model is `src/harness/java/com/entropymod/harness/SprintModel.java`, and it is
Minecraft-import-free like `CropSchedule` and `TramplePath`):

| | vanilla | curse, speed modifier only | as shipped |
|---|---|---|---|
| walking | 4.3172 | 4.3172 | 4.3172 |
| sprinting, ground | 5.6123 | 2.1586 | 2.1586 |
| **sprint-jumping** | 7.1263 | **6.3298** | **2.7409** |

The middle column is the bug: **89% of vanilla's sprint-jump speed retained, 2.93x
the cursed ground sprint, and half again faster than simply walking** — the curse
was not evaded, it was inverted into a reason to sprint. **Scaling only the jump
impulse gives 5.0794 b/s, still faster than walking**; both bonuses are needed, and
fixing the reported one alone would have looked like a fix and not been one.

#### The fix: one factor, applied to all three, is exact rather than approximate
Vanilla's horizontal movement is **linear and homogeneous** in the triple (ground
acceleration, air acceleration, jump impulse) — the ground recurrence
`v <- 0.546 v + a` is linear, the airborne one `v <- 0.91 v + a` is linear, the
impulse is added, and the vertical motion that sets the airtime is untouched. So
scaling all three by one factor scales **every** sprinting motion by exactly that
factor, whatever the player is doing.

`SlipperyGripBehavior.sprintScale(v) = SPRINT_FRACTION / (1 + v)` = **0.5/1.3 =
0.3846**, and `compensatorAmount` is now *derived from it* (`sprintScale - 1`)
rather than restated, so the three halves cannot drift apart. Both new mixins read
it via `SlipperyGripSprint.sprintScaleFor`, off vanilla's **live**
`minecraft:sprinting` modifier — same discipline as the existing compensator.

**The check that proves it is the right rule, not merely a working one:**
`7.1263 / 5.6123 = 1.2698` and `2.7409 / 2.1586 = 1.2698`. Sprint-jumping is still
worth the same 27% over flat-out sprinting that it is in vanilla. **The system is
scaled, not clipped**, which is what keeps the movement legible instead of merely
slow — and it is asserted, so a later retune of one branch alone will fail.

#### Two more javap findings from that fix
- **`ServerPlayer` DOES override `jumpFromGround`** — exactly the subclass trap —
  but its bytecode opens with `invokespecial Player.jumpFromGround` before the
  jump stat and food exhaustion, so the super call is unconditional and a
  `LivingEntity` injection is always reached. Checked, not assumed.
- **`Player` overrides `getFlyingSpeed` and never calls `super`.** Targeting
  `LivingEntity.getFlyingSpeed` would build green and never run for a player.
  `Player` is the outermost override (`Avatar`, `ServerPlayer` and `LocalPlayer`
  do not override it), and its only consumer is the `getFrictionInfluencedSpeed`
  branch above — so nothing else can be disturbed.

**`@ModifyArg`, not `@Redirect`, when two sides share a call site.** The common and
client halves both target `jumpFromGround`'s single `addDeltaMovement(Vec3)` call;
**two `@Redirect`s on one instruction is an apply-time conflict**, whereas
`@ModifyArg` handlers chain and each side returns the vector untouched when it is
not the authority. Side scoping is still required (`ServerLevel` / `LocalPlayer`)
— see the shape rule in CLAUDE.md — because scaling twice would square the factor.

**Both client halves are load-bearing, unlike Slashed Pockets' cosmetic gap.**
Neither bonus is an attribute, so there is nothing for the server to sync; each
side computes its own, and a server-only fix would leave the player visibly
lurching at vanilla speed and be corrected only by rubber-banding.

**Known limit, stated rather than left to be found: creative flight is untouched.**
`getFlyingSpeed`'s `abilities.flying` branch rewards sprinting on a different basis
(x2, not x1.3) and flight ignores `MOVEMENT_SPEED` entirely, so a run holding
Creative Flight has always been able to fly out from under this curse and still
can. Extending the effect there is a decision about how two effects compose, not
part of repairing this one.

#### "Releasing Ctrl doesn't stop sprinting" — INVESTIGATED, verdict: vanilla. No fix.
Reported as a possible regression from the sprint mixins: releasing the sprint key
while still holding forward does not end the sprint; it persists until forward is
released too. **That is vanilla's own behaviour, unchanged by this project.**
Recorded because it looks exactly like a stuck-state bug the mixins could have
caused, and re-deriving the answer would cost a session.

**`Input.sprint()` is read EXACTLY ONCE in `LocalPlayer.aiStep`** — a grep of the
method's bytecode returns a count of 1 — and that one read is the *start* branch,
at offset 432:

```java
// offsets 425-441: the only consumer of the sprint key in the whole method
if (this.input.keyPresses.sprint()) this.setSprinting(true);

// offsets 443-481: the stop path, which never consults sprint()
if (this.isSprinting()) {
    if (this.isSwimming()) { if (shouldStopSwimSprinting()) setSprinting(false); }
    else                   { if (shouldStopRunSprinting())  setSprinting(false); }
}
```

and `shouldStopRunSprinting()`, read off its own bytecode:

```java
return !isSprintingPossible(getAbilities().flying)          // food <= 6, shallow water, restricted
    || !input.hasForwardImpulse()                           // <-- the actual stop condition
    || (horizontalCollision && !minorHorizontalCollision);
```

**So the sprint key is a latch, not a hold.** It *begins* a sprint; the only things
that *end* one are losing forward impulse, failing `isSprintingPossible`, or a
major horizontal collision. `ClientInput.hasForwardImpulse()` is exactly
`moveVector.y > 1.0E-5f` — pure input, no speed term — so "sprint persists until W
is released" is a literal restatement of the shipped stop condition. (The
double-tap-forward route via `sprintTriggerTime`, offsets 376-422, is a second
*start* path and equally irrelevant to stopping.)

**Ruling out this project, checked rather than argued:**

- **No project source calls `setSprinting(boolean)` at all.** Every occurrence in
  `src/` is a javadoc mention, a *read* of `isSprinting()` used as a guard, or the
  `@Inject(method = "setSprinting", at = @At("TAIL"))` declaration itself.
- **Neither sprint mixin can alter the flag or the argument.** Both are plain
  TAIL `@Inject`s with a bare `CallbackInfo` — no `cancellable = true`, no
  `ci.cancel()`, no `@ModifyVariable`, no `@Overwrite`. The only `@ModifyVariable`
  in the file is a javadoc line describing the **removed** first version, which
  *did* force the argument false. That version is gone, and this report is what
  its ghost would look like if it were not.
- **Nothing on the stop path reads speed.** `shouldStopRunSprinting`,
  `isSprintingPossible`, `isMovingSlowly`, `isMobilityRestricted` and
  `hasEnoughFoodToDoExhaustiveManoeuvres` between them contain **zero** references
  to `getSpeed`, `MOVEMENT_SPEED`, `getAttributeValue` or `getDeltaMovement`. So
  the compensator cannot reach the state machine even indirectly — which is the
  non-obvious half, since a speed-derived stop condition would have made Slippery
  Grip change sprint *timing* as a side effect of changing sprint *speed*.
- The one nearby piece of project code is `KeyboardInputMixin`, which rebuilds the
  `Input` record for Randomized Controls / Random Jump — and it passes
  `in.sprint()` through **unchanged**. (It does permute `moveVector`, so under
  Randomized Controls the key that supplies forward impulse is not W; that is that
  effect's documented behaviour, not this one's.)

**The general lesson, and the reason this is filed next to the sprint-jump
finding:** the previous session's bug was real and the mixins *were* at fault, so
the prior for "the mixins did it again" was reasonable — and wrong. The cheap
discriminator is to locate the vanilla state machine and count the reads of the
input in question **before** looking at the mod at all. One `grep -c` on
`aiStep`'s bytecode settled this; reasoning from the mixins would not have, because
their shape is consistent with either answer.

#### Phoenix Chambered Heart's remaining kit: Speed III, Blindness, the Wither sting
Added to the **same** trigger moment as the three grants above, not on any schedule
of their own.

| grant | amplifier | duration | what vanilla actually produces |
|---|---|---|---|
| Speed III | 2 | 600t (30s) | **+0.6 `ADD_MULTIPLIED_TOTAL`** on `MOVEMENT_SPEED` = **x1.6** |
| Blindness | **0** | 100t (5s) | nothing amplifier-sensitive at all — see below |
| `entity.wither.death` | — | — | played to the rescued player only |

**Speed III is exact, and needs no simulation.** `MobEffects`' `<clinit>` registers
Speed as `MOVEMENT_SPEED`, `0.20000000298023224`, `ADD_MULTIPLIED_TOTAL`, and
`AttributeTemplate.create` scales by `amplifier + 1` → **0.6000000089406967** at
amplifier 2. Ground speed is *linear* in the attribute, so the attribute multiplier
**is** the speed multiplier: **4.3172 -> 6.9075 b/s** walking, **5.6123 -> 8.9797**
sprinting. Amplifier 2 = displayed III by the same `"potion.potency." + amplifier`
convention confirmed for the level X grants, and it sits inside vanilla's own
`potion.potency.0`–`.5` lang range, so **no mod-side key is needed** (unlike the
level X grants).

Because the operation is `ADD_MULTIPLIED_TOTAL` it composes as a **product**:
sprinting during the window is `x1.3 x 1.6 = x2.08` of walking base, and **a run
also holding Slippery Grip keeps that curse intact** — the compensator is a
separate factor in the same product, so sprinting stays at half the (now boosted)
walking speed rather than one effect cancelling the other.

**Blindness's amplifier is 0 because no other value would mean anything**, and this
was verified as an *absence* rather than assumed from "it has no levels". Vanilla
registers it as a **bare `new MobEffect(HARMFUL, 2039587)`** — the plain class, not
a subclass — with **no `addAttributeModifier` call attached**. The harness drives
`createModifiers` at amplifiers 0–9 and asserts **zero** modifiers at every one, and
asserts the concrete class is `MobEffect` itself, so nothing can read an amplifier.
A higher value would change the tooltip and nothing else.

**The sound is player-only, and that took a packet.** `SoundEvents.WITHER_DEATH`
(`entity.wither.death`) is a plain `SoundEvent`, **not** a `Holder.Reference`, so it
is wrapped with `BuiltInRegistries.SOUND_EVENT.wrapAsHolder(...)` — asserted to come
back as `Kind.REFERENCE`, so the packet carries a registry id rather than inlining
the whole definition — and sent as a `ClientboundSoundPacket` to
`player.connection`.

**Every `Level.playSound` overload is a broadcast**, and this is the trap worth
recording: its `Entity` parameter is the player to **exclude**, not the one to
target, and vanilla's own `Player.playServerSideSound` passes `null` there, i.e.
tells everyone. Reaching for it would read as correct and be wrong. There is no
`playNotifySound` on `ServerPlayer` in this version. **Broadcasting instead is a
one-line change** to
`level.playSound(null, x, y, z, SoundEvents.WITHER_DEATH, SoundSource.PLAYERS, 1f, 1f)`.

#### Danger Sense: Glowing is on the MOB, and cannot be scoped to one observer
**Verdict: buildable as specified, with one real limitation that is not fixable
from an effect.** The mechanism was confirmed end to end rather than assumed:

```java
LivingEntity.isCurrentlyGlowing()                       // override
    = (!level().isClientSide && hasEffect(MobEffects.GLOWING))
      || super.isCurrentlyGlowing();

Entity.isCurrentlyGlowing()
    = level().isClientSide ? getSharedFlag(6) : hasGlowingTag;

LivingEntity.updateDirtyEffects() -> updateGlowingStatus()
    = setSharedFlag(6, isCurrentlyGlowing());
```

So the Glowing `MobEffectInstance` is applied **to the target mob, server-side**,
and drives shared entity flag 6. Two consequences:

- **No per-tick push of our own is needed.** `updateGlowingStatus` is reached from
  `updateDirtyEffects`, i.e. exactly when the effect set changes. Adding the
  effect is sufficient.
- **The glow is visible to EVERY player tracking the mob, not only the holder.**
  Flag 6 lives in `SHARED_FLAGS_ID` synced data. **There is no per-viewer glow
  anywhere in vanilla** — no API, no packet, nothing to piggyback on. Making it
  private would mean rewriting the tracked-data packet per connection: real work,
  not a flag. Reported rather than silently decided; this project is
  singleplayer-scoped so in practice there is no observable difference.

**Glowing is a bare `MobEffect(NEUTRAL, 9740385)`** — no subclass, no attribute
template — so like Blindness the amplifier is meaningless. Asserted as zero
modifiers at amplifiers 0–4.

#### Refresh-and-expire beats add/remove when you don't own the state
Danger Sense grants a **20-tick** glow and re-grants it every **10 ticks** while
the mob is in range. It never calls `removeEffect`.

**That is not laziness, it is the only correct option.** A blanket
`removeEffect(GLOWING)` would also strip a glow that came from a spectral arrow
or a command, and the effect has no way to tell whose glow it is. Re-granting
cannot damage another source either: `MobEffectInstance.update` keeps the
stronger/longer of the two, so a spectral arrow's 10 seconds survives our
1-second refreshes intact.

**The stated cost is a trailing glow of ≤1s after a mob leaves the radius**, which
also removes boundary flicker. The harness pins `scan < duration <= 2 * scan` so a
later retune cannot silently reintroduce either flicker or a long lingering glow.

**Generalises: when granting vanilla state you do not exclusively own, prefer a
short refreshed grant over explicit removal.** Expiry is free, composes with other
sources, and needs no bookkeeping — the same reason Phoenix Chambered Heart grants
real `MobEffectInstance`s instead of imitating them.

#### An entity query is O(entities), NOT O(volume) — the radius comparison that misleads
The instinct is to compare Danger Sense's 32-block radius against Green Thumb's 8
and worry. **The comparison is invalid**, and the reason is the durable finding:

| | Green Thumb | Danger Sense |
|---|---|---|
| what is scanned | block positions | entities |
| box | 17³ = **4,913** | 65³ = **274,625** |
| real cost | O(volume) | **O(entities in the box)** |

`ServerLevel.getEntitiesOfClass(AABB, ...)` is served by the level's entity
section storage, so cost is proportional to entities *present*, bounded by the mob
cap — typically a handful. A 274,625-position block sweep would be infeasible;
the entity query at the same radius is nearly free, and **widening the radius is
cheap in a way widening a block scan never is.**

Cost, in the project's usual form: **O(players holding it × entities in a 65-block
box) every 10 ticks**, each hit costing one `instanceof`, one squared-distance
compare and at most one `addEffect`. Nothing runs when nobody holds it.

**The AABB is a box and the effect is a sphere**, so a `distanceToSqr` filter
follows the query. Without it the corners reach `32 × √3 = 55.4` blocks — a **73%
over-range** that would be nearly impossible to spot in play. Asserted in both
directions, including at the corner distance specifically.

**"Hostile" is `net.minecraft.world.entity.monster.Enemy`**, vanilla's own marker
interface — not `MobCategory.MONSTER`, which is a *spawning* category answering a
different question. Boundary cases that follow, recorded so they are not filed as
bugs: endermen and zombified piglins **do** glow; wolves, bees and iron golems do
**not**, even when actively hostile, because their hostility is a state rather
than a type.

#### Double Jump: `makeJump()` cannot work mid-air, and jumping is client-only
**Two findings, both of which redirected the implementation.**

**1. Random Jump's mechanism does not transfer.** The obvious move is
`ClientInput.makeJump()`. `LivingEntity.aiStep`'s jump block is, javap-verified:

```java
if (this.jumping && this.isAffectedByFluids()) {
    ...
    else if ((this.onGround() || (inWater && fluidHeight <= threshold))
             && this.noJumpDelay == 0) { this.jumpFromGround(); this.noJumpDelay = 10; }
} else { this.noJumpDelay = 0; }
```

The jump is **gated on `onGround()`**. A forced press while airborne reaches that
branch and is discarded — the effect would appear broken rather than absent.

**`jumpFromGround()` itself has no such gate.** Its only guard is
`getJumpPower() <= 1e-5`; it then sets `deltaMovement.y = max(jumpPower, y)` and
adds the sprint impulse. Calling it directly mid-air is a real jump with correct
height, sprint behaviour and (on `ServerPlayer`) the jump statistic and food
exhaustion. Same discipline as Green Thumb: **drive the schedule yourself, perform
the change through vanilla's own transition.**

**2. Player jumping is entirely client-driven.** `LivingEntity.jumping` is written
in exactly one place for a player — `LocalPlayer.applyInput()` — and
**`ServerPlayer` never writes it at all** (zero `putfield`s). The server never runs
the jump block for a player and has no jump state machine to keep in step with. So
there is **no server half to write** and none of the two-sided scoping problem
Slippery Grip's mixins needed; the motion reaches the server as ordinary movement
packets, exactly as a normal jump does.

Driven from `END_CLIENT_TICK` rather than a fifth mixin on the movement path. The
jump is a velocity change consumed by the next tick's movement, so the one-tick
offset is imperceptible.

#### The charge is read from `onGround()`, and every refused state was decided
**Reading the charge from `onGround()` rather than counting jumps is what makes a
third jump impossible by construction** — there is no counter to get out of step,
and walking off a ledge without jumping still grants exactly one air jump.

The rising edge is also consumed on the ground, which is what forces a
release-and-press for the second jump instead of a held key spending the charge on
the tick after takeoff.

**Every state was decided explicitly**, because "does nothing" and "is broken" are
indistinguishable to a player:

| state | decision | why |
|---|---|---|
| ordinary fall / after a normal jump | **jumps** | the effect |
| creative flight (`abilities.flying`) | **refused** | vertical movement already unlimited; a spent charge would be an invisible no-op |
| elytra (`isFallFlying()`) | **refused** | an upward poke mid-glide fights the flight model and reads as a stutter |
| water / lava | **refused** | vanilla already routes a held jump to `jumpInLiquid` (continuous upward motion); spending the charge there would silently disarm the effect for the moment the player surfaces |
| ladder / vine (`onClimbable()`) | **refused** | already free vertical movement, and a charge spent there is one not available on the fall after |
| riding | **refused** | the jump would apply to the passenger, not the mount |

**In every refused state the charge is NOT consumed** — that is the half that
matters, and it is asserted. So is the follow-on: holding the key *through* a
refused state and then leaving it must not auto-fire a jump the player never
asked for, which is why the held flag is updated on every tick regardless of
outcome.

`DoubleJumpState` is **free of Minecraft imports** — same discipline as
`MovementScramble` and `TramplePath` — specifically so all of the above is driven
headlessly against shipped code. Note the client driver itself is **not**
harness-reachable: the harness classpath is the main source set only, the same
property that pushed the keybind snapshot to server-side persistence.

#### Double Jump's real bug: the state machine was right, the SAMPLING POINT was wrong
Reported as "it just instantly jumps, and doesn't let me double jump". **This is
the most valuable bug in the project so far, because it shipped with a green
harness and the harness was testing a state that cannot occur.**

**Root cause — hypothesis (a), with a precise mechanism.** Inside
`LivingEntity.aiStep`, javap-verified by offset:

| offset | what |
|---|---|
| 293 | profiler `push("jump")` |
| **460** | **`jumpFromGround()`** |
| 486 | profiler `push("travel")` |
| **615** | **`travel()`** → `travelInAir` → `move()` — *and `move()` is what writes `onGround`* |

The driver runs on `END_CLIENT_TICK`, i.e. after all of that. **So on the very
tick the player jumps from the ground, `onGround()` already reads false.** What
the driver actually observed:

| tick | in game | observed | old machine |
|---|---|---|---|
| N-1 | standing, key up | held=false, ground=true | recharge → 1 charge |
| N | key pressed; vanilla jumps; travel lifts the player | held=**true**, ground=**false** | rising edge + airborne + charge → **air jump fires here** |
| N+1 | rising, key held | held=true, ground=false | not rising; charge already spent |

Both jumps landed on the same tick. The visible result is **not** a doubled leap —
`jumpFromGround` sets `deltaMovement.y = max(jumpPower, y)`, so it re-raises y to
full jump power one tick in rather than adding, giving a slightly longer,
stronger-feeling single jump. (The sprint impulse **is** additive, so a sprinting
player got that twice.) And the charge was gone before the player was meaningfully
airborne. That is exactly both halves of the report.

**Note (b) was a real symptom but not the cause** — the charge *was* consumed
before the player could use it, but as a consequence of (a), not independently.

**The fix** is one guard, `leftGroundThisTick = wasOnGround && !onGround`, encoding
the rule: *a press first observed on the tick the player left the ground belongs to
the ground jump.* It is consumed, not spent. The cost is bounded and correct rather
than a fudge — pressing jump on the exact tick you walk off a ledge is a press
vanilla itself turned into a ground jump, because `onGround()` was still true when
`aiStep`'s jump block ran.

**The durable lesson, and it generalises well beyond this effect:**

> **A headless test of a tick-sampled state machine must model the SAMPLING POINT,
> not the idealised event sequence.**

The old test fed `tick(held=true, onGround=true)` for the press tick — a
combination `END_CLIENT_TICK` can never observe. The logic was correct in
isolation and wrong in place. This is a *fifth* failure mode alongside the four in
CLAUDE.md, and unlike those it is not about mixins at all: it is about where in the
tick your code reads state. **When adding a tick-driven effect, first establish
what your hook observes relative to the vanilla code you care about — by offset,
not by intuition.** The harness now drives the real order, and the regression check
fails against the old implementation.

Corollary already applied: the effect now emits one DEBUG line per air jump. It has
no sound, no message and no HUD, so "fired on the wrong tick" and "did not fire"
were indistinguishable from the player's seat — the same reason Clumsy Digger
logs its procs.

#### Ore Sense: render mechanism mapped in full — and why it STOPPED at the renderer
> **Supersedes the previous Ore Sense entry below on two points, both of which
> were wrong.** Read this one.

**The detection layer is built and tested; the renderer is NOT, and the effect is
deliberately not registered** in either `EffectRegistry` or `EffectBehaviors` — a
registered effect that draws nothing would be a dead entry in the roll pool, which
is worse than an absent one. The harness asserts that absence so it cannot be
half-shipped by accident.

**Correction 1 — `debugFilledBox()` is NOT see-through.** The previous entry
called `RenderPipelines.DEBUG_FILLED_BOX` "the nearest vanilla precedent" for
render-through-terrain. It is not a precedent at all: `DEBUG_FILLED_SNIPPET` is
built with `new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false)` — an
ordinary depth **test**, merely without depth **write**. Debug boxes are occluded
by terrain like anything else. The see-through value is `CompareOp.ALWAYS_PASS`,
which exists but is used by no render type that is publicly reachable.

**Correction 2 — the whole construction path is closed to mods.** This is the part
that stopped the work, and none of it was visible last session:

| what you need | visibility |
|---|---|
| `RenderPipeline.builder(Snippet...)` | **public** ✅ |
| `RenderPipeline.Builder.with*` (shaders, format, depth, cull, colour target) | **public** ✅ |
| `RenderSetup.builder(RenderPipeline)` / `RenderSetupBuilder` | **public** ✅ |
| **`RenderType.create(String, RenderSetup)`** | **package-private** ❌ |
| `RenderType`'s constructor | private ❌ |
| `RenderPipelines.MATRICES_PROJECTION_SNIPPET`, `DEBUG_FILLED_SNIPPET` | **private** ❌ |
| `RenderPipelines.register`, `PIPELINES_BY_LOCATION` | **private** ❌ |
| a Fabric API for registering a render pipeline | **does not exist** ❌ |

`FabricRenderPipeline` exists in `fabric-rendering-v1` and is **not** it — its only
member is `usePipelineDrawModeForGui()`. A scan of the Fabric API jars found no
pipeline-registration hook of any kind.

So a working see-through render type needs **two accessor mixins into vanilla
rendering internals**: an `@Invoker` for `RenderType.create`, and an `@Accessor`
for one of the private snippets (the snippets carry the projection-matrix uniforms
the `core/position_color` shaders require — building a pipeline from a bare
`builder()` means declaring those uniforms by hand). That is a materially
different risk class from anything this project has done: the Camera mixin, its
only render-adjacent precedent, is a single `@Redirect` on a public method.

**Shader compilation is the remaining unknown.** `ShaderManager.apply` calls
`RenderPipelines.getStaticPipelines()` and `GpuDevice.precompilePipeline(pipeline,
shaderSource)` on resource reload — registered pipelines only. `GpuDevice
.precompilePipeline(RenderPipeline)` *is* public and `clearPipelineCache()` exists,
which strongly implies the device caches compiled pipelines keyed on the object and
would compile on first use. **Strongly implies is not verified**, and this project
does not ship rendering on an inference.

**What IS built and verified (headlessly):**

- **The block set is a mod-supplied tag**, `entropymod:ore_sense_targets`, because
  **there is no `#minecraft:ores` tag** — `BlockTags` has eight per-material tags
  and no union. The JSON is those eight plus **`minecraft:ancient_debris` and
  `minecraft:nether_quartz_ore`, which are in none of them and are included
  deliberately** — an ore sense silent on ancient debris would read as a bug, not a
  scope decision. `nether_gold_ore` needs no special case; it is already inside
  `#minecraft:gold_ores`, and the harness pins that by reading vanilla's shipped
  JSON rather than asserting it.
- **Client-side only.** The client already holds the blocks in its `ClientLevel`,
  so there is no server involvement and no payload beyond the existing
  `ClientEffectsPayload` bit.
- **Cost: O(4,913) block reads every 20 ticks** — deliberately the identical volume
  and cadence to Green Thumb's rescan, this project's known-safe size, amortising
  to ~246 reads per tick. The renderer would read the **cache**, never rescan:
  scanning per frame would be 4,913 × 60 ≈ **295,000 block reads a second**.
- **The sphere-vs-box correction is applied and asserted.** A bare 17-cube reaches
  `8 × √3 = 13.86` blocks at its corners — a 73% over-range that would read as "the
  radius is just bigger than 8". All eight corners are asserted rejected.
- `BlockPos.betweenClosed` yields a **mutable cursor**, so entries are stored
  `.immutable()` — the same trap Green Thumb's sweep documents.

**To finish it in one pass:** add the two accessor mixins; build a pipeline from
the accessed snippet with `DepthStencilState(ALWAYS_PASS, false)`, QUADS,
`POSITION_COLOR`, `core/position_color`, `BlendFunction.TRANSLUCENT`; wrap it via
`RenderSetup.builder(pipeline).createRenderSetup()` and the invoked
`RenderType.create`; draw from `LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN` using
`LevelRenderContext.poseStack()` + `bufferSource()`; call
`GpuDevice.precompilePipeline` once at client init if first-use compilation turns
out not to happen. **Then look at it before calling it done.**

#### Ore Sense: INVESTIGATED, NOT BUILT — findings, and why it stopped here
**No code was written for this effect and it is not registered.** The
investigation is complete and is recorded because it is the expensive part; the
renderer is not, and shipping unverified render code would break this project's
own rule that an effect is done when a change has been *observed*, not when it
compiles.

**Finding 1 — there is no `#minecraft:ores` tag.** `BlockTags` ships only
per-material tags: `COAL_ORES`, `IRON_ORES`, `COPPER_ORES`, `GOLD_ORES`,
`REDSTONE_ORES`, `LAPIS_ORES`, `DIAMOND_ORES`, `EMERALD_ORES`. There is no union
tag, so "ores" must be assembled from those eight — and note that **ancient debris
and nether quartz ore are in none of them**, while `GOLD_ORES` *does* include
nether gold ore. Resolve the contents by reading the shipped tag JSON out of the
jar, exactly as Clumsy Digger's harness check does for
`#minecraft:enchantable/mining`; do not hardcode a list.

**Finding 2 — `WorldRenderEvents` does not exist.** Every world-render tutorial
online uses `net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents`. In
this Fabric API version (`fabric-rendering-v1` 23.3.1) that class is **gone**,
replaced by `...rendering.v1.level.LevelRenderEvents`, whose events take a
`LevelRenderContext` (`poseStack()`, `bufferSource()`, `submitNodeCollector()`) or
a `LevelExtractionContext` (`level()`, `camera()`, `deltaTracker()`). Same shape
of trap as `HudRenderCallback` → `HudElementRegistry`. The usable hooks are
`AFTER_TRANSLUCENT_TERRAIN` and `BEFORE_GIZMOS`.

**Finding 3 — the render stack itself is different, and this is what stopped it.**
`RenderType` has moved to `net.minecraft.client.renderer.rendertype.RenderType`
and no longer exposes static factories like `lines()`; render state is now built
from `RenderPipeline` **snippets** (`RenderPipelines.LINES_SNIPPET`,
`DEBUG_FILLED_SNIPPET`) with an explicit `withDepthStencilState(DepthStencilState)`,
and drawing goes through `RenderType.create(String, RenderSetup)` and a
`SubmitNodeCollector`. `ShapeRenderer.renderShape(PoseStack, VertexConsumer,
VoxelShape, ...)` is the box-drawing helper and still exists.

So the see-through requirement means **defining a custom `RenderPipeline` with
depth testing disabled** — `RenderPipelines.DEBUG_FILLED_BOX` is the nearest
vanilla precedent — rather than picking an existing constant. That is a real piece
of work against a stack that changed this version, and none of it is verifiable
without launching the game.

**Finding 4 — cost, and it is the good news.** Unlike Danger Sense, this genuinely
is a volume scan: an 8-block radius is a 17³ box = **4,913 positions**, exactly
Green Thumb's number. But it can be **entirely client-side** — the client already
has the blocks in its own `ClientLevel`, so no server involvement and no payload
are needed beyond the `ClientEffectsPayload` bit saying the run holds the effect.
A cached scan on the Green Thumb cadence (rescan every 20 ticks, redraw from the
cached list every frame) keeps per-frame cost at O(ores found), which for a real
vein is tens of boxes. **Do not scan per frame.**

**Recommended shape if it is picked up:** `OreSenseScan` in the main source set,
Minecraft-free where possible so the radius boundary is harness-testable (the same
sphere-vs-box leak Danger Sense guards against applies here: an unfiltered 17³ box
reaches `8 × √3 = 13.9` blocks); the tag union resolved from the eight shipped
tags; a client-side cache refreshed every 20 ticks; and a custom no-depth pipeline
registered once at client init.

#### Glass Cannon Pact: the health floor is safe, and stays safe stacked
`MAX_HEALTH` floors at **1.0**, not 0 — `sanitizeValue(0)` and
`sanitizeValue(-100)` both return 1.0. So unlike `GRAVITY`, whose -1.0 floor makes
over-stacking catastrophic, **stacked health penalties bottom out harmlessly at
half a heart** and the attribute system can never kill the player by itself.

Checked explicitly against Brittle Bones rather than by analogy:

| held | sum | max health |
|---|---|---|
| vanilla | 0 | 20.0 (10 hearts) |
| this alone | -2.0 | 18.0 (9 hearts) |
| Brittle Bones alone | -4.0 | 16.0 (8 hearts) |
| **both** | **-6.0** | **14.0 (7 hearts)** |

They are in **different categories** (COMBAT and SURVIVAL), so anti-stacking does
not separate them — the pairing is ordinary, not an edge case. Twenty stacked
would still leave the player alive, asserted.

Current health is clamped on apply, same as Brittle Bones: lowering max health
does not lower current health, so a player at 20/20 would otherwise display more
hearts than they have. **`ATTACK_DAMAGE` is not client-syncable**, so the tooltip
will not show the +50% — the same known cosmetic gap Steady Hands has.

#### Extreme Gravity is now EMBRACE THE MOON — renamed, and much bigger
The id changed from `extreme_gravity` to `embrace_the_moon`, so a save from
before the rename carries an id this build no longer defines. Handled like any
unknown id — skipped with a warning at load, rest of the run intact — exactly as
when `heavy_footsteps` became `exposed`.

It is now three attributes rather than one: gravity, jump strength, and safe fall
distance.

| case | gravity | jump | apex | airtime | terminal v |
|---|---|---|---|---|---|
| vanilla | 0.0800 | 0.42000 | 1.252 | 12t | 3.92/t |
| Moon Walker (Tier 1) | 0.0560 | 0.42000 | 1.657 | 16t | 2.74/t |
| *old* Extreme Gravity (-65%) | 0.0280 | 0.42000 | 2.866 | 29t | 1.37/t |
| gravity change alone (-78%) | 0.0176 | 0.42000 | 4.065 | 44t | 0.86/t |
| **as shipped, with the jump bonus** | **0.0176** | **0.44940** | **4.567** | **47t** | **0.86/t** |

A jump clears about **4.5 blocks** and hangs for 2.35 seconds — **276% of Moon
Walker's apex**.

**The jump bonus is +7% on the attribute, which is +12.35% apex.** Apex goes
roughly as the *square* of launch velocity, so taking the wanted apex percentage
as the attribute percentage overshoots by about double. Solved backwards against
the real integration: +10% apex needs +5.68%, +15% needs +8.48%.

#### `SAFE_FALL_DISTANCE` is a real attribute — the threshold, not the multiplier
This was an open question and it resolved cleanly: **no mixin, nothing faked.**
It is a registered `RangedAttribute` (**default 3.0, min -1024, max 1024**),
present on the player, and its consumer is verified in bytecode:

```
calculateFallPower(d)        = d + 1e-6 - getAttributeValue(SAFE_FALL_DISTANCE)
calculateFallDamage(d, mult) = floor(calculateFallPower(d) * mult
                                     * getAttributeValue(FALL_DAMAGE_MULTIPLIER))
```

**So it is genuinely a different mechanic from `FALL_DAMAGE_MULTIPLIER`**, which
scales what is left *after* the subtraction and is what Featherlight and Glass
Jaw use. Doubling 3.0 → 6.0:

| fall | vanilla | with this |
|---|---|---|
| 3 blocks | 0 | 0 |
| 6 blocks | 3 | **0** |
| 7 blocks | 4 | 1 |
| 20 blocks | 17 | 14 |

The reduction is a **constant 3 damage at every height** — that is the signature
of a moved threshold rather than a scaled remainder, and the harness asserts it
specifically so the two mechanics cannot be quietly conflated later.

#### The gravity stacking margin did NOT survive the increase — recheck, don't inherit
**This is the durable lesson from the retune.** Last session established that
`ADD_MULTIPLIED_TOTAL` was safer than `ADD_MULTIPLIED_BASE` for gravity. It was
tempting to treat that as settled and move on. Recomputed at -78%:

| operation | stacked with Moon Walker | outcome |
|---|---|---|
| **ADD_MULTIPLIED_TOTAL (shipped)** | **+0.01232** | apex 5.8, airtime 63t — floaty, playable |
| ADD_MULTIPLIED_BASE | **-0.00640** | **NEGATIVE — launched upward, permanently** |

At the old -65% the additive form still landed at **+0.004** — barely positive,
but positive. At -78% it **crosses zero**. `GRAVITY`'s clamp floors at -1.0, so
`sanitizeValue` passes a negative straight through. Multiplicative composition
cannot reach zero for any amount greater than -1, whatever else stacks.

**The rule: a safety margin computed at one magnitude is not evidence about
another.** Both the old and the new numbers are asserted, so the harness records
that the margin genuinely shrank rather than merely restating the conclusion.

#### Giant Size grew a full kit — and one part of it is a repair, not a buff
5x `SCALE` and the upward-rescue mitigation are unchanged. Added: **+10 hearts**,
**2-block step-up**, **double jump**, **-25% damage taken**, **+6.5 reach**.

- **`STEP_HEIGHT` is a real player attribute** (default 0.6, min 0.0, max 10.0),
  and `LivingEntity.maxUpStep()` is literally
  `getAttributeValue(Attributes.STEP_HEIGHT)`. No mixin. Set to exactly **2.0**.
  Note `Entity.maxUpStep()` returns a hardcoded `0.0f` — `LivingEntity` overrides
  it, so the attribute only reaches living entities.
- **Damage reduction rides Iron Skin's existing hook.** One term added to
  `EffectHooks.damageTakenMultiplier`, no parallel mechanism. Composes
  multiplicatively: with Iron Skin it is 0.60, with Fragile 0.9375, and it can
  never reach zero. Asserted, including that no second damage hook was added.

#### Doubling jump height is NOT ×√2 — the drag eats the difference
| approach | jump strength | apex | ratio |
|---|---|---|---|
| intuitive ×√2 (+41.42%) | 0.59397 | 2.324 | **1.856x** |
| **derived (+47.222%)** | **0.61833** | **2.504** | **2.0000x** |

The closed form `v²/2g` says √2. The real per-tick integration includes a `0.98`
air drag that costs proportionally more at higher launch velocity, so √2 lands
**7% short**. The harness solves the integration backwards and asserts the
shipped constant matches — copy that approach for any future jump tuning rather
than reaching for the closed form.

#### SCALE does NOT extend reach — it actively BREAKS it
Investigated to decide whether a reach bonus was a buff or a necessity. Three
facts, all javap-verified:

- `Player.entityInteractionRange()` and `blockInteractionRange()` are **each a
  bare `getAttributeValue(...)` and nothing else.** No scale term anywhere.
- `EntityDimensions.scale(f)` multiplies **`eyeHeight`** along with width and
  height, so at 5x the eye sits **8.1 blocks** above the feet (1.62 × 5).
- `isWithinBlockInteractionRange` measures from **`getEyePosition()`**.

**So an unmodified 5x player cannot reach the block they are standing on** — 8.1
blocks away against a default reach of 4.5. Not a difficulty; they could not
mine, place or open anything at ground level.

The bonus is sized from that: the eye rose by 6.48 blocks, so reach is extended
by **+6.5** to restore vanilla-equivalent reach *relative to the giant's own
body*. Final: block 11.0, entity 9.5, both far below the 64.0 ceiling.

**This is larger than the +2 originally specified, deliberately** — +2 gives 6.5,
still short of the 8.1 needed, so the effect would have shipped unable to touch
the ground. One constant (`REACH_BONUS`) if a smaller number is wanted.

**General lesson: any future effect that changes `SCALE` must also consider
reach**, because raising the eye silently shortens every interaction.

#### `AttributeEffectBehavior` now takes several attributes
Both reworked effects are multi-attribute (3 and 6), which the base class did not
support. Rather than have them implement `EffectBehavior` directly and re-type
the idempotency rules, the base class grew a `List<Change>` constructor — the
"fix the abstraction rather than the caller" case CLAUDE.md already calls for.
**Every existing single-attribute subclass is untouched**; the old constructor
delegates.

**The same modifier `Identifier` is used for every attribute of one effect, and
that is correct rather than a collision** — modifier ids only need to be unique
*within one `AttributeInstance`*, and each attribute has its own.

The harness now drives idempotency **per change**, not just for the first one:
ten applications, value unmoved, exactly one modifier, and removal restores the
base. "Idempotent" for a multi-attribute effect has to mean all of them.

#### Behemoth Gauntlets: the hook, and why "unarmed" is broader than it sounds
+20 flat bare-handed, x0.25 with anything in hand. **No attribute can express
this** — `ATTACK_DAMAGE` is one number read once per swing and already *includes*
the held weapon's own modifier, so no value of it is both.

The hook is a `@ModifyArg` on `Player.attack`'s call to
`Entity.hurtOrSimulate(DamageSource, float)`, `index = 1`. javap-verified as
occurring **exactly once** inside `attack` (so `defaultRequire: 1` is
unambiguous), and it sits after the attribute, cooldown scale, enchantments and
crit multiplier — so this composes with all of them.

**The discriminator is `getWeaponItem().isEmpty()`, i.e. the main-hand stack. So
holding *anything* — a sword, a pickaxe, a stack of dirt — counts as armed.**
Deliberate: it is the only distinction available at that point that does not
require inventing a definition of "weapon", and it makes the effect legible.

**Known limit:** the sweep attack deals damage through a separate
`doSweepAttack` call and is not scaled — which only arises in the armed case the
effect pushes players away from anyway.

#### ServerPlayer.hurtServer is the right damage target — and hurtServer is overridden TWICE
Flamboyant and Crouch Invincibility both target **`ServerPlayer.hurtServer`**,
not `LivingEntity.hurtServer` where Iron Skin and Fragile live. The
subclass-override trap is live here and was checked rather than assumed:

- **`ServerPlayer` overrides `hurtServer`, and `Player` overrides it again.**
  Both do call through (`ServerPlayer` -> `Player` -> `Avatar` ->
  `LivingEntity`), which is why the existing Iron Skin mixin works at all — but
  **`ServerPlayer.hurtServer` has three early returns before it reaches that
  super call**, so only the outermost override sees every hit.
- Targeting the player class directly makes both effects player-only by
  construction, with no `instanceof` guard to forget.
- `ServerPlayer` is concrete with no subclass in the jar.

**Flamboyant amplifies rather than killing directly.** The fire damage is raised
to `maxHealth x 1000` so vanilla keeps ownership of the death: cause-specific
death message ("burned to death", "tried to swim in lava"), sound, drops,
statistics, advancements. A direct `kill()` would report a generic death for a
very specific cause. Scaled from max health, not a fixed number, so armour
(80% cap), Resistance (a further 80%) and Iron Skin (20%) applied downstream
cannot leave the player on a sliver. Finite on purpose — `Float.MAX_VALUE` risks
non-finite arithmetic in vanilla's own damage maths.

Gated on the vanilla tag **`#minecraft:is_fire`**, whose shipped contents were
read out of the jar: `in_fire, campfire, on_fire, lava, hot_floor,
unattributed_fireball, fireball`. The harness asserts membership *and*
non-membership of `fall`, `drown`, `mob_attack`, `player_attack`, `cactus`,
`out_of_world`, `explosion`, `starve` and `magic` — "kills you on any damage" is
the obvious way to get this wrong and would be indistinguishable in casual play.

**Crouch Invincibility gates on `isCrouching()`, not `isShiftKeyDown()`** —
vanilla's pose-derived state, matching what the player sees, rather than the raw
input flag. The two disagree when a player is crouched under a 1-block gap or
shifting while forced upright. Evaluated per hit rather than latched, which
falls out of it being a `HookEffectBehavior` with a final empty `apply` — there
is no per-player state that *could* latch "has sneaked" into "is sneaking".

**Interaction, deliberate:** a run holding both survives fire while crouching.
The invincibility check cancels at HEAD before the amplification can reach a
player who is taking zero anyway. That is the coherent reading of "zero damage
from any source", and it is asserted so it cannot silently invert.

#### Slashed Pockets: which slots, and why three enforcement points
The 36 main slots are four rows of nine. Top to bottom on screen:

| row | slots | locked |
|---|---|---|
| storage, top | 9-17 | **yes** |
| storage, middle | 18-26 | **yes** |
| storage, bottom | 27-35 | no |
| hotbar | 0-8 | no |

So **"the upper half" is slots 9-26** — the top two rows as displayed, exactly 18
of 36. **The reading is recorded because it is not the only possible one:** "half
the inventory" could have meant half of the 27-slot storage area, which is 13.5
slots and would cut a row in two. Splitting on a row boundary at the true halfway
point of the whole main inventory is the only reading that is both exactly half
and visually clean. Equipment is outside the range by construction
(`SLOT_OFFHAND = 40`, `SLOT_BODY_ARMOR = 41`, `SLOT_SADDLE = 42`).

Three enforcement points, because no one of them is sufficient:

- **`Slot.mayPlace`** — refuses manual placement and shift-clicks. Injected at
  RETURN so it can only ever *remove* permission. Scoped by
  `container instanceof Inventory`, so chests and furnaces are untouched.
- **`Inventory.getFreeSlot`** — keeps automatic pickup out. **Without this the
  sweep would be doing all the work, visibly:** items would land and be spat back
  out a tick later, so walking over a pile of drops would make them bounce.
- **`SlashedPocketsSweep`, a per-tick service** — the backstop, and the only one
  that makes "inaccessible" unconditional. Commands, other mods and any vanilla
  path calling `setItem` bypass the first two. Third shape alongside attribute
  and mixin, same as `GreenThumbGrowth`; costs one hash lookup for players
  without the effect.

The one-time drop is gated on `isFreshPick()` — **not** on the slots being empty.
`apply` runs again on every respawn and rejoin, and re-running the drop there
would be harmless only *by accident* (because the sweep keeps them empty), which
is a poor reason for a side effect to be correct.

**This is the one effect in the batch where the client would benefit from
knowing.** `EffectHooks` returns "no effect" client-side, so client-side
prediction still permits the placement and the server corrects it — the item
snaps back. Cosmetic only: the server is authoritative and the sweep is
unconditional. The clean fix, if it ever grates, is a client-side reader of
`ClientRunState` for `mayPlace`; deliberately not built, since it would mean two
mixins racing on one method for one frame of polish.

#### `/entropygrant` is NOT gated by the run-lifecycle state
Confirmed in bytecode: `grantEffect` contains **zero** references to `runState`,
so it works exactly the same before and after Start — the same way it already
bypasses entropy and pick count.

**But in practice you must click Start first anyway**, for a different reason:
the start panel is modal, `shouldCloseOnEsc()` is false, and a client-tick guard
re-opens it whenever the state is `NOT_STARTED`. Chat is therefore unreachable
until the run starts, so the command cannot be *typed*. Granting from a server
console while `NOT_STARTED` does work — which is exactly the Randomized Controls
edge case recorded above.

#### The headless harness can now load mod classes — `HarnessBootstrap`
CLAUDE.md described this before it existed as a file; it exists now, in
`src/harness`. Plain `Bootstrap.bootStrap()` is **not** enough: vanilla freezes
`BuiltInRegistries` at the end of it, and merely touching `EffectBehaviors`
constructs `MagneticBootsBehavior`, which class-inits `EntropyAttributes`, which
registers into a frozen registry and dies with `ExceptionInInitializerError`.

`HarnessBootstrap.init()` reproduces Fabric's ordering: bootstrap, reflectively
unfreeze `ATTRIBUTE`, register, then **bind the holders** — reading the value out
of `MappedRegistry.byValue` directly, because every public accessor that would
bind a `Holder.Reference` routes through the unbound `value()` call you are
trying to fix. It is idempotent so each section can call it without coordinating.

This unlocked the check that matters most: **idempotency against the real
`AttributeInstance`** — apply ten times, assert the value has not moved and that
exactly one modifier exists rather than ten stacked copies.

`Checks.classReferences(Class, String)` is also new: it scans a compiled class's
constant pool for a name. It is the tool for "*which* vanilla method does this
hook call" when calling it for real would need a live entity — reflection cannot
tell two boolean-returning methods apart, but the callee's name is a UTF8 entry
in the caller's constant pool. It can prove presence or absence, not location.

#### Debug output has to reach the player, not just the log
`/entropyhistory` was reported as a hard regression — "prints nothing in-game
despite picks having been made" — and was suspected to be a `SavedData` migration
bug. **It was neither a regression nor a persistence bug.** The log showed the
full round trip working perfectly: `History requested by Player30 -- 11 pick(s).`
followed by all 11 entries. The command and its client receiver only ever called
`LOGGER.info`, so nothing was sent to chat and the player had no way to see it.

Both paths now send to chat (the failure branch too, which was also log-only, so
an unsupported server was indistinguishable from a working silent one). The rule:
**a debug command whose output only goes to the log is indistinguishable from a
broken one.** If a command is meant to be run in game, it must answer in game.

#### Registering a custom attribute — and the crash it nearly shipped
`entropymod:pickup_range` (`RangedAttribute`, default **1.0**, min 0, max 16,
syncable) is registered in `onInitialize` and added to the player in
`PlayerAttributesMixin` via `Player.createAttributes()`. Its default of 1.0 is
load-bearing: **a player without Magnetic Boots gets vanilla pickup by
construction**, because the mixin multiplies by exactly 1.0 rather than checking
a flag.

**Vanilla freezes `BuiltInRegistries` at the end of `Bootstrap.bootStrap()`.**
Mod registration works only because Fabric's registry-sync `BootstrapMixin`
replaces that freeze — in a method literally named **`delayRegistryFreeze()`** —
so mods can register during `onInitialize`. Two consequences, both real:

1. **Do not dereference a `Holder.Reference` during `onInitialize`.** The value is
   not bound until the (delayed) freeze, so `PICKUP_RANGE.value()` throws
   `IllegalStateException: Trying to access unbound value` and takes mod init down
   with it. The first version of `EntropyAttributes.register()` logged
   `PICKUP_RANGE.value()` and **the headless harness caught it as a hard startup
   crash before it ever ran in game.** Log the `Identifier` instead; anything
   needing the `Attribute` must wait until the game is running, which every
   `EffectBehavior` already does.
2. **Headless harnesses now need a prologue.** Plain `Bootstrap.bootStrap()` is no
   longer enough: touching `EffectBehaviors` constructs `MagneticBootsBehavior`,
   which class-inits `EntropyAttributes`, which dies on the frozen registry. The
   shared `HarnessBootstrap.init()` reproduces Fabric's ordering — bootstrap,
   reflectively unfreeze `ATTRIBUTE`, register, then bind the holder (read the raw
   value out of `MappedRegistry.byValue`, since every public accessor routes
   through the unbound `Holder.Reference.value()` you are trying to bind).


#### `SafeSpawn` — the shared spawn-position groundwork. Reuse it, don't rewrite it
The first two effects that put a threatening entity into the world (Unstable and
Creeper Magnet) both needed "where near this player can something actually be
spawned". **Solving it twice would have produced two subtly different answers**,
and a wrong answer is severe and hard to see: an entity in stone suffocates or is
shoved through the wall, and one behind a wall gives no warning at all. It lives
in `com.entropymod.entropy.spawn.SafeSpawn` and **is the thing to reach for for
any future spawn-based effect** (Loyal Pack, The Entourage, and the rest of the
companion cluster).

**The position test is vanilla's own, and naming it explicitly is load-bearing.**
`SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, pos, type)` is what the
natural spawner uses; read out of `SpawnPlacementTypes$1`'s bytecode it is four
things: inside the world border, `below.isValidSpawn(...)` (solid ground this type
can stand on), and `NaturalSpawner.isValidEmptySpawnBlock` at both the feet and
the head — which in turn requires a non-full collision shape, no fluid, not a
signal source, not in `#prevent_mob_spawning_inside`, and not
`type.isBlockDangerous`. So "not embedded" and "on solid ground" come from the
definition the rest of the game already uses, including for modded blocks and
datapack tag edits.

**Do NOT use `SpawnPlacements.isSpawnPositionOk(type, level, pos)` instead.** That
looks the placement type up per entity, and anything with no natural spawn — TNT
included — gets `NO_RESTRICTIONS`, i.e. *anywhere*, which is the one answer this
must never give. `ON_GROUND` is used for both effects deliberately, TNT included:
TNT dropped into mid-air falls somewhere unpredictable, while TNT on the floor the
player is standing on is a threat they can judge.

Four more rules, each of which would be invisible in play if wrong:

- **Line of sight is required**, via the same clip `LivingEntity.hasLineOfSight`
  uses (`ClipContext.Block.COLLIDER`, `Fluid.NONE`, from the player's eye,
  requiring `HitResult.Type.MISS`). It is a *visibility* test, not a facing test —
  a creeper appearing behind an unturned back still passes. What it rules out is
  the wall, and that is the counterplay guarantee for both effects.
- **The distance band is re-checked after the vertical search.** The horizontal
  offset is drawn in the band, then the search moves the candidate up to 4 blocks
  up or down — so a candidate 5 out and 4 down is really 6.4 away. Same
  box-vs-sphere leak Danger Sense and Ore Sense guard against.
- **`Level.isLoaded(BlockPos)`, not `hasChunkAt`.** It is `isInValidBounds()` AND
  a loaded chunk, so it rejects a candidate the vertical search pushed past the
  world floor or ceiling as well as one in an unloaded chunk. (`hasChunkAt`
  answers only the second, and its underlying `hasChunk` is deprecated in this
  version — the only deprecation warning this project has hit.)
- **`Mth.floor`, not a cast**, for the block coordinate. A cast truncates toward
  zero and is off by one everywhere west or north of the origin.

**Returning `null` is a real outcome, not an error.** A player sealed into a 1x2
shaft has nowhere valid; the trigger is spent, a DEBUG line is logged and the next
interval asks again. Callers must not retry in a loop. Cost is bounded: at most 24
horizontal candidates × 9 vertical steps of a few block reads, and a clip only for
a candidate that already passed everything else — once per 30 s per player.

#### `SpawnSchedule` — Random Jump's timer, generalised rather than re-typed
`com.entropymod.entropy.spawn.SpawnSchedule<K>` is `ClientRunState.tickForcedJump`
lifted out and parameterised: a per-key countdown that re-rolls in `[min, max]` on
every fire. **A fixed cadence is `min == max`**, which makes the re-roll
`nextInt(1)` and therefore always 0 — Unstable's fixed 30 s and Creeper Magnet's
30 s–2 min run through identical arithmetic with no second branch to keep in step.

Minecraft-import-free, same discipline as `CropSchedule`, `TramplePath`,
`MovementScramble` and `DoubleJumpState`, and the `Random` is injectable — because
**a broken cadence is close to undetectable in play.** "A hazard appeared" looks
the same whatever the gap was, so a schedule that draws once and repeats that
number forever is indistinguishable from a working one without a stopwatch. The
harness therefore collects 200 real gaps and asserts *spread*, not just range.

Two rules it exists to hold, both asserted:

- **The first trigger is a full interval away.** A brand-new key schedules on its
  first tick rather than firing on it — a curse that fires the instant it is
  picked reads as part of the pick, not as a recurring hazard.
- **`retainAll` is unconditional.** The obvious guard ("only prune when
  `remaining.size() > live.size()`") is wrong and the harness caught it: one player
  leaving while another joins leaves the sizes equal and the departed timer behind
  forever. Callers pass a `Set` so the retain stays a hash lookup per entry. The
  same latent guard exists in `BlightTouchedTrample.forgetDepartedPlayers`, where
  a stale trail is harmless — but do not copy it into anything new.

#### Unstable: the fuse is vanilla's, and both ends of the distance band are cliffs
30-second fixed cadence, **80-tick fuse**, **5.0–7.0 blocks**. It is a real
`PrimedTnt` built with the same public constructor `TntBlock.prime` uses, added
with `addFreshEntity`, followed by the same `SoundEvents.TNT_PRIMED` and
`GameEvent.PRIME_FUSE`. Nothing is imitated: `explosionPower` stays vanilla's
`4.0F`, the explosion is `PrimedTnt.tick`'s own, so the `tntExplodes` gamerule,
terrain damage, knockback and damage source are all vanilla's.

**Owner is `null`, deliberately** — what `TntBlock.prime(Level, BlockPos)` passes
for TNT nobody lit. `EntityReference.of(null)` returns null cleanly (bytecode-
verified), and the consequence is the death message: *"Player blew up"* rather than
*"Player was blown up by Player"*.

**The fuse is 80 ticks because that is `PrimedTnt`'s own default**, not because 4
seconds tested well. Reusing vanilla's number means the player's already-trained
TNT timing transfers unchanged; any other value makes correctly-remembered timing
wrong and reads as broken rather than as difficult. It is set explicitly from
`UnstableBehavior.FUSE_TICKS` anyway, so the constant is the authority.

**The distance band comes out of vanilla's own damage formula**, read off
`ExplosionDamageCalculator.getEntityDamageAmount`:

```
maxDist = 2 * radius                 // radius 4.0 -> 8.0
d       = distance / maxDist
impact  = (1 - d) * seenFraction
damage  = (impact^2 + impact) / 2 * 7 * maxDist + 1
```

At full exposure, for a player who does nothing at all:

| distance | damage | |
|---|---|---|
| 4.0 | 22.00 | **lethal from full** |
| **5.0 (min)** | **15.44** | 7.7 hearts |
| 6.0 | 9.75 | 4.9 hearts |
| **7.0 (max)** | **4.94** | 2.5 hearts |
| 8.0 | 1.00 | the trailing `+1`, and nothing else |

**Both ends are cliffs and neither is visible from the constants.** The minimum is
5.0 because the design criterion is *ignoring it completely, from full health,
unarmoured, must cost most of the bar and must not kill* — and 4.0 kills. The
maximum is 7.0 because at 8.0 the blast does nothing, so a wider band would spend
half its triggers on pure terrain vandalism. Both are asserted, including the
one-block-either-side comparison, so a retune cannot lose the reasoning.

**Counterplay = true, across the whole 25–50 band rather than only its top.**
Escaping means reaching 8.0 blocks — 3 blocks from the worst case — which at the
project's own measured **4.3172 b/s** walking figure (`SprintModel`) takes
**0.69 s** against a 4.0 s fuse. Even after half a second of reaction there are
**over 2.5 seconds of slack**. The warning is loud and omnidirectional:
`TNT_PRIMED` at volume 1.0 has `SoundEvent.getRange` 16 blocks, more than twice
the maximum spawn distance, plus vanilla's per-tick smoke plume, plus `SafeSpawn`'s
line-of-sight requirement. **The two properties that carry the verdict are
independent of entropy** — the minimum-distance blast is non-lethal from full, and
the escape costs a fifth of the time available — so nothing about it gets less fair
later in a run. Stated rather than hidden: a player already below four hearts who
ignores a minimum-distance trigger dies, which is the same bar Flamboyant clears.

#### Creeper Magnet: a mob's ground speed is its MOVEMENT_SPEED **squared**
30 s–2 min re-rolled cadence, **20 ticks (exactly 1.0 s) of Invisibility**,
**8.0–12.0 blocks**. Built with `EntityType.CREEPER.create(level,
EntitySpawnReason.EVENT)` plus vanilla's own `finalizeSpawn` against the position's
real `DifficultyInstance`, so it keeps the entire goal set from
`Creeper.registerGoals`. Two omissions are the point:

- **`setPersistenceRequired()` is NOT called.** One creeper every 30–120 seconds
  forever would fill the world if none could ever despawn.
- **`checkSpawnRules` is NOT consulted.** That is the light-level gate for
  *natural* spawning; honouring it would turn this into "a creeper appears, but
  only at night". `EntitySpawnReason.EVENT` says this is a summon.

The invisibility is granted with **`showParticles = false`** — invisibility *with*
particles surrounds the creeper in telltale motes and defeats the whole point.

**The claim that decides whether 1 second is an appearance or a stalk is
arithmetic, and it turns on a non-obvious vanilla detail.** `Mob.setSpeed(f)` calls
`super.setSpeed(f)` **and `setZza(f)`, so a mob's forward input is its speed value
rather than the normalised 1.0 a player's `ClientInput` supplies** — and
`moveRelative` multiplies the two. **A mob's effective ground acceleration is
therefore `speed` squared, not `speed`.** A creeper at 0.25 is `0.0625`, against a
player's `0.1`:

| | accel | steady-state |
|---|---|---|
| creeper chasing | 0.0625 | **2.70 b/s** |
| player walking | 0.1 | 4.32 b/s |
| creeper, read the player way | 0.25 | 10.79 b/s — **4x overstated** |

That is also the sanity check on the finding: creepers really are slower than a
walking player, which the raw attributes alone would deny. From rest a creeper
covers **2.54 blocks** in the whole invisible second, so from the 8-block minimum
it is still **5.46 blocks** away when it becomes visible, against `SwellGoal`'s
3-block ignition radius (`distanceToSqr < 9.0`). **A 2.46-block margin — the window
is far too short to be a threat in its own right, which is what makes it read as an
appearance.**

**`Attributes.FOLLOW_RANGE`'s registered default is 32.0, but
`Mob.createMobAttributes()` overrides it to 16.0.** This effect's first draft set
the maximum spawn distance to 16 on the strength of the 32.0 default and **the
harness caught it**. The distinction is not cosmetic, because of the same
acquisition/retention asymmetry recorded under Exposed: `TargetingConditions.test`
scales follow distance by visibility when *acquiring*, but
`TargetGoal.canContinueToUse` compares against the **raw** range when *retaining* —
so a creeper spawned at 16 blocks is handed a target and drops it on the next tick.
12.0 leaves a four-block margin. **General rule: read a mob's attribute from
`DefaultAttributes.getSupplier(EntityType.X)`, never from the attribute's own
`getDefaultValue()`.**

The player is set as the initial target. Not a new capability —
`NearestAttackableTargetGoal` would acquire them within a tick or two at these
distances — it is what makes the trigger reliable instead of occasionally producing
a creeper that strolls off. Vanilla still owns releasing it.

**Both effects are SURVIVAL, and sharing the category is the decision.**
Anti-stacking is keyed on category, and "a lethal hazard materialises next to you
on a timer" is one kind of thing rather than two; a run holding both would be
qualitatively different from a run holding either. Unstable's cadence is fixed and
Creeper Magnet's is random for a matching reason: TNT is a threat you have to
*escape*, where planning around the clock is part of the counterplay, while a
creeper is a threat you have to *notice*, where unpredictability is the whole
texture.

#### "Fired once, then silence" — the schedule was innocent. Read this before suspecting one.
Reported as: Unstable and Creeper Magnet held together, Creeper Magnet fired
exactly once and then nothing for 5+ minutes, Unstable apparently never. The
natural hypothesis — and the one that was put to this session — was that
`SpawnSchedule` schedules once, fires once and never re-arms, since a shared
mechanism failing identically for two effects with different intervals beats two
coincidentally identical bugs. **That hypothesis was wrong, and `run/logs/debug.log`
refuted it in one grep.**

```
[20:19:00] Creeper Magnet: no safe spawn position near Player215
[20:19:53] Creeper Magnet: no safe spawn position near Player215     gap  53 s
[20:20:34] Creeper Magnet: no safe spawn position near Player215     gap  41 s
[20:21:47] Unstable: no safe spawn position near Player215           grant +30 s
[20:22:17] Unstable: no safe spawn position near Player215           gap  30 s
[20:22:20] Creeper Magnet: no safe spawn position near Player215     gap 106 s
[20:23:40] Unstable: no safe spawn position near Player215           gap  83 s
[20:24:10] Unstable: no safe spawn position near Player215           gap  30 s
```

Every Creeper Magnet gap is inside [30 s, 120 s]; every logged Unstable gap is a
multiple of exactly 30 s. **Both schedules were firing perfectly, the entire
time.** The gaps that are *missing* from the log are the successful ones — the
spawners log only on failure — which is also how you can read off that Unstable
did fire twice (20:22:47 and 20:23:17, silent) and Creeper Magnet once, matching
the one creeper the player saw.

**The real fault: `SafeSpawn.findNear` returned null on roughly three triggers in
four**, and the trigger was consumed. "Fires reliably but usually finds nowhere"
and "stopped firing" are the same thing from the player's seat.

**The lesson worth keeping is about where to look, not about schedules.** The
cadence was *already* covered — the shipped harness drove 200 consecutive Creeper
Magnet gaps and asserted their spread. What was not covered was `SafeSpawn`, and
it could not be: as first written every line of `findNear` needed a `ServerLevel`,
so no part of its geometry was harness-reachable. **The tested component was the
one that worked.**

#### Diagnosing it needed the WORLD SAVE, because the log line did not say why
`"no safe spawn position near X"` records *that* the search failed and not *which
rule rejected*. With four gates (chunk loaded, vanilla's ON_GROUND test, the
distance band, line of sight) that is four hypotheses and no way to choose. The
root cause had to be reconstructed instead from `run/saves/<world>/`:

- `players/data/<uuid>.dat` gave the player's real position — **(-15.3, 112.0,
  -83.5), Survival, on ground, overworld**. Y=112 is a peak.
- the region file's packed `MOTION_BLOCKING` heightmap gave the actual terrain:
  ground falling away to **-10 and rising to +6** within twelve blocks.

That is a genuinely useful technique and worth keeping — **`level.dat`, `players/data/*.dat`
and the region heightmaps are readable with about 40 lines of Python, and they
answer "what did the world actually look like where this happened"** in a way no
log can. But it should not have been necessary. This is the same lesson CLAUDE.md
already records for `/entropyhistory` — *diagnostic output that does not say why is
indistinguishable from no diagnostic output* — and it was re-learned at the cost of
a session. `SafeSpawn.Attempt` now carries per-gate rejection counts and both
spawners log them.

#### Three real defects in `SafeSpawn`, one of them measured against that terrain
**1. `VERTICAL_SEARCH` was 4, and that is not enough for terrain people stand on.**
Measured against the real heightmap around the player's actual position,
**34.4% of candidate columns in both bands had their surface more than 4 blocks
from the player's Y** — so for a third of the map the search looked at, no step in
the window ever reached ground and the column was rejected without any of the
later gates running. At 8 the same terrain admits **93%**. Now 8. Interesting
terrain is exactly where players stand; a window that only works on flat ground is
not a window.

**2. The band was drawn horizontally and tested in 3D.** The radius was drawn as a
horizontal distance, the vertical search then moved the candidate up to four
blocks, and the resulting *3D* distance was re-checked against the same band — so
**finding valid ground could disqualify a column for having been found.** The two
rules were fighting each other, and on the test terrain this removed a further
~9% on top of everything else. It is also the wrong reading of the design: "TNT
appears 5 to 7 blocks away" means five to seven blocks *across the ground*; nobody
counts the drop down a slope. The band is now horizontal
(`SafeSpawn.withinBand`), the vertical offset is bounded separately, and the
horizontal re-check after flooring is kept — flooring still moves a candidate up
to ~0.7 blocks radially, so without it the band leaks at both ends.

**3. Line of sight aimed at the ground, not at the entity.** The target was the
centre of the *feet* block — half a block above the surface — so the ray grazed
the terrain for its whole length and clipped on any rise or rounded slope. That is
not what the question means: the player would have seen the creeper's head over
the rise perfectly well. Aim points are now taken up the spawned entity's own
height (`AIM_FRACTIONS = {0.5, 1.0}`) and the candidate passes if **any** is
visible. In every model run, this was the single dominant rejection.

Modelled against the exact terrain that produced the bug, the three together
roughly double the per-candidate acceptance rate — Unstable **14.5% → 26.0%**,
Creeper Magnet **31.6% → 48.7%**. **Stated honestly: that model under-predicts the
real failure rate** (it predicted ~2% total failure for the shipped version
against ~75% observed), because a heightmap proxy is much more forgiving than a
real `ClipContext` traversal against actual collision shapes. The improvement
direction is solid; the absolute numbers are not evidence, and the new per-gate
log line is what will settle the remainder.

#### The fix that makes the SYMPTOM impossible rather than rarer
`SpawnSchedule.rearm(key, ticks)`, called by both spawners when a trigger fires
but finds nowhere to put anything: **40 ticks instead of the whole interval.**
Even if the position search still fails sometimes, the worst case becomes "fires a
bit late" rather than "silent for two minutes" — and standing somewhere
permanently hopeless costs one bounded search every two seconds, not one per tick.
It cannot distort a working cadence, because it is only reachable on a failure;
a successful trigger keeps the interval `tick` drew.

#### PERMANENT TESTING REQUIREMENT for any scheduled or recurring effect
1. **Drive MANY consecutive cycles, not one, and compare late behaviour to
   early.** Both effects now run 2000 consecutive fires (16h40m of play at
   Unstable's cadence), asserting the timer is still armed after the last one and
   that the last 1000 gaps have the same mean as the first 1000. A schedule that
   degraded after N fires would pass a single-cycle check and a 200-cycle check.
2. **Assert what the trigger DOES, not only that it fires.** This bug lived
   entirely in the half of the effect the harness could not reach. If a trigger's
   action needs a `ServerLevel`, split its pure rules out as Minecraft-free
   statics — as `withinBand`, `horizontalDistanceSqr` and `verticalOffset` now are
   — so the parts that encode a *decision* are drivable. Same discipline as
   `TramplePath` and `CropSchedule`, applied to the right component this time.
3. **Every failure path must name its own cause in the log.** A recurring effect
   that can silently decline to act needs to say which rule declined, or a bug
   report about it is unanswerable.
4. **Statistical thresholds must be derived, not rounded.** A first draft of the
   re-roll check asserted ">1500 distinct gaps in 2000" and failed at 1182 — the
   coupon-collector expectation for 2000 draws over 1801 values is **1208**, so
   the assertion was impossible rather than the code wrong. The check now compares
   against that expectation with a ±15% band.

#### "Half a heart from a TNT that should do 15" — a band measured in the wrong quantity
Reported as: Unstable dealing about half a heart while standing still, against a
table that said 15.44 at 5 blocks. An order of magnitude out. **Two compounding
causes, and the dominant one was introduced by the fix to the previous bug.**

**Cause 1, dominant: the spawn band was decoupled from the quantity the damage
depends on.** The "fired once then silence" fix moved `SafeSpawn`'s band from 3D
to horizontal and widened `VERTICAL_SEARCH` from 4 to 8. That is correct for
Creeper Magnet — a creeper walks to you, so the starting height difference is not
part of what the band means. It is **wrong for Unstable**, because vanilla's
explosion damage reads the *3D* distance and `ServerExplosion.hurtEntities` does:

```
d = sqrt(entity.distanceToSqr(center)) / (2 * radius);
if (d > 1.0) continue;          // past 8.0 blocks: skipped outright, no damage
```

A horizontal band of 5–7 with a vertical search of 8 permits a 3D distance of
`sqrt(7² + 8²)` = **10.63 blocks** while still calling itself "5 to 7". Measured
against the exact terrain it was played on (heightmap decoded from the region
file, player at (-15.3, 112.0, -83.5)):

| | old, horizontal [5,7] | new, spherical [4.5,6.5] |
|---|---|---|
| actually inside the band in 3D | **54.2%** | **100%** |
| beyond the 8-block cull (zero damage) | **27.6%** | **0%** |
| median 3D distance | 6.85 | 5.56 |
| max 3D distance | **10.61** | 6.44 |
| damage at full exposure, mean | **5.45** | **11.99** |
| damage at full exposure, minimum | **0.00** | 7.52 |

**Cause 2, and a real gap in the original derivation: exposure was assumed to be
1.0.** `hurtEntities` computes `ServerExplosion.getSeenPercent(centre, entity)` —
a grid of rays from the entity's bounding box to the explosion centre, returning
the unobstructed fraction — and passes it as the third argument of
`getEntityDamageAmount`, where it multiplies `impact` *before* the quadratic. The
first derivation set it to 1.0 and presented the result as *the* damage rather
than as its ceiling.

**Both causes produce exactly the reported symptom**, which is why it was so
specific: a blast at the cull edge and a fully-obstructed blast both drive
`impact` to 0, and the formula's trailing `+ 1` is then the whole result — **1.0
damage, half a heart.**

#### The corrected model, and the naming that let the old one mislead
```
maxDist = 2 * radius                       // 8.0 for TNT
if (distance > maxDist) return 0            // <-- the cull, missing before
impact  = (1 - distance/maxDist) * exposure // <-- exposure, missing before
damage  = (impact² + impact) / 2 * 7 * maxDist + 1
```

| distance | exp 1.00 | exp 0.75 | exp 0.50 | exp 0.25 |
|---|---|---|---|---|
| 2.0 | **37.75 — kills** | 25.61 | 15.44 | 7.23 |
| 3.0 | **29.44 — kills** | 20.28 | 12.48 | 6.06 |
| 4.0 | **22.00 — kills** | 15.44 | 9.75 | 4.94 |
| **4.29** | **20.01 — the threshold** | 14.13 | 9.00 | 4.62 |
| 4.5 *(min)* | 18.61 | 13.20 | 8.46 | 4.40 |
| 5.5 | 12.48 | 9.10 | 6.06 | 3.36 |
| 6.5 *(max)* | 7.23 | 5.49 | 3.87 | 2.37 |
| 8.0 | 1.00 | 1.00 | 1.00 | 1.00 |
| 8.5 | **0 — culled entirely** | 0 | 0 | 0 |

**Only the exposure-1.00 column may be used for tuning**, because the counterplay
rule is a worst-case rule. The other columns explain what play *feels* like, and
they are why the same TNT can read as devastating in the open and trivial in a
trench.

**The old function was called `blastDamageAt(distance)` and that naming did real
damage.** It returned an upper bound under a name that reads like the value, so a
table of ceilings got tuned against as though it were expected damage. It is
deleted, not kept returning the ceiling: the model is now `blastDamage(distance,
exposure)` with `maxBlastDamage(distance)` as the explicitly-named worst case, and
the harness asserts the old name is **absent**.

#### Rule for any future blast effect
1. **Measure the band in whatever quantity the effect's own mechanic depends on.**
   `SafeSpawn.DistanceMode` now makes callers say which they mean. A blast wants
   `SPHERICAL`; a mob that walks to you wants `HORIZONTAL`. A band measured in the
   wrong quantity is not merely imprecise — over a quarter of its spawns did
   *nothing*.
2. **Never model explosion damage without `getSeenPercent`.** Exposure is a first-
   class term, not a correction, and it ranges to 0 in ordinary terrain.
3. **Never model it without the `d > 1.0` cull.** Past `2 * radius` the entity is
   skipped, so the answer is 0 and not "a bit above the +1 floor".
4. **Log the value actually delivered, not just the tuned intention.** Only
   failures were logged, so there was no record of where any TNT had landed and
   the whole 3D-versus-horizontal gap had to be reconstructed from the world save.
   `UnstableSpawner` now logs each spawn's real distance and the damage it implies.
   **A tuned number that is never compared against what shipped is a number nobody
   is checking.**

#### Unstable's retune: 100-tick fuse, 4.5–6.5 blocks, and the range that was refused
**A 2–4 block band was requested and was not shipped**, because every point in it
kills a stationary full-health unarmoured player: 22.0, 29.4 and 37.75 against a
20 HP bar. The lethal threshold — solved from the quadratic in
`lethalThresholdDistance`, not read off a table — is **4.29 blocks**, so **4.5 is
the closest survivable minimum that exists**, and it leaves 1.39 HP. That is the
tightest margin in the project and it is deliberate; it is the answer to "closest
range that stays genuinely survivable".

**The fuse went to 100 ticks (5.0 s), giving up the old "it is vanilla's own 80,
so the player's TNT intuition transfers" argument on purpose.** The band moved
closer, so the reaction budget moved up to pay for it, and the direction is the
safe one: a player calibrated on vanilla now has a second *in hand* rather than a
second short.

**Escape budget, recomputed rather than carried over.** Reaching the 8.0-block
cull from the 4.5-block minimum is 3.5 blocks: **0.81 s** walking at the project's
measured 4.3172 b/s, 0.62 s sprinting. Against the 5.0 s fuse that is **3.69 s of
slack** after half a second of reaction — *better* than the old band's 2.81 s,
despite the TNT being closer, because the extra second of fuse more than pays for
the extra half block of running. That is the trade the two changes make together,
and it is why they were made together.

### The companion cluster — the reference for any future escort/pet effect
Four effects (Loyal Pack, The Entourage, The Audience, Emotional Support Llama)
sharing one investigation. **The headline: how much you get free depends entirely
on whether the species extends `TamableAnimal`, and the split is total.**

#### What vanilla provides, by species

| | Wolf | Llama | Villager | Iron Golem |
|---|---|---|---|---|
| ownership type | **`TamableAnimal`** | `AbstractHorse` (separate!) | **none** | none |
| owner setter | `tame(Player)` | `setTamed` + `setOwner` | — | — |
| follows owner | **free** (`FollowOwnerGoal`) | no | no | no |
| defends owner | **free** (`OwnerHurtByTargetGoal` + `OwnerHurtTargetGoal`) | no | no | no |
| despawn-immune | **free** | **free** | **free** | free |
| persists across reload | **free** (ordinary entity NBT) | free | free | free |

**`Wolf.registerGoals()` registers `FollowOwnerGoal`, `OwnerHurtByTargetGoal` and
`OwnerHurtTargetGoal` unconditionally**, and all three gate themselves on the
owner. So a single `tame(player)` call turns the whole of "follow and defend" on,
with no custom goal, no mixin and no tick service. Loyal Pack is deliberately
absent from `CompanionService` for exactly this reason — a mod-side follow loop
running alongside vanilla's would mean two systems writing one navigation.

**Despawn immunity is NOT a taming property, and assuming it is would be wrong in
a useful direction.** `Animal.removeWhenFarAway(double)` is literally
`iconst_0; ireturn` — **every animal in the game is despawn-immune, tamed or
not** — and `Villager.removeWhenFarAway` is the same. So `setPersistenceRequired()`
is never needed for any of these and adding it would be cargo cult. Persistence
across save/reload is likewise ordinary entity NBT: nothing mod-side persists
companions and nothing mod-side can lose them, the same property Blight Touched's
dead bushes have.

#### The three owner goals CANNOT be reused, and the reason is one word
All three take **`TamableAnimal`**, not the broader `OwnableEntity` interface:

```
FollowOwnerGoal(TamableAnimal, double, float, float)
OwnerHurtByTargetGoal(TamableAnimal)
OwnerHurtTargetGoal(TamableAnimal)
```

A llama, a villager and an iron golem are none of them `TamableAnimal`, so these
cannot even be *constructed* for them. **That single typing decision is what
splits this cluster into "free" and "build it".**

#### Villagers have no ownership mechanism at all — and no goals either
`Villager` implements `VillagerDataHolder` and `ReputationEventHandler` and
neither `TamableAnimal` nor `OwnableEntity`. There is no owner field, no tame
flag, and nothing ownership-adjacent to build on — villager "reputation" is
per-player gossip about trading, not attachment.

**And the obvious fallback — add a custom follow goal — does not work either.
`Villager`'s bytecode contains ZERO references to `goalSelector`: villagers are
entirely brain-driven.** A goal added to its selector (which would itself need an
accessor mixin, since `Mob.goalSelector` is `protected final`) is overridden by
`MoveToTargetSink` on the same tick. That is CLAUDE.md failure mode 1 — "a
subclass/other system overrides the thing you targeted" — reached by a new route,
and it would have presented as a mixin that applied cleanly and did nothing.

#### So: a tick service, and no new Goal class anywhere in the cluster
`CompanionService` re-issues `getNavigation().moveTo(player, speed)` on a
5-tick cadence. It works regardless of which system owns the mob's movement, which
is why one service drives villagers, golems and the llama alike. This is the
project's established third shape (Green Thumb, Blight Touched, Danger Sense, the
spawn effects).

**Defending needed no new goal either.** `OwnerHurtByTargetGoal`'s entire content
is "read the owner's `getLastHurtByMob()` and target it" — and that accessor is
public and vanilla-maintained. Reproducing the *behaviour* without the *class* is
one line, and because the escort is an iron golem, which already has a
`MeleeAttackGoal`, `setTarget` is immediately actionable. **Nothing about the
fighting is reimplemented; only the choice of target.**

#### ENTITY-SPAWNING IDEMPOTENCY — a new category of correctness for this project
Every effect until now was an attribute or a hook, and for both, `apply()` rebuilds
**derived** state from `AcquiredEffects` — which is why "apply ten times, assert
the value did not move" is the right test and why `addOrUpdateTransientModifier`
makes it free. **A companion effect is the opposite: the wolves are world state
that already exists.** Re-running the spawn is not a no-op, it is fifteen more
wolves, and `apply` runs again on every respawn, rejoin and dimension change.

**The design that looks careful and is a bug:** record each spawned entity's UUID,
resolve them on re-application, top up the shortfall. `ServerLevel.getEntity(UUID)`
only finds entities in **loaded chunks**, so a player who logs in far from their
pack, or steps through a Nether portal, resolves zero live companions and is handed
a fresh set — then another on the next relog. **The failure mode of a top-up design
is unbounded duplication, triggered by exactly the events `apply` is called on.**

**The shipped guarantee is structural instead:** companions are spawned only on
`EffectContext.isFreshPick()`, the same one-shot gate Slashed Pockets' one-time
drop uses. Re-application spawns nothing at all, so "no duplicates on respawn" is
true by construction rather than true if a lookup happens to succeed. The harness
asserts, per effect, both that `isFreshPick` is referenced **and that `getEntity`
is not**.

`CompanionRoster` (Minecraft-free, persisted in `EntropyManager`'s codec, keyed
`playerUuid/effectId`) exists so the service can find the escort and so the run
knows what it created — **not** to decide whether to spawn. Keying on the effect
alone would merge two players' packs on a shared world; that is asserted.

**The honest cost:** a companion that dies stays dead, and nothing re-summons. For
Loyal Pack that is correct — they are real, mortal wolves. For the three
invulnerable effects it cannot arise.

#### Loyal Pack: 15 entities, cost stated
Pathfinding is the real cost, not existence: fifteen `PathfinderMob`s each run
`FollowOwnerGoal`, and a path search is orders of magnitude dearer than an idle
entity's tick. **Vanilla's own `CREATURE` mob cap is 10 per player-area, so a
fifteen-wolf pack is genuinely above what the game budgets for one player's
animals.** It is bounded and one-shot — nothing re-summons, so the count can only
fall — and the pathological case is a confined space, where fifteen wolves shove
each other and re-path constantly. **Recommendation, not a silent change: 15 ships
as specified; `PACK_SIZE` is one constant, and 8 would sit inside vanilla's own
budget while still reading as a pack.**

Wolf armour is real: `Items.WOLF_ARMOR` in `EquipmentSlot.BODY`, applied with the
ordinary `setItemSlot`, so it renders, dyes, absorbs and drops like armour fitted
by hand.

#### The Entourage: "passive mobs" taken literally cannot work
A passive animal has **no attack goal at all**, so `setTarget` on a cow does
nothing and "attacks anything that attacks the player" would mean inventing a
melee goal, a damage attribute and an attack animation for a species with none.
**Iron golems are the honest reading**: `NeutralMob`, so never hostile to the
player unprovoked; already carrying a `MeleeAttackGoal`, which is what makes
`setTarget` actionable; and visually distinct from the wolves. `setPlayerCreated(true)`
stops them defending a village instead of their owner. Four, because a golem deals
7.5–21.5 damage with 100 HP and is 1.4 x 2.7 — more would be a mobility problem.

#### Emotional Support Llama: a double chest is NOT reachable, and the ceiling is arithmetic
Llamas do carry chests natively — `Llama extends AbstractChestedHorse`, with
`hasChest()`/`setChest(boolean)`, a `SimpleContainer`, `HasCustomInventoryScreen`
and NBT persistence all vanilla. But:

```
Llama.getInventoryColumns()                          = hasChest() ? getStrength() : 0
AbstractMountInventoryMenu.getInventorySize(columns) = columns * 3
Llama MAX_STRENGTH                                   = 5
```

**The largest llama inventory that exists is 5 x 3 = 15 slots, against a double
chest's 54 — 27.8% of the request.** Reaching 54 would mean abandoning the llama
container for a custom menu with its own screen, persistence and sync, which is no
longer "a llama carrying a chest". Shipped: a real llama at maximum strength.

Maximum strength needs `LlamaStrengthAccessor`, an `@Invoker` onto the **private**
`setStrength` — `setRandomStrength` rolls `1 + nextInt(nextFloat() < 0.04 ? 5 : 3)`,
so a natural llama is strength 1–3 and hits 5 about 1.6% of the time. **An
`@Invoker` is a materially lower risk class than an injection**: it adds no
behaviour and changes no control flow, and its only shared failure mode is a wrong
target name.

**Invincibility and chest-carrying are entirely independent** — checked because it
was asked. `setInvulnerable` sets an `Entity` flag consulted by `hurt`; `setChest`
sets a synced boolean on `AbstractChestedHorse` gating inventory size. No common
state, and vanilla never clears one when the other changes.

Note `AbstractHorse` taming is a **separate system** from `TamableAnimal` —
`setTamed`/`setOwner` rather than `tame()` — which is precisely why the llama gets
none of the wolves' free goals and rides `CompanionService` instead.

#### Unstable, final: 0–2 blocks, and a flag conflict flagged not resolved
| distance | exp 1.00 | exp 0.75 | exp 0.50 | exp 0.25 |
|---|---|---|---|---|
| **0.0 (min)** | **57.00** | 37.75 | 22.00 | 9.75 |
| 1.0 | **46.94** | 31.43 | 18.61 | 8.46 |
| **2.0 (max)** | **37.75** | 25.61 | 15.44 | 7.23 |

Every point in the band kills a stationary full-health player — 1.9x a health bar
at the far end, 2.9x at the near end. Still avoidable: reaching the 8.0-block cull
from the worst case (TNT at the feet) is 8 blocks, **1.85 s** walking, leaving
**2.65 s of slack** after half a second of reaction; from 2.0 it is 1.39 s and
3.11 s.

**Two corrections to the premise this was requested under, both checked:**

1. **Flamboyant is registered `counterplay = true`**, despite "catching fire kills
   you outright". It is *not* a precedent for `false`. The flag has always meant
   "an in-game answer exists", not "cannot kill you" — under which reading Unstable
   would qualify as `true` too. It ships `false` because that is the more honest
   label, not because Flamboyant did it first.
2. **Unstable is now the only `counterplay = false` effect among 55.** There is no
   precedent to transfer, so **the 25-50 range cannot be justified by analogy — and
   CLAUDE.md Part 2 ("bad effects below entropy 40 must be counterplay-survivable")
   forbids it as written.** Left at 25-50 as requested, with the conflict asserted
   in the harness so it cannot be forgotten. The clean fix is **40-60**, exactly as
   Glass Cannon Pact already sits above the rest of Tier 2 for its own reason.

#### Companion movement: catch-up, hold bands, and the Audience state machine
Three systems on top of the companion cluster, all decided in
`CompanionMotion` — **Minecraft-import-free**, because the spawn cluster already
proved that the component needing a `ServerLevel` for every line is the one that
ships untested. `CompanionService` keeps only what genuinely needs the world:
resolving entities, clipping line of sight, issuing navigation.

#### The crowding bug: root cause CONFIRMED, and it was two things
Reported as escorts standing on the player. Both causes read out of bytecode:

1. **`moveTo(Entity, speed)` has no stop distance.** It is
   `createPath(entity, 1)` → `createPath(Set.of(entity.blockPosition()), 1, …)`, so
   **every path targets the player's own block with accuracy 1.** `FOLLOW_START`
   gated only *when a new path was issued*; the path itself always aimed to within
   a block of the player.
2. **Nothing ever called `stop()`.** A path issued at 6.1 blocks ran to completion
   at ~1 block. There was no stop-distance behaviour anywhere in the loop.

**Fix: navigate to a computed point on a standoff *ring*, never to the player, and
`stop()` on arrival in band.** `moveToRing` puts the target at
`player + normalise(companion − player) × radius`, so **approach and retreat are
the same instruction** — which is what stops the two cases drifting apart — and the
ring is the *middle* of the band, so arriving lands strictly inside it and cannot
re-trigger. A settled escort issues **zero** paths, strictly less work than the old
re-path-every-5-ticks.

#### Catch-up teleport: the threshold is vanilla's, the signal is closure rate
**12 blocks, and it is not invented.** `TamableAnimal.shouldTryTeleportToOwner()`
is `distanceToSqr(owner) >= 144.0` — so wolves (which self-teleport at exactly this
distance via `FollowOwnerGoal`), golems and the llama all catch up at the range a
player's pet intuition is already calibrated on, instead of at three different ones.

**"Stuck" cannot be "hasn't moved"** — a companion pathing in circles round a fence
moves constantly and gets nowhere. The signal is **is the gap actually shrinking**:
sample distance every **20 ticks (1 s)** and require **1.0 block of closure**.

The bar comes from real speeds. A mob's ground acceleration is its
`MOVEMENT_SPEED` **squared** (CLAUDE.md 1e), so a golem or llama at modifier 1.0
manages `0.25² = 0.0625` → **~2.70 b/s**, a wolf `0.3² = 0.09` → ~3.9 b/s. **1.0
block/second is ~37% of a golem's flat-out speed** — trivially cleared by anything
genuinely approaching even while detouring, far above the noise of shuffling in
place. **3 consecutive failures** (3 seconds) are required, so rounding a tree or
waiting on a door teleports nobody.

Two deliberate properties, both asserted:
- **A player outrunning their escort counts as a stall.** Sprinting at 5.6 b/s away
  from a 2.7 b/s golem makes the gap grow, closure is negative, it fires. That is
  the case the feature exists for.
- **The distance gate is checked first and independently**, so a companion milling
  about at 4 blocks can fail every progress check forever and is left alone.

Landing spot is `SafeSpawn` at 2–4 blocks, comfortably inside the 12-block
threshold so a teleport cannot land somewhere that immediately re-qualifies. The
window is *consumed* on firing, so it does not re-trigger while the companion
settles. **The Audience is excluded by design** — it is supposed to lose track and
wander; teleporting it to heel would delete the effect.

#### The Entourage's 3–5 hold band
- **3 is set by the golem's own size**, not taste: 1.4 wide × 2.7 tall, so at 3
  blocks four of them ring the player without overlapping each other or the player,
  and the view past them stays clear.
- **5 keeps them inside melee reach** of whatever is attacking the player — a golem
  holding at 8 arrives after the hit lands.
- The 2-block band is wide enough that ordinary player movement does not constantly
  re-path, and the ring target of **4.0** is the anti-jitter property.

`FOLLOW_START` is **deleted**, not repurposed — a constant that gated only path
issuance, while the path ignored it, is exactly the kind of thing a later session
re-wires believing it means something. The harness asserts its absence.

#### THE AUDIENCE STATE MACHINE — the most novel AI in the project
Villagers are brain-driven (zero `goalSelector` references), so this is tick-driven
navigation override, not a `Goal` — a `Goal` would be silently overridden by
`MoveToTargetSink` on the same tick.

**Four states, in strict priority order:**

| priority | state | condition | action |
|---|---|---|---|
| 1 | **BACK_OFF** | `d < 16` | walk out to the 16-ring — *even if seen* |
| 2 | **FROZEN** | can be seen | `navigation.stop()`, at any distance |
| 3 | **APPROACHING** | unseen and (`d > 32`, or already approaching and `d > 20`) | walk to the 16-ring at speed 1.0 |
| 4 | **IDLE** | otherwise | `stop()`, brain left alone |

**Priority 1 is the one design decision worth arguing.** The brief's freeze rule is
"regardless of distance, *as long as it is not so close it violates the minimum*" —
so the minimum-distance rule is the single thing that outranks a freeze. Without it
a villager the player walked into would freeze in their face, which inverts the
effect.

**The three thresholds, strictly ordered `16 < 20 < 32` so no two rules contradict:**
- **32 = lost-track.** The project's own established awareness number (Danger
  Sense's radius); about the range at which a villager is still a resolvable figure
  rather than a speck, which matters for an effect whose content is being seen;
  **more than 6× the golems' outer hold**, which is the "noticeably farther" the
  design calls for; and comfortably inside the default 10-chunk simulation distance,
  so they are still being ticked when it fires.
- **16 = never closer.** Far enough to read as background presence rather than
  followers, 3× the golems' outer hold so the two effects never visually merge, and
  leaving a 16-block corridor so an approach is a journey rather than a twitch.
- **20 = resume.** Pure hysteresis. Without a second threshold a villager at exactly
  32 would start approaching, immediately no longer qualify, stop, drift out and
  start again — a visible stutter on the boundary. Asserted: a full 34 → 17 approach
  changes state **at most once**.

**Speed 1.0 is already fast and needs no exotic multiplier.** A villager's base
`MOVEMENT_SPEED` is **0.5**, double the golem's 0.25, and mob speed goes as the
square — so modifier 1.0 gives accel `0.25` → **~10.79 b/s: 2.5× a walking player,
1.9× a sprinting one.** The previous 0.5 modifier produced 2.70 b/s, *slower than
walking*, which is why they never kept up. Above 1.0 would be an unusual
`speedModifier` and would read as teleporting rather than hurrying.

**FROZEN is an active `stop()`, not merely "issue nothing"** — the brain would
otherwise keep walking wherever it was already going, and the effect is that being
looked at stops them dead. Line of sight reuses `SafeSpawn.hasLineOfSight`, aimed at
the villager's eye so a head visible over a rise counts as seen — the same reason
`SafeSpawn` aims up the entity's body.

#### Unstable: entropy 40-60, and the invariant conflict is RESOLVED
Raised from 25-50. CLAUDE.md Part 2 requires bad effects below entropy 40 to be
counterplay-survivable, and this one is the registry's only `counterplay = false`
entry — so it could not sit below 40 and could not be excused by precedent
(Flamboyant is registered `true` despite killing outright). **Only the entropy
window moved**: the 0-2 band, the 100-tick fuse, the spherical placement and the
whole damage model are untouched, and the harness asserts each of those explicitly
alongside a sweep that no `counterplay = false` effect sits below 40 anywhere.

---

### The companion post-mortem — two shipped bugs, and the pitfalls that generalise
Two in-game reports: *"Audience villagers stop approaching and never resume"* and
*"Entourage golems are gone after the player dies and respawns."* Both were
diagnosed against the **world save** rather than by reading the source, and the
leading hypothesis was wrong.

#### The stale-player-reference hypothesis: REFUTED, and worth recording as refuted
The plausible story was that something cached the `ServerPlayer` from `apply()`, and
`PlayerList.respawn` builds an **entirely new `ServerPlayer`** (same UUID) — so both
symptoms would share one root cause. It is false, in both directions:

- **Mod side.** `CompanionService.tick` re-reads `server.getPlayerList().getPlayers()`
  every pass; every roster lookup is keyed `player.getUUID().toString()`;
  `EffectContext` is constructed at exactly one call site (`EntropyManager:843`) and
  never stored. There is no cached player anywhere in the companion system.
- **Vanilla side, and this is the reusable part.** A tamed owner is stored as
  `EntityReference<LivingEntity>` — internally `Either<UUID, StoredEntityType>`.
  `getEntity` checks `isRemoved()` on the held entity and, when true, **writes the
  reference back down to the UUID branch** (`Either.left(entity.getUUID())`) before
  resolving through `UUIDLookup.lookup`. **Vanilla self-heals a stale entity
  reference.** So Loyal Pack and the llama are structurally safe across a respawn and
  needed no change — verified, not assumed.

**Keep the hypothesis in mind for anything that caches a player**, but check
`EntityReference` before assuming vanilla ownership breaks across a respawn: it does
not.

#### Bug 1 — "gone" meant unloaded, not dead. `getEntity(UUID)` is loaded-only, and that breaks the feature that needs it most
The four golems were **alive at 94-97/100 HP, 400.9-407.0 blocks from the player**,
read straight out of `entities/*.mca`. Nothing had killed them.

`CompanionService.catchUp` resolved companions with `Level.getEntity(UUID)`, whose
bytecode is `getEntities().get(uuid)` on `LevelEntityGetter` — **loaded entities
only**. `CompanionRoster`'s javadoc already recorded that limitation *for spawn
top-up*, and the consequence for **movement** was missed:

> **The further a companion is left behind, the less able the catch-up teleport is to
> do anything about it — and past simulation distance (~160 blocks) it cannot act at
> all. The recovery mechanism was weakest in exactly the case it existed for.**

A death respawn is the worst instance and it is routine: respawn puts the player at
their spawn point, arbitrarily far, in one tick.

**Fix:** `CompanionService.gather(server, player)`, called from the same three hooks
as `reapplyAll` (JOIN / AFTER_RESPAWN / AFTER_PLAYER_CHANGE_LEVEL). It resolves with
**`ServerLevel.getEntityInAnyDimension(UUID)`** — which tries this level then iterates
`getAllLevels()`, so a companion left in the Nether is still found — and teleports
with `teleportTo(ServerLevel, ...)` rather than `snapTo`, because `snapTo` cannot
cross dimensions. Companions are gathered to **per-effect** rings (escorts to 2-4,
the Audience to its own 16-20), since dropping villagers at heel would violate
`MIN_DISTANCE` on the arrival tick and instantly BACK_OFF all ten.

**Why the hook and not the tick loop:** at the moment of the respawn the companion's
chunk is still loaded, because the player was standing in it a fraction of a second
earlier. That is the window the fix uses.

**Stated limit:** a companion that had *already* unloaded before the event (walk 500
blocks, then relog) still cannot be resolved — nothing records where it was, and
there is no vanilla lookup for an unloaded UUID. It logs its own cause. The complete
fix is to persist last-known position in the roster; not built, because the reported
failure did not need it.

#### Bug 1b — the invulnerability gap was TOTAL, not partial
`TheEntourageBehavior.apply` called only `setPlayerCreated(true)`. **It never called
`setInvulnerable(true)` at all** — the Audience and the llama both did. Confirmed in
the save: golems read `Invulnerable=0` and were already damaged. `CompanionRoster`'s
contract is "a companion that dies stays dead; for the three invulnerable effects it
cannot arise" — so the Entourage was the one companion invulnerable *by contract* and
mortal *in fact*. The harness now checks all three together, plus Loyal Pack's
deliberate absence, so one cannot drift from the others again.

#### Bug 2 — a state machine whose highest-priority rule made a lower one unreachable
`CompanionMotion.audienceState` tested `canBeSeen -> FROZEN` **before**
`distance > lostTrackDistance -> APPROACHING`, documented as "being watched stops
them dead, **at any distance**". That sentence is the bug:

**`canBeSeen` is a line-of-sight clip, not a facing test — the player need not be
looking at the villager, or anywhere near it.** Outdoors the ray survives for as far
as it runs, so FROZEN won at every distance and the APPROACHING branch was **dead
code in open terrain**. Evidence: all ten villagers at **60.1-140.3 blocks**, every
one past the 32-block threshold, none approaching, and **no death involved** — which
is what rules the respawn hypothesis out for this symptom specifically.

**Fix — the order is the whole change:** `BACK_OFF` -> `APPROACHING (lost track)` ->
`APPROACHING (hysteresis)` -> `FROZEN` -> `IDLE`. The hysteresis clause also had to
move above `FROZEN`: an approach that line of sight can interrupt at 25 blocks
strands the villager in the corridor it is meant to cross. The freeze is intact
everywhere it was actually wanted — inside the corridor — and the harness asserts it
re-freezes on the way back in, so this reorders the freeze rather than deleting it.

#### 1j. A distance-capped vanilla helper that you reimplement must keep the cap
`SafeSpawn.hasLineOfSight` claimed in its javadoc to be "exactly the clip
`LivingEntity.hasLineOfSight` performs". It was not. Vanilla's
`hasLineOfSight(Entity, Block, Fluid, double)` compares `Vec3.distanceTo` against
`ldc2_w 128.0d` and returns `iconst_0` **before clipping at all** (it also returns
false for different levels). The reimplementation had neither gate — so it answered
"visible" for pairs vanilla calls invisible, and paid for a 140-block ray to do it.
Invisible at spawn distances (2-40 blocks, where the gate never fires), which is why
it survived; it surfaced only once `CompanionService` began asking about companions
at 137 and 140 blocks. **`MAX_SIGHT_DISTANCE = 128.0` is now applied.**

#### 1k. A green harness is not evidence when the assertion was copied from the javadoc
The most uncomfortable finding of the session. The Audience state machine shipped
with **three explicit assertions requiring the buggy behaviour**, including verbatim:

> `PASS  seen at 40 blocks -- beyond lost-track -- still FREEZES: being watched
> outranks wanting to follow`

The harness was green *because* it encoded the bug. Those assertions were written
from the same javadoc that described the wrong design, so they tested that the code
matched the prose — not that the prose was right. **When a component's tests are
derived from its own doc comment they can only catch drift, never a wrong
specification.**

The counter-practice now used here: drive the regression from **observed failure
data**. The ten real distances out of the world save (60.1 ... 140.3) and the four
real post-respawn distances (400.9 ... 407.0) are hard-coded into the harness, so the
reported symptom itself is the assertion and no amount of internally-consistent prose
can make it pass again.

#### The diagnostic that resolved both, and should be reached for first
**The world save, decoded directly.** `run/logs/latest.log` proved the effects
applied cleanly and showed the two `Re-applied 2 effect(s)` lines from the respawn —
but it could not say whether the golems were dead or merely far away, and that
distinction was the entire question. A ~90-line NBT/Anvil reader over
`dimensions/*/entities/*.mca` answered it in one pass: entity present, `Health`,
`Invulnerable`, exact position, and therefore exact distance to the player read from
`players/data/<uuid>.dat`. **For any "my entity is gone" report, decode the region
files before forming a hypothesis** — "alive at 400 blocks" and "dead" produce
identical in-game symptoms and completely different fixes.

Two mapping notes that cost time here, worth recording:
- **The `javap` recipe in `entropy-mappings` names the `minecraft-clientonly-deobf`
  jar, which does not contain `LivingEntity`, `ServerLevel` or `Level`.** Server and
  common classes live in `minecraft-common-deobf-26.1.2.jar` in the same
  `minecraftMaven` tree. Using the wrong jar fails as `Error: class not found`, which
  reads like a wrong class name rather than a wrong classpath.
- Singleplayer player data is at `<world>/players/data/<uuid>.dat` in this version —
  not `playerdata/`, and not `level.dat`'s `Data/Player`.

---

### The companion buff/watch batch — four findings, two of them general rules

#### 1l. TO BUFF A MOB'S SPEED BY x, MULTIPLY ITS ATTRIBUTE BY sqrt(x)
The most reusable number in this batch, and the one that would have shipped wrong in
a way nothing in the build could catch.

Finding 1e already recorded that **a mob's ground acceleration is its
`MOVEMENT_SPEED` squared** — `Mob.setSpeed(f)` calls `super.setSpeed(f)` *and*
`setZza(f)`, so the forward *input* is the speed value where a player's is a
normalised 1.0, and `moveRelative` multiplies the two. The consequence for *tuning*
was never drawn, and it is the whole story:

- Steady-state ground speed is **linear in acceleration** (`v <- 0.546 v + a`
  converges to `a / 0.454`).
- Acceleration is the attribute **squared**.
- Therefore **real b/s goes as the square of the attribute**, and the attribute
  multiplier wanted for a real speed multiplier `m` is `sqrt(m)`.

The project's own two published figures confirm the shape rather than assume it: a
golem at attribute 0.25 accelerates at 0.0625 and reaches **2.70 b/s**; a villager at
0.5 accelerates at 0.25 and reaches **10.79 b/s** — 4x the acceleration, 4x the speed,
exactly.

| wanted | naive attribute x | what it really delivers | derived attribute x | delivers |
|---|---|---|---|---|
| **+25%** (Entourage) | 1.25 | **+56.25%** | **1.118034** | +25.0% |
| **+50%** (Audience) | 1.50 | **+125.0%** | **1.224745** | +50.0% |

**The naive form overshoots by roughly the buff again**, and the error is invisible:
"the golems feel faster" is true either way, and nobody times a mob with a stopwatch.
Same perceptual-threshold blindness that shipped Magnetic Boots at 1.5x and the first
Blight Touched.

`CompanionBuffs.speedModifierAmount(m) = sqrt(m) - 1` holds the derivation once and is
**Minecraft-free**, so the harness drives it — including the inverse round trip and
both naive-form traps as explicit assertions.

**The two shipped buffs, worked through:**

| | base attr | base b/s | target b/s | needed accel | effective attr | `ADD_MULTIPLIED_BASE` |
|---|---|---|---|---|---|---|
| Entourage golems | 0.25 | 2.70 | **3.375** | 0.078125 | **0.2795085** | **+0.118033989** |
| Audience villagers | 0.50 | 10.79 | **16.185** | 0.375 | **0.6123724** | **+0.224744871** |

Both bases are javap-verified in `IronGolem.createAttributes` (MAX_HEALTH 100.0,
MOVEMENT_SPEED 0.25, ATTACK_DAMAGE 15.0, KNOCKBACK_RESISTANCE 1.0, STEP_HEIGHT 1.0)
and `Villager.createAttributes` (MOVEMENT_SPEED 0.5). 16.185 b/s is **2.88x a
sprinting player**, so the Audience now crosses its whole 32→16 corridor in under a
second.

**Buff the attribute, not the navigation `speedModifier`.** The modifier only applies
to paths this mod issues; the attribute also covers the golem's own `MeleeAttackGoal`
pursuit and the villager's brain-driven strolling — one figure rather than two that
can disagree.

#### 1m. For a SPAWNED companion the attribute rule INVERTS: permanent, not transient
Every player effect applies modifiers **transiently**, deliberately, so
`AcquiredEffects` stays the single source of truth. **Companions are the exact
opposite and the rule must be inverted, not copied.** Their `apply` is gated on
`isFreshPick()` and never runs again, so there is nothing to re-derive a transient
modifier from — it would vanish on the first chunk unload with no hook to restore it.

`AttributeInstance.pack()` writes **`baseValue` and `permanentModifiers` and nothing
else** (javap-verified), and that packed list is ordinary entity NBT saved with the
chunk. So `addOrReplacePermanentModifier` persists and `addOrUpdateTransientModifier`
does not. A modifier rather than `setBaseValue` because the `Identifier` keeps the
buff attributable and makes re-application replace rather than stack.

Also: `applyMaxHealth` must **refill the bar**. Raising `MAX_HEALTH` raises the
ceiling only — same reason Brittle Bones clamps downward and Phoenix Chambered Heart
grants Regeneration alongside Health Boost. A 500 HP golem would otherwise spawn at
100/500.

**Flagged, not reconciled:** the Entourage's 500 HP is currently unreachable because
the golems are also `setInvulnerable(true)`. It is insurance for the day
invulnerability is reconsidered, not something the player can feel today. Note also
that the requested "+400%" and a "+400 flat" reading coincide at 500.0 here, because
the base happens to be 100 — so no interpretation was at risk.

#### 1n. `LookControl.setLookAt` LOSES to a brain, and the offsets say so
Part 5's investigation, and it is failure mode 1 (something else overrides what you
targeted) reached by yet another route — this time without a mixin *or* a `Goal`.

The obvious implementation of "the villagers turn to watch you" is
`villager.getLookControl().setLookAt(player)` from a tick service. **It does not
persist.** Inside `Mob.serverAiStep()`, javap-verified by offset:

| offset | call |
|---|---|
| 166 | `PathNavigation.tick` |
| **192** | `customServerAiStep` → `Brain.tick` → **`LookAtTargetSink`**, whose entire tick is `getLookControl().setLookAt(lookTarget.currentPosition())` |
| 223 | `MoveControl.tick` |
| **239** | **`LookControl.tick`** — the only consumer of what was set |

A service on `END_SERVER_TICK` runs after 239, so its `setLookAt` is **overwritten at
offset 192 of the next tick, before offset 239 ever reads it**, for as long as the
brain holds a `LOOK_TARGET`. And it essentially always does: `LookAtTargetSink` is
registered in the villager's **core** package (so it runs in every activity), and
`SetEntityLookTarget` / `SetLookAndInteract` feed it — ten villagers spawned as a
group are permanently inside each other's 8-block look range.

**So write `MemoryModuleType.LOOK_TARGET` instead**, as
`new EntityTracker(player, true)` (eye height — they look at your face). Same pattern
as Green Thumb: *drive the schedule yourself, perform the change through vanilla's own
transition.* `LookAtTargetSink` then does the rotation on the brain's own tick with
vanilla's gradual turn rate, and there is nothing left to fight.

**Refresh EVERY tick, not on the 5-tick movement cadence.** The write lands after the
brain tick, so it owns the memory for exactly the *next* tick before a competitor may
reclaim it. A 1-in-5 refresh hands the look to another villager four ticks in five,
which at `LookControl`'s gradual turn rate is indistinguishable from the feature not
working. Cost is one map lookup and one memory write per villager per tick.

**The one side effect, and its containment.** `SetWalkTargetFromLookTarget` is a
member of the villager's **idle** `RunOne` (javap-verified in
`VillagerGoalPackages.getIdlePackage`, and again in `getPlayPackage`), so pointing
`LOOK_TARGET` at the player occasionally makes the brain decide to *walk* to within 2
blocks of them. `CompanionService` erases `WALK_TARGET` **in `BACK_OFF` only** — the
one state where the brain wanting to close is unambiguously wrong for the effect — and
leaves the brain's errands alone everywhere else.

**Gate: everything except `APPROACHING`.** A villager mid-approach looks where it is
going; that is the one state with a competing claim on the head. The gate is
`CompanionMotion.shouldWatchPlayer(AudienceState)` — trivial as a function and written
as one anyway, because it is the rule the harness can drive where the mechanism needs
a live brain. `CompanionService`'s approach-tracking `Set<String>` became a
`Map<String, AudienceState>` for the same reason: the look gate is driven by the state
machine itself rather than by a second, parallel notion of "is it running".

#### 1o. Widening a teleport radius buys warning time, not a different distribution
The catch-up drop ring went **2-4 → 6-8 blocks**, against the report that companions
sometimes teleport into a sprinting player's path and appear abruptly in front.

| | old (2-4) | new (6-8) |
|---|---|---|
| worst-case warning at a sprint (5.6123 b/s) | **0.36 s** | **1.07 s** |
| best case | 0.71 s | 1.43 s |
| apparent size on arrival (goes as `1/d`) | baseline | **~3.5x smaller** |

**Stated honestly, and this is the durable part: the drop angle is drawn uniformly, so
a quarter of teleports still land in the 90° cone ahead whatever the radius is.**
Widening buys reaction time and reduces the startle; it does not change *how often* a
companion appears ahead. **The targeted fix is a directional bias in `SafeSpawn`'s
angle draw** — re-draw candidates whose bearing is within ~60° of the player's
yaw/velocity heading, spending a few of the existing `ATTEMPTS` on it and falling back
to any valid spot rather than failing. That addresses the distribution rather than the
magnitude. **Proposed, not shipped**, deliberately: shipping both at once makes the
in-game test unable to say which one worked.

**There is a hard ceiling on the radius and it is close.** `SafeSpawn` measures this
band **horizontally** and may move a candidate up to `VERTICAL_SEARCH = 8` blocks
vertically, while the catch-up gate is a **3D** distance of 12. So the worst-case real
drop distance is `hypot(8, 8) = 11.31` — **0.69 blocks of margin.** A maximum of 9
would give `hypot(9, 8) = 12.04`, and a teleport could land somewhere that immediately
re-qualifies for another. Asserted in both directions.

**Consequence worth knowing:** escorts are now dropped *outside* the Entourage's 3-5
hold band, so a caught-up golem walks in from 6-8 to the 4-block ring instead of
arriving in band. At the new 3.375 b/s that is about a second, and it reads better
than materialising at heel.

#### The Audience's gather recovery was ALREADY BUILT — verify before rebuilding
Recorded because a session brief asserted the opposite. `CompanionService.GATHER_SPECS`
has contained a `TheAudienceBehavior` entry since the freeze-deadlock fix, targeting
the Audience's **own** ring (`MIN_DISTANCE` 16 → `RESUME_DISTANCE` 20) rather than the
escorts' close ring, and `gather` is called from `EntropyMod.reapplyTo` — i.e. from the
same JOIN / AFTER_RESPAWN / AFTER_PLAYER_CHANGE_LEVEL hooks as `reapplyAll`, using
`getEntityInAnyDimension` and `teleportTo`.

What was genuinely missing was the **proof that the landing spot does not fight the
state machine**, which is now asserted exhaustively: every landing distance across the
whole 16-20 ring, seen and unseen, resolves to `FROZEN` or `IDLE` and never to
`BACK_OFF` or `APPROACHING`. Two boundary facts carry it — `gather` clears the
villager's recorded state so `wasApproaching` is false, and `SafeSpawn`'s horizontal
band plus the 8-block vertical search gives a worst-case 3D landing of
`hypot(20, 8) = 21.54`, still inside lost-track at 32.

---

### The three-bug companion session — one refutation, two confirmed root causes

Three in-game reports: *golems invisible*, *the Audience does not follow a teleport
or dimension change*, *the Audience's look-at-player fires occasionally rather than
continuously*. Two resolved to confirmed root causes with fixes; one is a
**refutation with no cause yet established**, recorded honestly as such.

#### 1p. A COMPONENT THAT IS CORRECT AND SIMPLY NEVER INVOKED — a new failure mode
This is the durable finding of the session and it is distinct from every mode in
CLAUDE.md's catalogue. Those are all about a change that *runs* and is then
overridden, re-clamped, discarded or mistimed. **This one never runs at all.**

`CompanionService.gather` was correct, tested, and wired — to
`ServerPlayerEvents.JOIN`, `AFTER_RESPAWN` and
`ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL`. **An ordinary
same-dimension teleport is none of those.** javap on
`ServerPlayer.teleport(TeleportTransition)`:

| offset | what |
|---|---|
| 35–45 | load `transition.newLevel()` and the current `level().dimension()` |
| **62–67** | `if_acmpne 104` — *are the two dimensions different?* |
| 71–100 | **same dimension:** `connection.teleport(...)`, `resetPosition()`, `postTeleportTransition`, **return** |
| 104–287 | different dimension: `removePlayerImmediately`, `setServerLevel`, `addDuringTeleport` |
| **289** | **`triggerDimensionChangeTriggers(oldLevel)`** |

and Fabric's `ServerPlayerMixin` fires `AFTER_PLAYER_CHANGE_LEVEL` from **exactly
one place**: `@Inject(method = "triggerDimensionChangeTriggers", at = @At("TAIL"))`.
So a `/tp`, an ender pearl, a chorus fruit and every command-driven move take the
early branch and fire **nothing**. Confirmed in `run/logs/latest.log`: four `/tp`s
with The Audience held, and not one `Companion gather` line — the recovery had never
executed in play.

**The harness could not have caught it, and the reason generalises.** It drove
`shouldGather` with the real post-respawn distances (400.9–407.0) and passed. There
was even a wiring assertion — `classReferences(EntropyMod.class, "gather")` — and it
passed too. **A call site existing is not the same claim as the events it is
registered on being the events the player's action fires.** The first proves a
reference in a constant pool; the second is about vanilla's control flow, and only
bytecode answers it.

> **Rule: when a recovery is bound to an event, establish by bytecode which vanilla
> code path actually reaches that event, and test the trigger and the decision as
> ONE path. Testing the decision alone will pass for a component nothing calls.**

**The fix does not add a fourth event — it stops depending on events.**
`CompanionMotion.TeleportWatch` samples each player's position every tick and reports
a discontinuity: a level change (unconditional), or a single-tick move past
`TELEPORT_DELTA` = **16 blocks**. Sixteen is not tuned; it is the same number and the
same argument as `TramplePath.MAX_SEGMENT` — the fastest sustained travel in the game
is elytra-with-rockets at roughly **2 blocks/tick**, so 16 is a gap between what
movement can produce and what only a discontinuity can. A false positive is harmless
anyway, because `shouldGather` is re-asked per companion and anything inside 12
blocks is left alone. Minecraft-free, so the harness drives the **trigger**: 1200
consecutive elytra-speed ticks never fire it, a `/tp` does, a nether portal does even
though it *divides* the coordinates by 8, and the tick after a jump does not re-fire.

Two rules the class exists to hold, both asserted:

- **`rebase` after an event-driven gather.** Otherwise the JOIN/RESPAWN/DIMENSION
  path gathers and the watcher reports the same jump again one tick later.
- **`retain` is unconditional** — the identical guard `SpawnSchedule`'s harness
  already caught, where one player leaving as another joins leaves the sizes equal
  and the departed entry behind forever.

**Corrected from the previous session's record:** the entry above says the Audience's
gather recovery "was ALREADY BUILT — verify before rebuilding". That is true of the
`GATHER_SPECS` entry and the landing-ring proof, and it is exactly the kind of
statement that stops the next session looking further. The recovery was built. **The
trigger for the reported case did not exist.**

#### 1q. `EntityTracker.isVisibleBy` IS NOT A RAY CAST — it is the mob's own sensor
The Audience's look-at-player fired intermittently. The write was correct;
`LookAtTargetSink` was **deleting** it. Four javap-verified steps, and the failure is
inevitable rather than occasional once they are laid out:

1. `LookAtTargetSink.canStillUse` is
   `getMemory(LOOK_TARGET).filter(t -> t.isVisibleBy(mob)).isPresent()`, and its
   `stop()` is a bare `brain.eraseMemory(LOOK_TARGET)`. **A tracker that answers "not
   visible" does not merely fail to turn the head — it erases what you just wrote.**
2. `EntityTracker.isVisibleBy(mob)` for a `LivingEntity` target is
   `mob.getBrain().getMemory(NEAREST_VISIBLE_LIVING_ENTITIES).map(n -> n.contains(target))`.
   No clip, no ray — **the mob's own perception memory.**
3. That memory comes from `NearestLivingEntitySensor.doTick`:
   `getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(getAttributeValue(FOLLOW_RANGE)), ...)`,
   wrapped in a `NearestVisibleLivingEntities` whose `contains` additionally applies
   the sensor's own line-of-sight predicate. `Sensor()` is `this(20)`, so it refreshes
   only every 20 ticks.
4. **`Villager.createAttributes` sets only `MOVEMENT_SPEED` (0.5)**, so `FOLLOW_RANGE`
   is `Mob.createMobAttributes()`'s **16.0** — finding 1e's 16-not-32 trap again.

**The Audience deliberately holds the player at `MIN_DISTANCE` 16 to
`LOST_TRACK_DISTANCE` 32.** So the player was outside the villager's own sensor box
essentially always, and the sink erased the memory on the next brain tick. The look
engaged only in the moments a villager happened to sit inside 16 blocks with clear
sight — which is precisely "occasionally, not continuously". Refreshing every tick
(which the code already did, correctly) could not help: the erase happens on the
brain tick that follows each write.

**Fix: `BlockPosTracker`, whose `isVisibleBy` is literally `iconst_1; ireturn`.**
Unconditionally visible, so the sink can never stop and can never erase. Built from
`player.getEyePosition()` **every tick**, which is what makes a fixed-position tracker
equivalent to a following one — never more than a tick stale, and `BlockPosTracker(Vec3)`
stores the vector exactly rather than rounding to a block centre.

**The rejected alternative is worth recording:** raising the villagers' `FOLLOW_RANGE`
to 32+ would also work, and would widen every *other* consumer of
`NEAREST_VISIBLE_LIVING_ENTITIES` — hostile avoidance, panic, social interaction — as
a side effect of a cosmetic fix, while still losing the look behind any wall.

**And the harness was green on the bug, for the second time in this class.** The
shipped assertion was `classReferences(CompanionService, "EntityTracker")` with the
message *"...as an EntityTracker on the player, tracking eye height so they look at
your face"* — written from the same javadoc that chose the wrong tracker. **1k again:
a test derived from a component's own doc comment can only catch drift, never a wrong
specification.** It now asserts the *property* the tracker must have, against the
consumer that was deleting the memory.

#### 1r. Golems invisible: the shared-flags hypothesis is REFUTED, and no mod-reachable path to invisibility exists
Investigated as a Danger-Sense-style packed-flag collision — `setInvulnerable` or
`setPlayerCreated` flipping the invisible bit inside `Entity.DATA_SHARED_FLAGS_ID`
alongside the intended one. **It is not that, in both directions:**

- **`Entity.setInvulnerable(boolean)` is four instructions: `aload_0; iload_1;
  putfield invulnerable:Z; return`.** A plain non-synced field. It touches no synched
  data at all and is **never transmitted to the client**.
- **`IronGolem.DATA_FLAGS_ID` is IronGolem's own accessor**, `SynchedEntityData
  .defineId(IronGolem.class, BYTE)` — constant-pool entry `#96 = Fieldref
  IronGolem.DATA_FLAGS_ID`, not `Entity.DATA_SHARED_FLAGS_ID`. `setPlayerCreated`
  reads and writes bit 0 of that separate byte.
- **No subclass overrides `setInvulnerable` or `setInvisible`** anywhere from
  `LivingEntity` down to `IronGolem`.

Two stronger, negative results follow, and they are the reusable part:

- **`setInvisible` is referenced by exactly two classes in the whole
  `net.minecraft.world.entity` package: `Entity` (the definition) and `LivingEntity`.**
  `LivingEntity.updateInvisibilityStatus()` is `setInvisible(hasEffect(INVISIBILITY))`
  and nothing else. **So server-side invisibility requires the Invisibility mob
  effect, and this mod grants it to no companion.**
- **The only client-side route to a skipped render is that same flag.**
  `LivingEntityRenderer.isBodyVisible` is `!state.isInvisible`; `getRenderType`
  returns null only when the body is invisible, not translucent and not glowing; and
  `isInvulnerable` is read by **no** class in `net.minecraft.server.level` or in any
  renderer.

**So the reported symptom cannot be caused by anything this mod sets, and no fix is
claimed.** What the investigation also found is why the report could not be resolved
from evidence: `CompanionSpawner` logged **only on shortfall**, so a successful
placement said nothing at all, and "the golems did not appear" and "the golems
appeared eight blocks below the ledge you were standing on" produced identical
records. That is 1g verbatim. `CompanionSpawner` now logs every placement at INFO
with the block position, the horizontal distance and **`dy` called out separately** —
the relevant number, because `SafeSpawn` measures companion bands *horizontally* and
may move a candidate up to `VERTICAL_SEARCH` = 8 blocks vertically, so a golem can be
comfortably inside its 2–6 band and still be out of sight over an edge. It also logs
`addFreshEntity`'s return value, which nothing had ever checked.

> **Rule, and it is the same one 1g states: a spawn that logs only its failures is a
> spawn nobody can debug. Log where the thing actually landed.**

#### Mapping note: `ResourceKey.location()` does not exist
It is **`ResourceKey.identifier()`** in this mapping (alongside `registry()` and
`registryKey()`). Every tutorial writes `level.dimension().location()`; it fails to
compile here.

---

### 1s. `setInvulnerable` IS NOT ONLY A DAMAGE DECISION — it also deletes targetability
**Supersedes the two entries above that call the Entourage one of "the three
invulnerable effects" and that record adding `setInvulnerable(true)` as a fix.** The
flag was added, shipped for one session, and has now been removed. It is **two** now:
The Audience (whose registry description literally says "invincible") and the llama.

**The damage half was exactly as designed and is worth having written down**, because
it is smaller than "everything". `Entity.isInvulnerableToBase(DamageSource)` is:

```java
isRemoved()
 || (this.invulnerable && !src.is(#bypasses_invulnerability) && !src.isCreativePlayer())
 || (src.is(#is_fire) && fireImmune())
 || (src.is(#is_fall) && this.is(#fall_damage_immune))
```

`LivingEntity.isInvulnerableTo` is that `|| EnchantmentHelper.isImmuneToDamage(...)`,
and it is the **first statement of `hurtServer`** (`ifeq 11; iconst_0; ireturn`), so
nothing downstream runs. The shipped tag is exactly two entries —
`minecraft:out_of_world` and `minecraft:generic_kill` — and `isCreativePlayer()` is
`getEntity() instanceof Player p && p.getAbilities().instabuild`.

> **So an invulnerable entity can be hurt by exactly three things: the void, `/kill`,
> and a Creative-mode player.** Survival player attacks, every mob attack, lava, fire,
> explosions, drowning, suffocation, cactus, magic, wither, fall, freezing and
> starvation are all blocked, and `PiercingWeapon.canHitEntity` short-circuits on
> `isInvulnerable()` so a mace does not even register a hit. No class from
> `LivingEntity` down to `IronGolem` overrides `isInvulnerableTo`.

**The half nobody chose, and the reason the flag had to go:**

```
LivingEntity.canBeSeenAsEnemy() = !isInvulnerable() && canBeSeenByAnyone()
LivingEntity.canAttack(target)  = (target instanceof Player && PEACEFUL) ? false
                                                             : target.canBeSeenAsEnemy()
Mob.canAttack(target)           = !target.is(GHAST) && super.canAttack(target)
TargetingConditions.test(...)   = if (isCombat && (!attacker.canAttack(target)
                                                   || attacker.isAlliedTo(target))) false
```

`NearestAttackableTargetGoal` uses `forCombat()`, and **so does `HurtByTargetGoal`**
(`forCombat().ignoreLineOfSight().ignoreInvisibilityTesting()`). Therefore an
invulnerable escort **cannot be acquired as a target by any hostile mob, and a mob it
punches cannot retaliate.** Zombies walked past the Entourage to the player, the
golems could never pull aggro, and the effect's own registry description — *"Four iron
golems escort you and attack anything that attacks you"* — described something that
could not occur. It also made the 500 max health from the buff session **unreachable**,
which that session's own javadoc flagged as "presently unreachable behind
`setInvulnerable`" without noticing the two changes contradicted each other.

**Note the `canBeSeenAsEnemy` check inside `TargetingConditions.test` at offset 50 is
NOT the one that matters, and reading only that would exonerate the flag.** That branch
is behind `if (attacker != null) goto 69`, so it serves only the null-attacker form
(`getNearestPlayer`-style queries). The path that kills ordinary mob targeting is
offset 76's `attacker.canAttack(target)`, which reaches `canBeSeenAsEnemy` one call
deeper. **Trace the consumer chain, not the first occurrence of the name** — failure
mode 2 in its "I found *a* use of the value" form.

**The rule that generalises past this effect:** `setInvulnerable(true)` on anything
that is supposed to *participate in combat* is wrong, however convenient the damage
immunity is. It is not a damage modifier — it is a declaration that the entity is not
a combatant, and vanilla's targeting reads it that way. For a companion that should
survive rather than be ignored, **raise `MAX_HEALTH` instead**: at 500 HP an iron
golem absorbs roughly a dozen point-blank creeper blasts (~40 each) or well over a
hundred zombie hits (3-4 each), while staying a legal target.

**Honest cost, stated rather than buried:** the Entourage's golems are genuinely
killable now — by mobs and by the player — so `CompanionRoster`'s "a companion that
dies stays dead" *can* arise for this effect. Health is a replacement for the
guarantee, not an equal of it.

**And the harness was green on it, for the third time in this class.** The shipped
assertion required `setInvulnerable` on all three companions, with the message
*"all three of the contract's 'cannot arise' effects, checked together so one cannot
drift away from the other two again"* — an assertion that a property be **uniform**,
written before anyone asked whether the property was right for each effect. It now
records which effects are invulnerable *by specification* and asserts the Entourage's
flag stays **absent**, with the `canBeSeenAsEnemy` chain named in the failure message
so the next session cannot re-add it for consistency.

---

### The Tier 2 combat/survival batch — Butterfingers Extreme, Vampire Rules, Earthquake
Registry is now **58 effects**. All three are entropy 25-50, permanent, `counterplay = true`,
and in three different categories (COMBAT / SURVIVAL / DEBUFF) so anti-stacking never
separates them from each other.

#### 1t. THE DAMAGE-DEALT DIRECTION IS NOT THE DAMAGE-TAKEN HOOK IN REVERSE
Every damage effect before this one — Iron Skin, Fragile, Giant Size, Flamboyant,
Crouch Invincibility — hooks `hurtServer` with **the player as victim**. Vampire Rules
needed the player as *attacker*, reading the amount actually applied, and **neither of
the two obvious hooks carries that number.** Both were checked before writing anything:

| candidate | what its float really is |
|---|---|
| `Player.attack` → `hurtOrSimulate` arg 1 (what Behemoth Gauntlets modifies) | damage **sent** — before the victim's armour, enchantments, Resistance and absorption |
| `LivingEntity.actuallyHurt(ServerLevel, DamageSource, float)` parameter | **still raw** — javap shows `actuallyHurt` calls `getDamageAfterArmorAbsorb` and `getDamageAfterMagicAbsorb` *itself*, so mitigation happens after entry |
| **`CombatTracker.recordDamage(DamageSource, float)` arg 1** | **the health about to be lost** |

Inside `actuallyHurt` the tail is `recordDamage(source, f)` then
`setHealth(getHealth() - f)`, with the `f <= 0` early return already taken. So arg 1 is
exactly what `setHealth` is about to subtract, and it is the **only** place the
post-mitigation value exists as a value rather than a local expression.

`LivingEntityDamageDealtMixin` is a **read-only `@ModifyArg`** — it returns its argument
untouched. That shape was chosen over an `@Inject` at the same instruction because the
`@Inject` cannot see the float without `LocalCapture`, which is the more brittle of the
two. Nothing else in the project targets `recordDamage`, so there is no chaining
question (contrast the `@ModifyArg`-not-`@Redirect` rule for Slippery Grip, where two
sides genuinely shared one call site).

> **Rule: "the final damage" is a different question from "the damage" at three
> different call sites, and only one of them answers it. Trace to the `setHealth`.**

#### 1u. Hunger's "cap" lives in a PRIVATE method, and the public setters have none
The overflow-into-saturation requirement turned on whether vanilla actually permits it.
It does, and the reason is a smaller detail than expected. `FoodData`, javap-verified:

```java
private void add(int nutrition, float saturation) {
    this.foodLevel       = Mth.clamp(nutrition + this.foodLevel, 0, 20);
    this.saturationLevel = Mth.clamp(saturation + this.saturationLevel, 0.0f, (float) this.foodLevel);
}
public void eat(int n, float mod)  { add(n, FoodConstants.saturationByModifier(n, mod)); }
public void setFoodLevel(int i)    { this.foodLevel = i; }        // NO clamp
public void setSaturation(float f) { this.saturationLevel = f; }  // NO clamp
```

- **The "normal cap" is saturation clamped to the current food level** — at most 20 and
  usually less — and it exists *only* inside the private `add`, which is the entire body
  of `eat`.
- **Both public setters write the field raw.** Nothing re-clamps afterwards:
  `FoodData.tick` only ever *drains* saturation (1.0 per 4.0 exhaustion) and never bounds
  it, and `ClientboundSetHealthPacket` carries saturation as a plain float. Overflow
  above 20 is stable and survives a relog through `addAdditionalSaveData`.

**So an effect that grants food must not route through `eat`** — it would silently
discard everything above the food level, which is precisely the value this effect
exists to produce. The harness asserts `EffectHooks` never calls `eat`.

**The ceiling that ships is ours, not vanilla's.** `MAX_SATURATION = 40.0` (twice
vanilla's cap) because the overflow is genuinely unbounded in the game and a long
grinding session would otherwise bank hours of hunger and delete food as a resource for
the rest of the run.

**"Shank" is two food points, not one.** The bar is 20 points drawn as 10 drumsticks, so
"8 damage restores 1 shank" is `DAMAGE_PER_FOOD_POINT = 4.0`. Reading it the other way
halves the effect, and the two readings differ by exactly 2x — worth stating in the
constant rather than in prose.

**Rounding: the fraction goes to saturation, and that is why nothing is lost.**
`foodLevel` is an `int`, so a 3-damage hit is worth 0.75 of a point and per-hit
truncation would throw away most of the value of ordinary weak hits — the same trap
`EffectHooks.scaleAmount` exists for on the XP side. Rather than carry a per-player
fractional remainder (run state, needing persistence, for a cosmetic amount of
nutrition), the **whole part goes to food and the fraction goes to saturation**, which
is a float. Nutrition is conserved exactly with no state at all; the harness drives 40
consecutive weak hits and asserts the total to 1e-3.

#### 1v. TRUE DAMAGE IS SONIC BOOM, NOT THE VOID — and the difference is Protection
The intuitive pick for unmitigated damage is void damage. **It is wrong**, and the
shipped tag JSON says so in one line. The mitigation pipeline is exactly two gates:

```java
getDamageAfterArmorAbsorb(src, f):  if (!src.is(BYPASSES_ARMOR)) f = armour + toughness reduction
getDamageAfterMagicAbsorb(src, f):  if (src.is(BYPASSES_EFFECTS))      return f;
                                    if (RESISTANCE && !src.is(BYPASSES_RESISTANCE)) f = reduce
                                    if (src.is(BYPASSES_ENCHANTMENTS)) return f;
                                    f = Protection-enchantment reduction
```

| tag | shipped contents |
|---|---|
| `#bypasses_armor` | 19 entries, `out_of_world` among them |
| **`#bypasses_enchantments`** | **`minecraft:sonic_boom`. That is the whole file.** |
| `#bypasses_effects` | `starve` |
| `#bypasses_resistance` | `out_of_world`, `generic_kill` |

**So void damage — which ignores armour, Resistance and even invulnerability — is still
reduced by Protection**, and the Warden's sonic boom is vanilla's *only* precedent for
damage that armour and enchantments both ignore. An effect built on `out_of_world` would
be quietly halved by a diamond set, and would have looked correct in every test that did
not equip armour.

**Earthquake ships its own type rather than borrowing `sonic_boom`**, for the death
message: sonic boom renders as "was obliterated by a sonically-charged shriek".
`entropymod:tremor` is three small JSON files —
`data/entropymod/damage_type/tremor.json` (`"scaling": "never"`, `"exhaustion": 0.0`,
`"message_id": "tremor"`) plus one-entry files at
`data/minecraft/tags/damage_type/bypasses_armor.json` and `.../bypasses_enchantments.json`
— and one lang key. **Tag files merge additively across namespaces unless a file sets
`"replace": true`**, the same property the mod's `potion.potency.*` lang entries rely on
for assets; the harness asserts both copies of each tag are on the classpath and that
neither sets `replace`.

**Stated rather than hidden, what it still does not bypass:** Resistance (deliberate —
`#bypasses_resistance` holds only the two kill-everything types, and a potion the player
chose to drink should count), and the mod's own `EffectHooks.damageTakenMultiplier`, so
Iron Skin and Giant Size scale it and Crouch Invincibility cancels it outright. Those are
effect-vs-effect interactions, not armour.

**No attacker on the `DamageSource`**, deliberately: `LivingEntity.hurtServer` only
applies knockback when the source has an entity, so an attacker-less source shakes the
player without shoving them — the effect gets `#no_knockback`'s behaviour for free.

**Classpath trap this created, and it broke the harness's first draft:** once the mod
ships a file at a *vanilla* resource path, `getResourceAsStream` returns whichever copy
the classloader reaches first — the mod's, containing one entry. The first version of the
"void is in `bypasses_armor`" check read the mod's one-line file and cheerfully reported
that it was not. **Any tag assertion for a path the mod also writes must use
`getResources` (plural) and check every copy.**

#### 1w. `INVULNERABLE_DURATION` SETS THE FLOOR ON ANY MULTI-HIT EFFECT
Earthquake's tremor is **80 ticks (4 seconds)** with the two half-heart hits at **tick 0
and tick 80**. The duration was open in the brief; its lower bound is not a taste
decision.

In `LivingEntity.hurtServer` a landed hit sets `invulnerableTime = 20`, and while that
counter is **above 10** a second hit of *equal or smaller* size is discarded outright
rather than queued. So **two 1.0-damage hits closer than 10 ticks apart are one hit**,
and an effect that promised two would silently deliver one — invisible in play and
invisible to a build. 80 ticks gives an 8x margin, so the promise does not rest on it.

The ceiling is playability: Slowness II is a 30% movement penalty arriving every 45-180s,
and much past four seconds it defines the minute rather than interrupting it.

**Hits at the start and end rather than evenly spaced**, because that makes the window
legible: the first hit says it began, the second says it ended, and the Slowness is
bracketed by them. Evenly spacing two hits inside 80 ticks puts them at 27 and 53, so the
two moments the player must react to — the start and the end — are the two moments
nothing happens.

#### 1x. SpawnSchedule WITHOUT SafeSpawn — they are two components, not one
Earthquake reuses `SpawnSchedule` verbatim (900-3600 ticks, re-rolled per fire, one timer
per player, unconditional `retainAll`) and **references `SafeSpawn` nowhere**. The two
arrived together for Unstable and Creeper Magnet and it would be easy to treat them as
one mechanism; the spawn cluster's own post-mortem is the reason not to, since every line
of `SafeSpawn` needed a `ServerLevel` and that is exactly what made it the untested half
that broke. The harness asserts the absence.

A tremor is 80 ticks long and acts on two of them, so the schedule alone is not enough:
firing opens a window that is then counted down (`EarthquakeService.ACTIVE`, an
elapsed-tick counter per player). It is transient for the same reason the schedule is.
Both decisions it drives — `isDamageTick`, `isFinished` — are Minecraft-free statics on
`EarthquakeBehavior` so the harness drives them, including the 10-tick separation check.
The running tremor is advanced **before** the schedule is ticked, so a new tremor can
never start on a tick the previous one is still using.

#### 1y. Butterfingers Extreme: vanilla has two drop profiles and only one is a throw
`Player.drop(ItemStack, boolean)` is `drop(stack, dropAround = false, includeThrowerName
= arg)`, and `LivingEntity.createItemStackToDrop` branches on `dropAround`:

| `dropAround` | velocity | used by |
|---|---|---|
| `true` | random bearing, horizontal speed `nextFloat() * 0.5`, fixed `+0.2` up | death drops, scatter |
| **`false`** | **`0.3` along the look vector** (pitch and yaw), plus up to `0.02` scatter | the Q key |

The effect uses the second: the player is mid-swing and therefore facing their target, so
a look-directed throw at 0.3 b/t sends the item forward past the mob (roughly 3-4 blocks
before it settles), which reads as the weapon being torn out of the swing. Going through
`Player.drop` rather than building an `ItemEntity` brings three things for free — the
spawn point at `getEyeY() - 0.3` rather than at the feet, `setThrower(player)`, and the
pickup delay so it cannot be re-collected on the tick it leaves.

**`Player.drop` does NOT remove anything from the inventory** — vanilla's own Q path calls
`Inventory.removeFromSelected` first. Copy, clear, then drop; the reverse order duplicates
the item.

**The anchor is the landed hit, and `TAIL` would have been wrong twice.** `Player.attack`
has **three** `RETURN` instructions — offsets 8 (`cannotAttack`), 87 (the cooldown/miss
path) and 350 — and Mixin's `TAIL` binds only the last, so a miss would fire nothing or,
worse, fire depending on which early return happened to be last after a vanilla refactor.
The injection is `SHIFT.AFTER` on `Entity.hurtOrSimulate`, javap-verified as occurring
**exactly once** inside `attack` (offset 242) — the same single call site
`PlayerAttackDamageMixin` modifies the damage argument of.

**Two mixins on one call site is safe here**, and the distinction matters against the
Slippery Grip shape rule: that rule is about two handlers that both *write* one value.
This is an `@ModifyArg` on the argument and an `@Inject` after the call — different
things, neither cancels, and the order between them is fixed by the instruction rather
than by injection priority.

**Chance is 10%, deliberately above Clumsy Digger's 8%, and the two are not comparable.**
Clumsy Digger is an *invisible rate* whose chance is one factor in a product that has to
reach detectability; this is a *discrete visible event* whose risk is the opposite one,
"is it even on" — the failure that retuned Leaky Pockets from 4% to 7%.

| chance | mean attacks between flings | P(incident in a 4-hit fight) |
|---|---|---|
| 3% | 33.3 | 11.5% |
| 6% | 16.7 | 21.9% |
| **10%** | **10.0** | **34.4% — about one fight in three** |
| 15% | 6.7 | 47.8% — every other fight |

**Scope is anything in the main hand, not "weapons"** — same rule and reason as Behemoth
Gauntlets: there is no principled definition of "weapon" available at that point (tools
are data-driven, there is no `SwordItem` hierarchy), and "whatever you are holding" is
legible where "whatever the game considers a weapon" is not. **An empty hand rolls
nothing and consumes nothing**, which makes bare-handed combat a complete counterplay.

---

### Earthquake's tremor retune — Slowness IV, blindness, the dust and the sound
The 80-tick window and the tick-0/tick-80 damage timing are **unchanged across every
retune so far**; everything below happens *inside* the existing window. That is itself
the pattern worth copying: when a curse needs to be more severe, raise the severity and
leave the duration alone — a 60% penalty for four seconds is an interruption, the same
penalty for ten is a punishment.

Findings 1z–1ae. One corrects a rule this project keeps applying by analogy, and **two
(1ac, 1ad) are flagged failure modes that generalise well beyond this effect** — both
produce the symptom "the effect is invisible to the player it targets" with a completely
green build.

#### 1z. THE SQUARED SPEED RULE IS A MOB RULE. It does not apply to players.
Findings 1e and 1l record that real speed goes as the **square** of `MOVEMENT_SPEED`,
and 1l turns that into the `sqrt(m)` tuning rule for companion buffs. **Both are about
mobs, and applying either to a player effect is wrong by nearly half.**

The reason is the one 1e already gives, read the other way: `Mob.setSpeed(f)` also calls
`setZza(f)`, so a mob's forward *input* is its speed value and `moveRelative` multiplies
the two. **A player's forward input comes from `ClientInput` as a normalised 1.0**, so
player ground speed is **linear** in the attribute and the attribute multiplier *is* the
speed multiplier. Phoenix Chambered Heart's Speed III note already says this
("Ground speed is *linear* in the attribute"); it is restated here because the two
statements sit in different sections and the mob one is the more memorable.

Slowness is registered `MOVEMENT_SPEED`, **-0.15000000596046448**,
`ADD_MULTIPLIED_TOTAL`, scaled by `amplifier + 1`:

| | modifier | speed x | walking | sprinting |
|---|---|---|---|---|
| none | — | 1.00 | 4.3172 b/s | 5.6123 b/s |
| Slowness II *(was)* | -0.30 | 0.70 | 3.0220 | 3.9286 |
| Slowness III *(was)* | -0.45 | 0.55 | 2.3745 | 3.0868 |
| **Slowness IV** *(shipped)* | **-0.60** | **0.40** | **1.7269** | **2.2449** |

Squaring would have predicted **0.16x** at IV. The harness asserts the wrong model
explicitly, with the gap named, so it cannot be reintroduced by analogy later.

**The threshold is 2.7533 b/s, and it is worth crossing TWICE.** That is a creeper's
real chasing speed — `MOVEMENT_SPEED` 0.25, read out of `Creeper.createAttributes`
rather than assumed, and *there* the squared rule does apply (`0.25² / 0.454 × 20`).

| retune | what it took away |
|---|---|
| II → III | **walking** stops outrunning a creeper (3.02 → 2.37, past 2.75) |
| III → **IV** | **sprinting** stops outrunning one too (3.09 → **2.24**, past 2.75) |

This is the part worth remembering when tuning any severity dial: **III's own note said
"sprinting becomes mandatory", which quietly meant the tremor's answer was always the
same single button.** A curse whose counterplay is one keypress the player is probably
already holding is not a tactical event. IV removes that answer without touching the
window — under IV *no* movement speed available to the player outruns a chasing creeper,
so disengaging is off the table and the response has to be terrain, a block, or fighting.

0.40x is nowhere near a clamp; the modifier only reaches -1.0 (immobility) at
amplifier 6. **Ask "which threshold does the next step cross" rather than "is the next
step bigger"** — the second question always answers yes and tells you nothing.

#### 1aa. BLINDNESS HAS A ~20-TICK FADE-OUT AND NO FADE-IN — so "brief" has a floor
`BlindnessFogEnvironment.setupFog`, javap-verified:

```java
float f = instance.isInfiniteDuration() ? 5.0f
        : Mth.lerp(Math.min(1.0f, instance.getDuration() / 20.0f), renderDistance, 5.0f);
fogData.environmentalStart = f * 0.25f;
fogData.environmentalEnd   = f;
fogData.skyEnd = fogData.cloudEnd = f * 0.8f;
```

and `getModifiedDarkness` does the same against `endsWithin(19)`. **The lerp factor is
driven by REMAINING duration**, so blindness snaps to full strength instantly and eases
back out over its final 20 ticks.

> **The consequence: a blindness of 20 ticks or fewer is entirely fade-out.** It starts
> at factor `duration/20 < 1` and decays from there, so it *never reaches full darkness*.
> A 10-tick grant peaks at half strength and reads as a flicker. The shortest grant that
> reaches full strength at all is **21 ticks**.

So "brief" cannot mean a handful of ticks here — below the fade window it stops being
brief and becomes merely **weak**, which is the perceptual-threshold failure this project
has hit four times. **40 ticks ships**: 20 at full darkness, then the 20-tick ease-out.
It is the smallest value that is unambiguously the effect rather than the fade.

**It starts at tick 0, and the end time is the real decision.** Beginning it with the
tremor puts it on the same tick as the opening half-heart, so the blindness *explains*
the hit. Ending it at 40 — the halfway point — leaves **two full seconds of restored
vision before the closing hit at tick 80**, so the second half-heart is one the player
can see coming and position for. Blinding the whole window would make both hits
unavoidable and quietly cost this effect its `counterplay = true`, which the harness
re-asserts alongside the timing. Offsetting the *start* was rejected: blindness arriving
mid-tremor with no triggering event reads as a bug rather than as a tremor.

Amplifier is 0 and could not be otherwise — Blindness is a bare
`MobEffect(HARMFUL, ...)` with no `addAttributeModifier`, already established and
asserted at amplifiers 0-9 under Phoenix Chambered Heart.

#### 1ab. DUST_PILLAR is vanilla's own "the ground was smashed" particle
The particle survey, rather than assuming one exists. Real candidates in this version:
`BLOCK`, `BLOCK_CRUMBLE`, `DUST_PILLAR`, `DUST_PLUME`, `FALLING_DUST`, `ASH`,
`WHITE_ASH`, `GUST` / `GUST_EMITTER_SMALL` / `GUST_EMITTER_LARGE`, `EXPLOSION`,
`EXPLOSION_EMITTER`, `SMOKE` / `LARGE_SMOKE` / `WHITE_SMOKE`, `SCULK_CHARGE_POP`,
`SONIC_BOOM`.

**`DUST_PILLAR` is referenced by exactly one thing in the entire game**:
`ParticleUtils.spawnSmashAttackParticles` — the **mace's smash attack**. So it is not a
particle picked because the name sounded right; it is the effect the game already uses
for an impact shattering the ground. (`BLOCK_CRUMBLE`'s only user is the Creaking, and
the gust family is white swirl, wrong on both colour and read.)

It is a `BlockParticleOption`, and `spawnSmashAttackParticles` calls
`level.getBlockState(pos)` **itself**, so the dust is textured from the real terrain —
grass throws grass, stone stone, sand sand, deepslate deepslate. Same data-driven reuse
as Blight Touched taking a destroyed crop's own break particles, and the reason it reads
as *this ground* shattering rather than a generic grey puff.

**Dispatch is `LevelEvent.PARTICLES_SMASH_ATTACK` (2013), not `sendParticles`.** The
level event is **one small packet** (id, `BlockPos`, int) broadcast to tracking clients,
with the particles generated client-side; `sendParticles` would build and send a
description of the burst instead. Same one-line shape as Blight Touched's
`PARTICLES_DESTROY_BLOCK`.

**Cadence: every 10 ticks — nine bursts across the window**, heavier on the two damage
ticks. One burst at tick 0 would be an impact rather than a tremor and would be over
while the player was still slowed; per-tick would be 80 packets and a fog bank. The
heavier bursts on the damage ticks give the tremor a legible shape — big, small small
small, big — matching what the damage is doing, instead of uniform noise.

#### 1ac. ⚑ A `levelEvent` DATA INT IS AN UNTYPED PER-EVENT ENCODING. Read the client's case AND vanilla's own magnitude.
**Earthquake shipped this and rendered nothing the player could see.** It was reported as
"particles never render", and that report was accurate. **Nothing was broken** — the
dispatch was right, the packet was broadcast, the client handled the event. This is a
sixth failure mode, distinct from the five in CLAUDE.md: not a mixin problem at all, and
not a wrong *mechanic* — a **wrong magnitude in an argument with no type and no units**.

`data` is an `int` whose meaning is defined only by the client's `switch` case for that
id. For 2013 it is very nearly a **literal particle count**.
`ParticleUtils.spawnSmashAttackParticles`, javap-verified, is two loops:

```
for (i = 0; i < data / 3.0f;  i++)   // column at the player's feet, gaussian/2 spread
for (i = 0; i < data / 1.5f;  i++)   // ring at radius 3.5, angle = i RADIANS
```

`data/3 + data/1.5 == data`. So:

| intensity | column | ring (3.5 blocks out) | total |
|---|---|---|---|
| shipped `PARTICLE_COUNT = 2` | 1 | 2 | **3** |
| shipped `..._ON_HIT = 5` | 2 | 4 | **6** |
| **vanilla `MaceItem.knockback`** | 250 | 500 | **750** |

Three particles, of which the ring contributes two — and the ring sits **3.5 blocks
away**, so exactly one particle per burst was ever near the player, for a few ticks,
partly while they were blinded. Not the "below the perceptual threshold" failure mode 3
describes: **nothing**.

**The diagnostic is one grep, and it is the second half that matters.** Reading the
client's case tells you the units; reading **the magnitude vanilla's own caller passes**
tells you the scale, and only the second one would have caught this:

```bash
javap -p -c -cp <jar> net.minecraft.world.item.MaceItem | grep -B4 'levelEvent'
#   sipush 2013 / getOnPos / sipush 750
```

**Shipped: 60 ordinary, 150 on the damage ticks** — 7×60 + 2×150 = **720 particles across
four seconds, against the 750 a single mace smash emits in one frame.** That budget is
the sanity check: a tremor is about one mace smash's worth of dust, spread over its
window. Scaling it against the game rather than against itself is the whole point.

**Cost of the fix: zero bytes.** Intensity is a single int in a packet whose particles
are all generated client-side, so a 30x increase changes nothing on the wire — which is
also why there was never a performance reason for the small number.

**Generalises to:** any `levelEvent`/`gameEvent`/`entityEvent` data int, any
`ClientboundLevelEventPacket` consumer. The value is opaque. Guessing a number because
it "looks like an intensity" is guessing, and the build cannot tell you.

#### 1ad. ⚑ `levelEvent` AND `playSound` TAKE A PLAYER TO **EXCLUDE**. For a self-targeted cue it must be `null`.
**This was NOT Earthquake's bug** — it was the leading hypothesis, and refuting it took
one `javap`. But it is a live trap for *any* future self-targeted visual or audio cue,
it is invisible to the build, invisible to a name-based reference check, and its symptom
is identical to the bug above: **the player the effect is for sees and hears nothing,
while every bystander gets it perfectly.**

Both broadcasts end in the same place:

```
ServerLevel.levelEvent(Entity except, int type, BlockPos pos, int data)
ServerLevel.playSeededSound(Entity except, ...)      ← Level.playSound delegates here
      └── PlayerList.broadcast(Player except, x, y, z, range, dim, packet)
              └── offset 33:  if (player == except) continue;     ← javap-verified
```

The argument exists because vanilla's typical caller is an action the acting client
**already predicted locally** — breaking a block, swinging a weapon — so re-sending it
would double it up. **A mod effect on a server-side schedule has no client prediction
whatsoever**, so the exclusion is never what you want.

Two things that make this easy to get wrong and easy to get right:

- **The 3-arg `levelEvent(int, BlockPos, int)` is safe by construction.** It is a
  `LevelAccessor` *default method* whose entire body is `aconst_null` into the 4-arg
  form. Prefer it; it cannot name a source even by accident.
- **`playSound` has no such safe overload** — every overload's first parameter is the
  nullable excluded entity. Pass `null` explicitly, as `MaceItem` does (`aconst_null`,
  offset 123). Passing the affected player compiles, reads naturally ("play this sound
  *for* the player"), and is exactly backwards.

**Range is not a second trap here.** `SoundEvent.getRange(v)` is `v > 1 ? 16*v : 16`, so
a deliberately quiet cue does **not** shrink the broadcast radius below 16 blocks — and
the affected player is standing at the source.

**Regression test — `Checks.methodPushesExplicitNull`.** `classReferences` cannot see
this: the method name is identical either way, and so is the descriptor. The new helper
parses the constant pool, extracts the named method's `Code` attribute, and **decodes
instructions linearly** to find an `aconst_null` immediately followed by an `aload`.
Decoding is the part that makes it real — `aconst_null` is opcode `0x01`, a byte that
occurs constantly inside other instructions' operands, so a raw byte scan would pass on
almost any method. It proves the method pushes an explicit null before a reference
argument; keep such broadcast helpers small enough that there is only one candidate call.

**Cost, stated because "could this compound" is fair of anything emitting per tick:**
at the *shortest* interval that is **0.2 packets/second per holder** (9 bursts per 45 s),
plus one block-state read per burst. Every burst is keyed to one player's own ground
position and dispatched immediately — there is no shared or global structure — so N
holders cost exactly N times a very small number. (Singleplayer-scoped project, so N is
1 in practice.)

Sited with **`getBlockPosBelowThatAffectsMyMovement()`**, vanilla's own "which block am I
standing on" — the one that already answers it for step sounds and soul-sand speed —
rather than `blockPosition().below()`, which is wrong on slabs, stairs and fences. Air
below means no ground to shatter (flying, swimming, mid-jump over a gap) and the burst is
**skipped**: a packet that renders nothing is the same silent no-op as a log line that
does not say why.

**Granted once, not refreshed.** The blindness is applied at `beginTremor` and never
re-applied — its *remaining* duration is what drives the client fog lerp, so refreshing
it every tick would pin the remaining duration at 40 and delete the ease-out entirely.
That is a general rule for any effect whose client rendering reads `getDuration()`.

#### 1ae. The sound: `MACE_SMASH_GROUND` / `_HEAVY` — vanilla's own partner for event 2013
Sound was not part of the original build (only particles were asked for) and was added
alongside the particle fix. Surveying all **1815** constants on `SoundEvents`, the real
candidates for a ground impact are: `DECORATED_POT_SHATTER`, `GOAT_RAM_IMPACT`,
`GOAT_SCREAMING_RAM_IMPACT`, `LIGHTNING_BOLT_IMPACT`, `WARDEN_ATTACK_IMPACT`,
`MACE_SMASH_AIR`, `MACE_SMASH_GROUND`, `MACE_SMASH_GROUND_HEAVY`.

**The mace pair wins for the same reason `DUST_PILLAR` did — it is not a name match, it
is what vanilla already plays alongside this exact event.** `MaceItem.knockback`'s caller
picks between `MACE_SMASH_GROUND` and `MACE_SMASH_GROUND_HEAVY` (on `fallDistance > 5.0`,
offsets 110/116) and fires the 2013 particle event on the same path. So the audio and the
visual here are vanilla's own matched pair rather than two things chosen separately. It
also hands the light/heavy split the cadence already needed, for free.

**Both cues come from one call site**, keyed on `isParticleTick`/`isDamageTick`, so there
is exactly one notion of "this is a big tick" and the two can never drift into different
cadences — an audio desync would read as a bug of a completely different kind.

`SoundSource.BLOCKS`: this is the ground breaking and **there is no attacker**, so the
mace's `entity.getSoundSource()` has no meaning here; BLOCKS also puts the cue on the
slider someone would actually go looking for. Volume **0.6 / 1.0** (this plays nine times
in four seconds where the mace plays once) and pitch **0.6** for both — below 1.0 the
sample plays slower and deeper, which is what turns a weapon impact into a rumble, and
0.6 sits above the client mixer's 0.5 clamp with margin rather than on the floor where a
later nudge downward would silently do nothing.

---

### Earthquake becomes unavoidable — paralysis, full blindness, and the tier move
Third retune of this effect. Slowness IV is **gone**, replaced by a real movement lock;
blindness went from half the window to all of it; and the effect moved to **entropy
40-60 with `counterplay = false`**, the same resolution Unstable reached. Findings
1af-1ai. **1af is the most reusable — it is a whole class of effect this project could
not previously build.**

#### 1af. ⚑ NO VALUE OF AN ATTRIBUTE CAN IMMOBILISE A PLAYER. Use `isImmobile()`.
The obvious reading is that Slowness has a floor and the floor is what stops you.
**That is false, and believing it sends you looking for a bigger number.**

**The attribute really does reach zero.** `Attributes`' `<clinit>` registers
`movement_speed` as `RangedAttribute(..., 0.7, 0.0, 1024.0)` — the minimum is a literal
`dconst_0` — and Slowness at amplifier 6 gets there: `-0.15000000596046448 × 7 = -1.05`,
and `ADD_MULTIPLIED_TOTAL` is `value *= 1 + amount`, i.e. `value × -0.05`, which
`sanitizeValue` clamps to `0.0`.

**A player at zero `MOVEMENT_SPEED` is still mobile**, by three routes that read no
attribute at all — every one of them already javap-verified here for Slippery Grip:

| # | site | reads the attribute? |
|---|---|---|
| 1 | `getFrictionInfluencedSpeed` = `onGround() ? getSpeed()*(0.216/f³) : getFlyingSpeed()` | **airborne branch: NO** |
| 2 | `Player.getFlyingSpeed` = `isSprinting() ? 0.025999999f : 0.02f` | **NO** — hardcoded |
| 3 | `jumpFromGround`'s sprint branch: flat `+0.2` blocks/tick forward | **NO** |

plus `JUMP_STRENGTH` is a separate attribute, so vertical jumping is untouched at any
level. **Slowness 255 leaves a player who can jump freely and bunny-hop away.** The
ceiling is structural, not numeric.

**What works is `Player.isImmobile()` — vanilla's own movement lock**, the one sleeping
uses. In `LivingEntity.aiStep`, javap-verified by offset:

```
218:  applyInput()              // writes xxa / zza / jumping from the input source
222:  if (isImmobile()) {
230:      this.jumping = false;
235:      this.xxa = 0.0f;      // strafe input
240:      this.zza = 0.0f;      // forward input
      }
460:  jumpFromGround()          // gated on this.jumping
516:  new Vec3(xxa, yya, zza) -> travel()
```

**It zeroes three fields and nothing else**, and the ordering is what makes it usable —
after the input is read, before both consumers. **It closes all three leaks at once**:
a zero input vector means `moveRelative` accelerates by nothing, so the airborne
`getFlyingSpeed` branch has nothing to scale, and `jumping = false` means the `+0.2`
impulse is never reached.

**It is a MOVEMENT-only lock by construction, not by care.** Attack, mine and interact
run off `Minecraft.handleKeybinds` / `MultiPlayerGameMode` and the attack/use packets —
a path `aiStep`'s movement block never touches. That is why sleeping leaves them
working, and the harness asserts each of the three permitted actions individually.

**Target chain checked: `Player.isImmobile()` is the outermost override.**
`LivingEntity` → `Avatar` → `Player`, and neither `ServerPlayer` nor `LocalPlayer`
overrides it. No subclass trap.

#### 1ag. ⚑ A PLAYER MOVEMENT LOCK MUST LIVE ON THE CLIENT — and vanilla's own says so
`isImmobile`'s three fields only mean anything on the side that **simulates** the
movement, and for a player that is the client: **`ServerPlayer` never writes `jumping`,
`xxa` or `zza` at all** (zero `putfield`s), because positions arrive as movement packets.
A server-only lock applies cleanly, changes nothing, and is CLAUDE.md failure mode 1 all
over again.

**Vanilla confirms the shape rather than contradicting it.**
`ServerGamePacketListenerImpl.handleMovePlayer`, offsets 333-378:

```java
if (this.player.isSleeping()) {
    if (distSqr > 1.0) this.teleport(player.getX(), player.getY(), player.getZ(), yRot, xRot);
    return;
}
```

a **deliberately generous** server-side backstop — a full block of slop — which works
only because the client-side input lock already stopped the player trying. So the shipped
design is two side-scoped mixins (`PlayerImmobileMixin` on `ServerLevel`,
`ClientImmobileMixin` on `LocalPlayer`) plus `TremorLockPayload`.

**The payload carries a DURATION, not a flag, and that is a failure-mode decision.** Two
packets (`locked=true` / `locked=false`) would paralyse the player permanently if the
second were lost. A duration expires by itself: the worst a lost packet can do is fail to
start a lock, costing one tremor. Counted down in `ClientRunState`, cleared by `reset()`
on disconnect, and ticked **before** the screen guard in `END_CLIENT_TICK` — pausing it
while a GUI is open would leave the player rooted for as long as they had the inventory
up.

Splitting the gate across two mixins is safe here in a way Slippery Grip's pair were
not: **both halves only ever answer `true` and neither removes anything**, so no
ordering question exists. The scoping is discipline, not a fix.

#### 1ah. ⚑ "BLIND FOR THE WHOLE WINDOW" IS NOT THE WINDOW'S LENGTH — overshoot by the fade
The brief asked for blindness across the full 80-tick tremor. **Granting 80 does not
deliver it, and the failure lands exactly on the hit the change exists to cover.**

Two compounding off-by-somes, and the second is the interesting one:

1. **`TREMOR_TICKS` is the index of the last tick, not a count.** `isFinished` is
   `elapsed >= TREMOR_TICKS` and the tracker drops the tremor *on* that tick, so a
   tremor occupies **81** ticks (0…80) with a hit on the first and last. A
   `MobEffectInstance` of duration 80 is live for 0-79 and has already expired at the
   closing hit. Hence `TREMOR_SPAN_TICKS = TREMOR_TICKS + 1`, and every duration in the
   effect is measured from it.
2. **The blindness fade is driven by REMAINING duration**, so a grant of `D` is at *full
   darkness* only while `D - elapsed >= 20`.

| grant | full darkness for | still live until | second hit (elapsed 80) blind? |
|---|---|---|---|
| 80 | elapsed 0-60 | 79 | **NO — expired entirely** |
| 81 | elapsed 0-61 | 80 | **NO — fully faded out** |
| **101** | **elapsed 0-81** | 100 | **YES, at full strength** |

So the literal reading restores vision precisely in time for the closing half-heart —
i.e. it reinstates the two-second reaction window the change exists to delete, just moved
later. **`TREMOR_SPAN_TICKS + BLINDNESS_FADE_TICKS` is the smallest grant that means what
was asked.** The fade constant now carries both of its roles explicitly: it is the floor
below which a blindness is *entirely* fade, **and** the amount by which any grant must
overshoot a window it must cover at full strength.

`isBlinded` (grant live) and `isFullyBlinded` (at full darkness) are deliberately
separate predicates — they disagree for exactly the final 20 ticks, and the whole point
of the 101 is that both hits fall inside the *second* one.

**Generalises to any effect whose client rendering reads `getDuration()`.** Ask what the
*rendered* quantity does over the grant, not just when the grant ends.

#### 1ai. The tier move: the same resolution as Unstable, reached independently
Earthquake went **25-50 / `counterplay = true` → 40-60 / `counterplay = false`.**

The old 40-tick blindness javadoc contained its own obituary: *"blinding through the
whole window would make both hits unavoidable and quietly cost this effect its
`counterplay = true`."* That is exactly what shipped, so **the flag moved with the
blindness rather than being left behind** — which is the failure this project has hit
three times (1k, 1q, 1s: a green harness asserting a stale specification).

CLAUDE.md Part 2 forbids a `counterplay = false` effect below entropy 40, so the range
had to move. **40-60 is Unstable's window, and Glass Cannon Pact's shape.** The harness
check that used to assert `falseCount == 1` now asserts `== 2` **and** that *every*
`counterplay = false` effect sits at 40-60 specifically — the point was never "only one
may exist", it was that Unstable had no precedent to appeal to. Earthquake does.

**The window itself has survived all four retunes** (Slowness II → III → IV →
paralysis), and so have the tick-0/tick-80 hits. That is the pattern worth copying:
raise severity *inside* the window and leave the window alone. Each retune's own ceiling
argument is what stopped the duration drifting up alongside the strength — which is how
a four-second annoyance becomes a ten-second punishment one step at a time.

Mining Fatigue I rides along for the same span. Worth one note: **unlike Blindness, its
amplifier is genuinely read** — vanilla registers an `ADD_MULTIPLIED_TOTAL` template on
`BLOCK_BREAK_SPEED` — so amplifier 0 is a real level choice here, where for Blindness it
is meaningless. The same literal `0` means two different things in one effect.

---

#### Harness note: an inlined `static final int` cannot be asserted by name
The first draft asserted `classReferences(EarthquakeService, "PARTICLES_SMASH_ATTACK")`
and failed. `LevelEvent.PARTICLES_SMASH_ATTACK` is a `static final int`, so **javac
inlines it at the call site and no reference to the name survives in the constant
pool** — the same inlining trap `Checks.hasConstant` exists for on the mod's own side,
reached from the vanilla direction. What is checkable is the *dispatch method*
(`levelEvent`, a UTF8 method entry) plus the vanilla constant's value read by reflection.

---

### Beast Wrath — passive animals attack the holder (BAD / COMBAT, 25-50)
Registry is now **59 effects**. Findings 1aj-1am. **1aj is the durable one: it is the
first effect in the project that had to ADD behaviour to a mob rather than veto it, and
the two are structurally different problems.**

#### 1aj. SUPPRESSING A GOAL AND ADDING ONE ARE NOT THE SAME SHAPE — Beast Whisperer does NOT transfer
Beast Whisperer was the obvious precedent and the brief asked explicitly whether it
carries over. **It does not**, and the reason is worth stating because "scope it to one
player with a gate on the resolved target" reads like it should be reusable.

Beast Whisperer works by **vetoing a goal that already exists and has already resolved a
target**. `PanicGoal.shouldPanic` and `AvoidEntityGoal.canUse` both run on a cow every
tick anyway, and both hand you the entity they are reacting to — so a one-line gate on
that entity is the whole implementation, with no species list and nothing added to the
mob.

**Aggression has no goal to veto.** A cow's `targetSelector` is *empty* and its
`goalSelector` holds Float/Panic/Breed/Tempt/FollowParent/Stroll/LookAt/RandomLook. There
is no attack goal and no target goal to intercept.

> **Suppression is subtractive and needs only a predicate. Addition needs the goals to
> exist first, an attribute they can read, and a decision about where in the entity's
> lifecycle to install them — three problems the veto shape never has.**

What *did* carry over is the **discipline, not the mechanism**: the gate is still on a
resolved target rather than on the goal's existence, so the effect is still scoped to one
player and still needs no per-species code.

**The goals are NOT typed narrowly the way `TamableAnimal`'s owner goals are** — that was
the brief's flagged risk (finding: `FollowOwnerGoal`/`OwnerHurtByTargetGoal` take
`TamableAnimal`, which is what split the companion cluster into "free" and "build it").
Here both take the broad types:

```
MeleeAttackGoal(PathfinderMob, double, boolean)
NearestAttackableTargetGoal(Mob, Class<T>, int, boolean, boolean, TargetingConditions.Selector)
```

Every animal is a `PathfinderMob` (`Cow -> AbstractCow -> Animal -> AgeableMob ->
PathfinderMob -> Mob`), so both construct for a cow exactly as for a zombie, and
**nothing in either class consults hostility**. Vanilla's own killer bunny is the
precedent: an ordinary `Animal` carrying stock attack goals.

#### 1ak. A MISSING ATTRIBUTE IS AN ABSENCE, NOT A ZERO — and reading it THROWS
The single finding that shaped the implementation, and the one that would have shipped as
a server crash rather than as a quiet no-op.

**`ATTACK_DAMAGE` is absent from every supplier in a passive animal's chain**, verified
against the shipped classes rather than assumed: `LivingEntity.createLivingAttributes()`
holds 21 attributes and `ATTACK_KNOCKBACK` is among them while `ATTACK_DAMAGE` is not;
`Mob.createMobAttributes()` adds only `FOLLOW_RANGE`; `Animal.createAnimalAttributes()`
adds only `TEMPT_RANGE`. Two hard consequences:

| call | result |
|---|---|
| `cow.getAttribute(ATTACK_DAMAGE)` | **null** — `AttributeMap.getInstance` is `computeIfAbsent(holder, supplier::createInstance)` and `AttributeSupplier.createInstance` returns null for an attribute it does not hold |
| `cow.getAttributeValue(ATTACK_DAMAGE)` | **throws `IllegalArgumentException`** — `AttributeMap.getValue` falls through to `AttributeSupplier.getValue` to the private `getAttributeInstance`, which throws on a miss rather than returning the default |

**So the project's universal `addOrUpdateTransientModifier` route is simply
unavailable** — there is no instance to attach a modifier to. And `Mob.doHurtTarget`
reads `ATTACK_DAMAGE` on its *first* instruction, so **an armed cow without the attribute
takes the server tick down on its first landed hit.** Granting it is not tuning; without
it the effect is a crash.

The value therefore has to come from the **supplier**, which is built once per
`EntityType` at bootstrap and is immutable afterwards — hence `AnimalAttackDamageMixin`
on `Animal.createAnimalAttributes()` (RETURN). Three properties make that one injection
sufficient and safe:

- **One method covers every species with no list.** Cow (via `AbstractCow`), Pig,
  Chicken, Sheep and Rabbit were each checked in bytecode and all five open
  `createAttributes` with `invokestatic Animal.createAnimalAttributes`. Same discovery as
  `AvoidEntityGoal` being one parameterised class; anything added later inherits it free.
  (Mapping note: the species moved into per-animal subpackages —
  `animal.cow.Cow`, `animal.pig.Pig`, `animal.chicken.Chicken`, `animal.sheep.Sheep`,
  `animal.rabbit.Rabbit`. `javap` on the old flat `animal.Pig` fails as "class not
  found", which reads like a wrong name rather than a wrong package.)
- **It cannot corrupt an animal that already has attack damage.**
  `AttributeSupplier.Builder.build()` finishes with Guava's **`buildKeepingLast()`**, so
  duplicate keys are legal and the *last* put wins. Ours lands at the bottom of the chain
  and a wolf's (4.0) or rabbit's (3.0) own later `add` overwrites it. Both asserted
  against the real suppliers.
- **An always-on attribute is not an always-on effect.** It is inert unless something
  attacks with it. This is vanilla's own pattern: every rabbit alive carries
  `ATTACK_DAMAGE` 3.0 and only the killer bunny has a goal that reads it.

#### 1al. The install point is the CONSTRUCTOR, because `registerGoals` is failure mode 1
`Mob.registerGoals` is the obvious target and it is CLAUDE.md's first failure mode.
**`Animal`, `AgeableMob` and `PathfinderMob` each declare NO `registerGoals`** (`javap |
grep -c` returns 0 for all three) — Cow, Pig, Chicken, Sheep and Rabbit override `Mob`'s
empty base *directly*, and an override of an empty base has no reason to call `super`. A
mixin there would apply cleanly and never run for a single animal.

`Mob`'s constructor cannot be overridden, has exactly one descriptor
(`(EntityType<? extends Mob>, Level)`), and javap-verified calls `registerGoals()` at
**offset 146** behind an `instanceof ServerLevel` at 139, immediately before its **only**
`return` at 149. So `@Inject(method = "<init>", at = @At("TAIL"))` binds that single
return and runs **after the mob's own goals are registered** — which is what makes the
eligibility test possible. (The `ServerLevel` check is repeated in the handler because
TAIL fires either way.)

**Eligibility is a definition, not a heuristic: `Animal` with an EMPTY `targetSelector`.**
An entity with no target-selection goal has no way to acquire a target and therefore no
way to attack anything — which is exactly what "normally passive" names. Wolves, polar
bears and llamas carry a `HurtByTargetGoal` and are excluded **without being named**.

**Goal priority is where the effect actually negotiates with vanilla**, and the numbers
are read off the species rather than chosen:

| priority | goal | consequence |
|---|---|---|
| 0 | `FloatGoal` | outranks the attack — none of them drown while angry |
| 1 | `PanicGoal` | outranks it — a burning cow still runs for water |
| **2** | **our `MeleeAttackGoal`** | |
| 3 | `TemptGoal` | loses — **holding wheat does not pacify a hostile animal** |
| 4 | `FollowParentGoal`, and **`Rabbit`'s `RabbitAvoidEntityGoal(Player.class)`** | loses |

**Rabbit is the one species with an existing goal actively opposing the effect** — it
avoids players at priority 4, javap-verified, and both goals need the MOVE flag, so the
priority-2 attack goal preempts it and the rabbit attacks instead of fleeing. Worth
knowing because it is the only species where the outcome is decided by the priority
number rather than by an empty slot.

**Nothing is added or removed when the effect is picked or lost.** The goals go on every
eligible animal unconditionally and are **inert without a holder**: the selector chooses
nothing, and `MeleeAttackGoal.canUse()` returns false on its `getTarget() == null`
branch. That is deliberate — installing in `apply()` would have meant finding every
loaded animal, handling ones that spawn or load later, and removing them again, i.e. **the
entity-state idempotency trap of 1h** in a form with no `isFreshPick()` escape, because
the state is on entities the player has never met.

#### 1am. Damage 2.0, and a SWARM DOES NOT MULTIPLY — the i-frame ceiling sizes the number
Vanilla anchors, read from the real suppliers: silverfish 1.0, spider 2.0, killer bunny
3.0, zombie 3.0. **2.0 ships — one full heart, exactly a spider.**

The reasoning that is not just "between the anchors":

- A full heart clears the **perceptual-threshold bar** (failure mode 3 — Magnetic Boots
  shipped a real change nobody could feel). Half a heart from a chicken reads as a bug.
- Strictly below zombie/killer-bunny 3.0, so one cow is measurably less dangerous than
  the weakest real hostile — which is what the brief asked for.
- **`LivingEntity.INVULNERABLE_DURATION` is 20 ticks, so eight cows do NOT deal 16.0** —
  a same-window hit only applies the amount *above* the last one. A herd delivers roughly
  **2.0 per second between them**, so the per-hit number carries the entire difficulty of
  the effect and sizing it as though a swarm stacked would have produced something far
  too small to notice alone. **This is the same i-frame rule that put a floor under
  Earthquake's two hits (1w), reached from the opposite direction: there it set a minimum
  SEPARATION, here it sets a minimum MAGNITUDE.**

`SPEED_MODIFIER` 1.2 puts a cow's pursuit at `0.2 × 1.2 = 0.24`, a shade over a zombie's
0.23 — catches a walking player, never a sprinting one. With `mustSee = true` on the
target goal, a wall or a closed door ends the pursuit outright, which is what makes
`counterplay = true` honest at a 25-50 window.

**Farming and breeding are untouched, and that was checked rather than assumed:** neither
`Cow`, `AbstractCow` nor `Animal` contains a **single reference to `getTarget`** anywhere
in the class. Hostility lives entirely in goal selection and interaction lives entirely in
the use path; the two never meet, so **a cow chasing you can still be milked and still be
fed into love mode, mid-pursuit.** Breeding completes normally — it needs the animal fed
and in range, which is exactly where an attacking animal already is.

**Scoping is in target SELECTION, not a post-hoc check.**
`NearestAttackableTargetGoal`'s `TargetingConditions.Selector` is
`(LivingEntity, ServerLevel) -> boolean`, evaluated per candidate, and
`EffectHooks.attractsAnimalAggression` returns true only for a `Player` holding the
effect. A second player in the world is **never selected in the first place**. The
selector deliberately does **not** re-check creative/spectator: `TargetingConditions.test`
already calls `canBeSeenAsEnemy()` (`!isInvulnerable() && canBeSeenByAnyone()`), which
excludes spectators and creative players — restating it would be a second copy of a rule
vanilla enforces, and 1s is the record of what happens when `isInvulnerable` is treated as
a damage decision rather than as the targetability declaration it is.

**Interaction with Beast Whisperer, stated because both are holdable at once** (COMPANION
vs COMBAT, so anti-stacking never separates them): the Whisperer suppresses `PanicGoal`
and `AvoidEntityGoal` for its holder while Beast Wrath adds attack goals, so a run holding
both faces animals that neither flee nor panic and do attack. Coherent rather than
contradictory — the two effects act on different goals and neither reads the other.

---

### Beast Wrath, the aquatic and tameable expansion — findings 1an-1aq
Eligibility widened from "Animal with an empty targetSelector" to fish and to wild
tameables. **No effect other than Beast Wrath was touched, and the damage number, goal
priorities, entropy window and counterplay flag are all unchanged** — the expansion added
species, not a retune.

#### 1an. ⚑ FISH ARE NOT `Animal`. The land build's attribute injection cannot reach one.
The assumption that has to be checked before anything else, and it is false. The real
chains, javap-verified:

| mob | chain |
|---|---|
| Cod / Salmon / TropicalFish | `AbstractSchoolingFish -> AbstractFish -> WaterAnimal -> PathfinderMob -> Mob` |
| Pufferfish, Tadpole | `AbstractFish -> WaterAnimal -> PathfinderMob -> Mob` |
| **Squid / GlowSquid / Dolphin** | **`AgeableWaterCreature -> AgeableMob -> PathfinderMob -> Mob`** |
| Turtle / Frog / Axolotl | `Animal -> AgeableMob -> PathfinderMob` — ordinary land-animal shape |

**`Animal` appears nowhere in a fish's chain.** So `Animal.createAnimalAttributes` is never
called for a cod and the shipped `AnimalAttackDamageMixin` cannot reach it — the crash-on-
first-hit of 1ak is live again, through a hierarchy the original injection does not touch.
`AbstractFish.createAttributes()` is `Mob.createMobAttributes()` plus `MAX_HEALTH` and
**no `ATTACK_DAMAGE`**, and Cod/Salmon/Pufferfish/TropicalFish declare no
`createAttributes` of their own, so one second injection covers the whole family.

**Two things that go the other way and would be got wrong by deducing from the hierarchy:**

- **`Tadpole` extends `AbstractFish` but its own `createAttributes` calls
  `Animal.createAnimalAttributes`** — so it was already covered by the *land* mixin,
  through a superclass it does not extend.
- **Everything above is a `PathfinderMob`**, squid included. So the stock
  `MeleeAttackGoal(PathfinderMob, ...)` and `NearestAttackableTargetGoal` construct for
  every one of them, and the `(PathfinderMob)` cast needed no change. **The goals were
  never the obstacle** — which is worth stating because the brief reasonably expected them
  to be.

#### 1ao. ⚑ THE AQUATIC MELEE PRECEDENT IS **DOLPHIN**, NOT GUARDIAN — and Squid cannot be driven at all
Guardian is the obvious reference and it is the **wrong** one. `Guardian.registerGoals`
registers `Guardian$GuardianAttackGoal` — a custom laser goal — and no `MeleeAttackGoal`.
Copying it would have meant reimplementing a ranged attack for a cod.

**`Dolphin.registerGoals` registers a stock `MeleeAttackGoal`**, alongside
`SmoothSwimmingMoveControl`, `SmoothSwimmingLookControl` and `WaterBoundPathNavigation`.
That is vanilla's own proof that the ordinary goal works for a swimmer, and it is why the
land build's construction transferred unchanged rather than needing an aquatic variant.

Fish are driven the same way, verified in `AbstractFish$FishMoveControl.tick`: it reads
`operation == MOVE_TO` and `!getNavigation().isDone()`, sets speed from
`speedModifier * MOVEMENT_SPEED`, and steers toward `wantedX/Y/Z`. **A navigation-issued
path really does move a fish**, so `MeleeAttackGoal` works on one.

**`Squid` and `GlowSquid` are the one category that had to be reported rather than
shipped**, and the reason is structural:

```java
// Squid.travel(Vec3) -- the ENTIRE method
move(MoverType.SELF, getDeltaMovement());
```

It **discards its argument**. No `moveRelative`, no attribute read, no navigation
influence. Squid propulsion is entirely its own `movementVector`, written by
`SquidRandomMovementGoal` in `aiStep`; it overrides no `createNavigation` (so it holds a
land `GroundPathNavigation` it never uses) and installs no swimming `MoveControl`. **A
`MeleeAttackGoal` on a squid would acquire the target, face it, and never move** — a goal
that applies cleanly and does nothing, i.e. failure mode 1 with no fix short of writing a
bespoke squid propulsion goal. Excluded and reported.

**The exclusion is by TYPE, with no blocklist**: squid, glow squid and dolphin are all
`AgeableWaterCreature`, which is neither `Animal` nor `AbstractFish`, so the eligibility
test drops them for free. That coincidence is load-bearing, so the harness asserts it
directly — a future reparent of `Squid` would otherwise silently include it. (Dolphin is
independently excluded anyway: it carries a `HurtByTargetGoal`, so it already knows how to
fight.)

#### 1ap. ⚑ OWNERSHIP MUST BE A UUID COMPARE, AND MUST BE LIVE — `getOwner()` is the trap
This project gives the player a permanently tamed wolf pack through Loyal Pack, so
"wild wolves attack you" and "your own pack never does" have to hold simultaneously.

**The API is not what the tutorials use.** `TamableAnimal` declares **no `getOwner()` and
no `isOwnedBy()`** in this version. What it has is `isTame()`, `setTame`, `setOwner`,
`getOwnerReference()`, `tame(Player)`. `getOwner()` exists only as a **default method on
`OwnableEntity`**, and it *resolves the entity through the level*.

> **Resolving the owner is the loaded-only trap of the companion post-mortem, wearing a
> different name.** An owner who is offline, in another dimension, or simply in an
> unloaded chunk resolves to `null`, the wolf reads as unowned, and **the player's own
> pack turns on them precisely when they are far from it** — the worst possible time and
> a bug that would never reproduce standing next to the pack.

The right call is **`EntityReference.matches`**, javap-verified as the whole method:

```java
public boolean matches(StoredEntityType other) {
    return getUUID().equals(other.getUUID());   // no level, no lookup, no chunk
}
```

A pure UUID compare, so it cannot fail for an unloaded owner. `isTame()` is checked first
because an untamed animal can still carry a stale owner reference. **Only the affected
player's own animals are excluded** — one tamed by somebody else stays eligible, which is
the reading consistent with every other effect being scoped to one player.

**It must be evaluated live, not at construction.** Taming happens long after the mob is
built, so a construction-time eligibility test would freeze the answer at "wild" forever
and a wolf tamed afterwards would keep attacking. The check therefore rides in the
`TargetingConditions.Selector`, which runs per candidate on every scan.

**And selection alone is not enough**, which is the sharp half.
`TargetGoal.canContinueToUse` was read in bytecode: it checks the target's existence,
`Mob.canAttack`, team, follow distance and line of sight, and **never re-tests the
`Selector`**. Selection is a one-time gate; retention is a different rule set. So a wild
wolf that has already acquired the player, then gets tamed, **keeps attacking its new
owner** until it happens to lose sight. `WrathTargetGoal` overrides `canContinueToUse` to
re-ask the *identical* predicate — not a restatement of it, so selection and retention
cannot drift apart (the 1k/1q/1s failure).

`TamableAnimal.tame(Player)` does **not** call `setTarget(null)`, checked rather than
hoped — so vanilla does not close this for us.

#### 1aq. Eligibility is TWO questions, and conflating them is what excluded the tameables
The original rule — `Animal` with an **empty `targetSelector`** — was a good definition of
"passive" and a bad definition of "in scope". It answers two things at once:

| question | the rule that answers it now |
|---|---|
| should this mob turn on the holder? | `Animal` **or** `AbstractFish` |
| does it need to be *taught* to fight? | `targetSelector` is empty |

A wolf answers **yes** to the first and **no** to the second, and the old rule had no way
to express that. Splitting them is the entire expansion:

- **Wolf and Cat** carry their own `MeleeAttackGoal` (2 attack-goal references each in
  `registerGoals`), so they receive **only** the target goal. Adding a second melee goal at
  a priority of our choosing would quietly retune how a *wild* wolf chases a skeleton — a
  change to an animal that has nothing to do with this effect.
- **Parrot has no attack goal at all** and gets one. Note Parrot's `targetSelector` is
  **already empty**, so it was silently eligible under the *shipped* land build — including
  a tamed parrot on the player's own shoulder. The ownership gate fixes that as a side
  effect, and it is worth recording as a latent bug the expansion closed rather than one it
  introduced.
- Panda, Bee and Fox have non-empty target selectors and are not tameable, so they stay
  excluded — unchanged, and the "already knows how to fight" reasoning still holds for
  them.

**Species already in scope under the land build but never enumerated:** Turtle, Frog,
Axolotl, Goat, Armadillo, Sniffer, Camel and Parrot all have empty target selectors and
were always eligible. The original session's "five species" was the set *verified*, not
the set reached.

#### Damage: 2.0 stays uniform, and the tameables keep their VANILLA numbers
The expansion adds exactly one new number to decide — fish — because Wolf (4.0), Cat (3.0)
and Parrot (3.0) already define `ATTACK_DAMAGE` and `buildKeepingLast()` leaves theirs
alone. **A wild wolf under this curse bites like a wolf**, which is both the more
interesting outcome and the one that needs no justification.

**Fish ship at the same 2.0**, and the argument is the i-frame ceiling of 1am read in an
aquatic setting. Because `INVULNERABLE_DURATION` caps a swarm at roughly one mob's damage
per second however many there are, **the per-hit number is the entire DPS** — so halving it
for fish would not make a school of cod "feel lighter than a cow", it would halve the whole
effect underwater. And underwater is where the player is *already* worst off: managing air,
slowed, with weakened melee and no sweep. A reduced fish bite would make **water the safe
place to be under a curse whose whole premise is that nature has turned on you**, which
inverts it.

The counterplay is correspondingly stronger and does the balancing instead: a fish cannot
leave the water, so **surfacing or stepping onto land ends the pursuit completely** — a
harder stop than anything the land species offer, where a cow will follow you across a
continent.

**Flagged, not resolved: Pufferfish stacks two mechanics.** It already damages and poisons
on contact through its own puffing behaviour, and it now also gets an attack goal. Nothing
breaks and no crash is possible, but it is the one species whose felt danger is meaningfully
above the 2.0 the number implies. Worth watching in play before deciding whether it needs
its own value.

---

### Reverse Midas and Grave Robber — findings 1ar-1ay
Registry is now **61 effects (31 GOOD / 30 BAD)**. Two Tier 2 effects in different
categories (UTILITY / COMBAT), so a run may hold both.

#### 1ar. ⚑ THERE IS NO BLOCK-PLACE EVENT, AND `getPlacementState` IS FAILURE MODE 1
Fabric API's block surface is `UseBlockCallback` and `BlockEvents.USE_ITEM_ON` /
`USE_WITHOUT_ITEM` — all of which fire *before* the item acts and can only **cancel**,
never rewrite what gets placed. Confirmed by scanning every `*Events`/`*Callback` class in
the shipped Fabric API jars. So any "change what is placed" effect is mixin-only.

**The obvious target is `BlockItem.getPlacementState`, and it is wrong.** Two vanilla
subclasses override it — `GameMasterBlockItem` and **`StandingAndWallBlockItem`** — and the
latter's override contains **zero** `invokespecial` back to super. That class is torches,
signs, banners and every wall-mountable block, so an injection there builds green, applies
cleanly, and **silently exempts a large and very visible slice of the game**. It would have
read as "the effect works, except sometimes".

**The right target is the call site inside `place`.** javap-verified:

| fact | why it matters |
|---|---|
| `BlockItem.place(BlockPlaceContext)` is overridden by **nobody** | no subclass trap at the outer level |
| it has exactly **one** overload | `method = "place"` is unambiguous |
| it calls `placeBlock` exactly **once**, at offset 63 | `@ModifyArg` needs a single call site |
| the state passed there is whatever `getPlacementState` returned | **including a subclass's override**, so this catches what the other target misses |

So `@ModifyArg(index = 1)` on that call catches every placement regardless of which
subclass computed the state — the same "modify the argument at the one call site" shape as
Behemoth Gauntlets.

#### 1as. ⚑ BEFORE BEATS AFTER, AND THE REASON IS THE THING YOU WOULD OTHERWISE DESTROY
The timing question answers itself once the downstream sequence is read. `place` continues,
after `placeBlock`:

```
101: level.getBlockState(pos)                    -> local 8, the world state
109: worldState.is(placementState.getBlock())    -> branch
118:   updateBlockStateFromTag
132:   updateCustomBlockEntityTag                -> writes the item's stored NBT into the block entity
       updateBlockEntityComponents
       setPlacedBy
197: local8.getSoundType() ... playSound         <- the WORLD state
248: GameEvent.BLOCK_PLACE with local 8          <- the WORLD state
256: stack.consume(1, player)
```

**Swapping AFTER placement means the real block genuinely exists for an instant**: a chest
block entity is created, the item's stored data is copied into it, `setPlacedBy` runs — and
only then is all of it deleted. Every one of those steps is work whose sole product is
something to destroy, and the destruction is the part that can go wrong.

**Replacing the state BEFORE `setBlock` means the block entity is never created at all**, so
there is nothing in the world to lose. Three things then fall out for free and were verified
rather than hoped:

- The offset-109 branch compares **gold against gold** (the placement state is now gold), so
  it is *taken* — and every call inside it no-ops anyway, because
  `updateCustomBlockEntityTag` returns at its own `getBlockEntity(pos) == null` check
  (offset 35) and `Blocks.GOLD_BLOCK` does not override `setPlacedBy`. Nothing throws and
  nothing is half-applied.
- **The placement sound and the `BLOCK_PLACE` game event both read the re-read world state**,
  so a gold block sounds like a gold block with no code of ours.
- Gold has no support requirement, so a placement validated for a torch can never fail to
  survive as gold.

**Known cosmetic gap, and it is vanilla behaving normally.** The gating is server-side, so
the placing client predicts the *real* block and the server's update corrects it within a
tick — the Slashed Pockets desync, resolved the same way. The placer also hears their
predicted **original** block's sound, because vanilla's own `playSound` call in `place`
passes the player as the entity to **exclude** (1ad). Bystanders hear gold.

#### 1at. ⚑ A CHEST ITEM CARRIES NO CONTENTS — the NBT risk is SHULKER BOXES, and only those
The brief asked whether converting a placed chest destroys its contents. **It cannot, and
the reason corrects the question:** a chest's inventory only ever exists in the world. The
item carries nothing, and under this effect the chest never reaches the world — the player
loses one chest item exactly as they lose one dirt block. Same for furnaces, hoppers,
droppers and every other ordinary block entity.

**The one genuine casualty is an item that stores a container inside *itself*.** A shulker
box carries `DataComponents.CONTAINER` (an `ItemContainerContents`), and placing it consumes
the stack — so up to 27 stacks of the player's own collected inventory would vanish
**silently, from one misclick, with no feedback and no way back**.

**Shipped with a carve-out, deliberately, and this is a judgement not a rule.** Blight
Touched's "any crop, no exceptions" precedent is about destroying *a world block the player
can replant*; this would be destroying *the player's collected inventory*. There is no
counterplay to a shulker that evaporates. So `EffectHooks.sparesStoredContents` lets a stack
with non-empty container contents place normally. It is:

- **one predicate, not an item list**, so any modded container item is covered;
- keyed on **contents, not type**, so an *empty* shulker box is turned to gold like anything
  else;
- **one call**, so deleting it gives the literal no-exceptions version.

#### 1au. ⚑ ITEM COMPONENTS ARE DATAPACK-BOUND — you cannot build an `ItemStack` headlessly
Hit while trying to test the above with real stacks, and worth recording because the failure
looks like a harness bug and is not one.

```
NullPointerException: Components not bound yet
  at Holder$Reference.components(Holder.java:278)
  at ItemStack.<init>(ItemStack.java:266)
```

`ItemStack`'s constructor reads `holder.components()`, and **nothing in
`Bootstrap.bootStrap()` populates it** — item components arrive from a resource reload in
this version. The obvious repair is to bind them from the item itself; **that does not work
either, because `Item.components()` delegates straight back to the same unbound holder**
(verified: the fix threw at the identical line, one frame deeper).

> **Rule: a harness can construct attributes, tags, codecs and loot keys, but not
> `ItemStack`s. Design any item-facing predicate so the decision takes the component VALUE
> rather than the stack** — `ItemContainerContents` is a plain object needing no registry, so
> `carriesStoredContents(ItemContainerContents)` is fully drivable while
> `sparesStoredContents(ItemStack)` is a one-line shell. Same discipline as Clumsy Digger
> reading shipped tag JSON instead of evaluating `stack.is(tag)`.

#### 1av. Scoping: a dispenser has a NULL player, so it is excluded by construction
`DirectionalPlaceContext`'s constructor passes `aconst_null` for the player (javap-verified),
so `context.getPlayer()` is null for every dispenser placement and the ordinary null check
drops it. **No block-source test was needed** — the exclusion is structural rather than a
check that could be forgotten. Another player building alongside is unaffected by the usual
per-player acquired-set read.

#### 1aw. Two Reverse Midas consequences that are severe, and are DESIGN not bugs
Both stated rather than tuned away, because the spec is "every block, no exceptions" and the
interesting failure here is a design one.

- **It is also a gold generator.** Gold blocks drop themselves, so: place dirt, break the
  gold block, keep it — **a net gain of one gold block (nine ingots) per placement**. Gold is
  a weak material, but piglin bartering converts it into **ender pearls**, i.e. a shortcut to
  this run's actual win condition. Not cleanly fixable: suppressing the drop would need
  per-block world state recording which gold blocks this effect created.
- **It blocks progression harder than it reads.** No crafting table, no furnace, no bed, no
  chest and **no obsidian** can ever be placed again, so the run becomes dependent on
  structures that already contain them.

`counterplay = true` still holds — stop placing blocks, and the gold is minable — but this is
the effect most likely to want a second look in play.

---

#### 1ax. A block whose placement writes TWO cells is invisible to a BEFORE hook — and the AFTER exception is scoped by a bytecode-derived list

Reverse Midas shipped replacing the placement state at `BlockItem.place`'s one `placeBlock`
call (offset 63). A door placed **one** gold block. So did a bed, and so did every double
plant. Nothing was broken, nothing logged, and the mixin applied exactly as designed — this is
CLAUDE.md failure mode 2 wearing a different coat: **the value was modified and a consumer
further down never ran because of it.**

**The order of operations, javap-verified:**

| offset | in `BlockItem.place` |
|---|---|
| 63 | `placeBlock(context, state)` — **the `@ModifyArg`** |
| 101 | re-read the world into local 8 |
| 115 | branch on `worldState.is(placementState.getBlock())` |
| **171** | `worldState.getBlock().setPlacedBy(...)` — **where the second cell is written** |

Gold matches gold, so the branch *is* taken — and `setPlacedBy` is then dispatched on
`Blocks.GOLD_BLOCK`, which does not override it. **The second cell was never written at all.**
There is no injection failure to find here and no error to grep for.

**The real list, from `setPlacedBy` bodies rather than from intuition.** Dump every
`setPlacedBy` override in `net.minecraft.world.level.block` and read each body for a
`Level.setBlock` at a *different* `BlockPos`. Seventeen classes declare the method; **three
families actually write a second cell**:

| block | second cell | items |
|---|---|---|
| `DoorBlock` (+`WeatheringCopperDoorBlock`) | `pos.above()`, `HALF=UPPER` | every wooden, iron and copper door |
| `BedBlock` | `pos.relative(FACING)`, `PART=HEAD` | all 16 beds |
| `DoublePlantBlock` (+`TallFlowerBlock`, `TallSeagrassBlock`, `SmallDripleafBlock`) | `pos.above()`, `HALF=UPPER` | tall grass, large fern, sunflower, lilac, rose bush, peony, tall seagrass, small dripleaf |

**Two near misses, and inheritance gets one of them wrong:**

- **`PitcherCropBlock` extends `DoublePlantBlock` and writes ONE cell.** It overrides
  `setPlacedBy` with a bare `return` at offset 0 — a pitcher pod plants one cell and grows its
  upper half later. Taking the class hierarchy at face value would have routed it down the
  AFTER path for no reason.
- **`MossyCarpetBlock` (pale moss carpet) writes a second cell *sometimes*.** Its `setPlacedBy`
  may `setBlock(pos.above())`, but only a decorative topper, only when
  `createTopperWithSideChance` returns non-air, and with a **random** per-side chance.
  Excluded deliberately: that is optional growth, not the other half of one block, and
  including it would make one carpet place one or two gold blocks depending on a die roll.

**Two of the three families also do work in the ITEM, and it does not change the hook.**
`BedItem.placeBlock` sets the foot itself (flag 26) and never calls super;
`DoubleHighBlockItem.placeBlock` clears `pos.above()` to air or water before calling super.
Both still receive the `@ModifyArg`'d state, because the modification is at the call site in
`place` and dispatch is virtual. `BedItem` and `DoubleHighBlockItem` are the **only** two
vanilla `placeBlock` overrides.

**The fix is a scoped AFTER exception, and the scope is the point.** For those three families
the `@ModifyArg` returns the state unchanged, vanilla places the real block with its own
facing, hinge side and half computation, and a second one-line `@Inject` at `place`'s `RETURN`
converts **both** cells. Everything else keeps the BEFORE path, where the original block
entity is never created and there is nothing to destroy.

Three things make the exception safe rather than a general fallback:

- **The partner cell is read from the state vanilla wrote, never recomputed.** A bed uses
  `BedBlock.getConnectedDirection`; a door or double plant reads the shared
  `BlockStateProperties.DOUBLE_BLOCK_HALF` (`DoorBlock.HALF` and `DoublePlantBlock.HALF` are
  the same property object, verified in both class initialisers). Nothing here can disagree
  with vanilla's answer because nothing here computes one.
- **The partner is converted only if it really holds the same block** — a second, cheaper
  guard than the `PitcherCropBlock` exclusion, and the reason a family member that turns out
  not to write a second cell degrades to a normal single conversion.
- **Flags `UPDATE_ALL | UPDATE_KNOWN_SHAPE | UPDATE_SUPPRESS_DROPS`.** `UPDATE_KNOWN_SHAPE` is
  load-bearing: without it the first `setBlock` tells the surviving half its partner is gone,
  and a door half or plant half that hears that turns itself into air — a race that resolves
  differently depending on which cell is written first. `UPDATE_SUPPRESS_DROPS` means that if
  anything ever does destroy a half it cannot hand the item back, which would let the player
  keep the door **and** get the gold.

**One of the three has a block entity, and it is still fine.** `DoorBlock` and
`DoublePlantBlock` are not `EntityBlock`s. `BedBlock` **is** — so the AFTER path really does
create a `BedBlockEntity` and then destroy it. A bed's colour is the block, not its data, so
the thing created and destroyed is empty. The shulker-box carve-out (1au) still runs first and
is untouched.

**The regression check that matters is not any of the per-block ones.** It walks the whole
block registry, collects every class declaring `setPlacedBy`, and asserts the set is exactly
the pinned seventeen. A version bump that introduces a **new** second-position writer fails
there — otherwise it would place one gold block where two belong and look like nothing at all.

#### 1ay. "Does a golden equivalent exist" is a registry question, and the answer is three rows — including one that only exists in this version

The obvious guess for Reverse Midas's functional carve-outs is "pressure plate and rail".
Reading `Blocks` instead of recalling it, the full set of **gold-material placeable blocks** is:
`GOLD_BLOCK`, `RAW_GOLD_BLOCK`, `GOLD_ORE`, `DEEPSLATE_GOLD_ORE`, `NETHER_GOLD_ORE`,
`GILDED_BLACKSTONE`, `LIGHT_WEIGHTED_PRESSURE_PLATE`, `POWERED_RAIL`, and **`GOLDEN_DANDELION`**
(plus `POTTED_GOLDEN_DANDELION`, not placeable from an item).

**`GOLDEN_DANDELION` is new in 26.1 and would not have been in a remembered list.** It is
registered in `Blocks`'s class initialiser immediately before `torchflower` with the identical
property chain (`mapColor(PLANT).noCollision().instabreak().sound(GRASS).offsetType(XZ)
.pushReaction(DESTROY)`) and no feature flag — an ordinary small flower.

**The inclusion rule that cut nine candidates to three: a pair is real only when a gold block
would DESTROY the item's function.** A gold ore, a gilded blackstone and a raw gold block are
full solid blocks, and so is the gold block the effect already places — substituting one
changes the texture and nothing else, which is a palette swap, not a functional substitution.
Only three name a shape a gold block cannot be:

| placed | becomes | what a gold block would have cost |
|---|---|---|
| any `BasePressurePlateBlock` (stone, every wood, polished blackstone, the heavy/iron weighted plate) | `LIGHT_WEIGHTED_PRESSURE_PLATE` | a full block cannot be stood on to trigger anything |
| any `BaseRailBlock` (`RailBlock`, `DetectorRailBlock`, `PoweredRailBlock` — which backs both the powered and the activator rail) | `POWERED_RAIL` | a full block is not track; the minecart stops |
| `DANDELION` | `GOLDEN_DANDELION` | a full block is not a flower |

Two scoping calls worth keeping:

- **Dandelion only, not every flower.** That is the one exact species pair. A poppy's golden
  counterpart does not exist, and mapping every flower onto this one would be inventing an
  equivalence rather than finding one.
- **The whole rail family, not just the plain rail.** Only `rail` is literally the gold recipe,
  but the alternative for a detector rail is a solid gold block in the middle of the track,
  which preserves strictly less of what the player was doing than "it is still a rail".

**Place the substitute through its OWN `getStateForPlacement(context)`, never by copying the
original's properties.** `RailBlock`'s `SHAPE` can be a curve (`NORTH_EAST`) that
`PoweredRailBlock`'s straight-only property has no value for, so a property copy places a
broken or default-facing block. Letting the golden block answer means it connects, waterlogs
and faces the way vanilla would have placed it. Null means it declined; the default state
still places.

**Precedence is fixed and swept.** `EffectHooks.reverseMidasPlacement` consults, in order:
the stored-contents carve-out, `goldenEquivalent`, `placesTwoPositions`, then plain gold. A
registry sweep confirms the two tables are **disjoint** today (21 blocks golden, 46 two-cell),
so the order changes no outcome now — it is fixed so a future addition to either table cannot
make the answer depend on which check happened to be written first.

#### Grave Robber: the bonus is vanilla's OWN second roll
The design question was what to drop. **A second roll of the dead mob's own loot table**, via
a *public* vanilla overload that already exists:

```java
LivingEntity.dropFromLootTable(ServerLevel, DamageSource, boolean playerKill,
                               ResourceKey<LootTable>, Consumer<ItemStack>)
```

Its body builds exactly the `LootParams` the death drop used — `THIS_ENTITY`, `ORIGIN`,
`DAMAGE_SOURCE`, `ATTACKING_ENTITY`, `DIRECT_ATTACKING_ENTITY` and `getLastHurtByPlayer()` —
and the `Consumer` overload means the stacks arrive **in hand rather than in the world**, so
one can be chosen instead of doubling the roll. Nothing is reimplemented, no new loot table
exists, and Looting, the killer's weapon, difficulty and datapack edits are all honoured for
free. **Same pattern as Green Thumb: drive the schedule yourself, perform the change through
vanilla's own transition.**

`playerKill` mirrors vanilla's own derivation (`dropAllDeathLoot` uses
`lastHurtByPlayerMemoryTime`; `getLastHurtByPlayer() != null` is the public expression), so
the *same pool* is rolled — getting it wrong would silently change what drops.

**Radius 16.0, and it is vanilla's number — with a caveat that had to be measured.**
`Mob.createMobAttributes()`'s `FOLLOW_RANGE` baseline is 16.0, so "near" means "close enough
that the mob was engaging you". Probed against the real suppliers rather than assumed:

| mob | FOLLOW_RANGE |
|---|---|
| creeper, skeleton, spider, cow | **16.0** — the baseline |
| **zombie** | **35.0** — a real override |
| the *attribute's* registered default | 32.0, used by nobody |

**The first draft of the harness check asserted this against a zombie and failed.** 16 is the
baseline engagement range, not a universal one; a zombie can engage from beyond the radius
and die outside it. Recorded because reading the attribute default instead of the supplier is
the mistake that already cost Creeper Magnet a bug (1e), and this is the neighbouring one.

Measured as a true sphere via `distanceToSqr`; a box would leak to `16 × √3 = 27.7` blocks,
the same 73% over-range Danger Sense and Ore Sense guard against, and an extra drop looks
identical whatever the distance was.

**No kill attribution — proximity only.** It is *Grave Robber*, not *Executioner*: requiring
the kill would make it a strict damage-dealing bonus, which is what Looting already is.
Proximity gives it a different shape — a creeper killing a zombie beside you, a mob falling
into your pit — and those are the moments that make it read as its own thing.

**Chance 30% (was 15%), and the farm question answered by the reward's SHAPE, not the rate.**
A grinder keeps a player within 16 blocks of thousands of deaths an hour, so the proximity gate
offers no protection at all. What protects it is that the payout is **a percentage of what the
mob already gives**. That percentage is derived, not asserted: if a mob's death roll produces
`k` stacks, one uniformly-chosen stack of an identical second roll is `1/k` of a roll in
expectation, so the yield multiplier is **`1 + CHANCE/k`**.

| | 15% (shipped first) | **30% (now)** |
|---|---|---|
| single-pool mob, `k=1` (zombie: rotten flesh) | +15% | **+30%** — the ceiling |
| two-pool mob, `k=2` (skeleton: bones, arrows) | +7.5% | **+15%** — the floor |
| Looting III on a 0-2 common pool (mean 1.0 → 2.5) | +150% | +150% |

So the ceiling is still **a fifth of an enchantment the player could just have**, which is the
bar the whole farm-safety judgement rests on. It **cannot introduce a resource the mob does not
already drop**, so no farm becomes a source of something new, and it grants **no experience** —
the one reward an AFK farm converts most efficiently.

**The rate doubled and the shape did not, and that is the whole reason the judgement survived.**
All three protections are properties of the shape. Dropping the *whole* second roll instead of
one stack of it is the change that would have put 30% past the Looting III bar — it multiplies
`1 + CHANCE/k` into `1 + CHANCE`, and at k=2 that is the difference between +15% and +30% on a
mob where the effect was supposed to be at its weakest.

30% is sized as a **discrete visible event** (the Butterfingers/Leaky Pockets class, not the
Clumsy Digger class):

| chance | mean gap | P(≥1 proc in a 5-mob fight) |
|---|---|---|
| 10% | 10 mobs | 41.0% |
| 15% | 6.7 mobs | 55.6% |
| **30%** | **3.3 mobs** | **83.2%** |
| 50% | 2 mobs | 96.9% |

15% cleared a coin flip per fight and was still too rare to *attribute*: at a mean gap of 6.7
mobs more than one fight in three pays nothing, and a blessing the player cannot tell they are
holding is the exact failure this effect was sized against. **30% is the value where the mean
gap falls inside a single fight** (3.3 mobs), so the effect is normally observed *within* the
fight rather than remembered across several. It stops short of 50%, where a bonus drop becomes
the expected outcome of every second kill and reads as the mob's own loot table rather than as
the run. The rate is asserted by driving 200,000 uniform samples through the real predicate,
not by restating the constant.

**`chooseBonusIndex` clamps a roll of exactly `1.0f`** to the last index. Reachable for a
float sample, and it would be an `IndexOutOfBoundsException` on a live server rather than a
wrong item. An empty second roll drops nothing and is **not re-rolled** — a mob that
genuinely rolled nothing has nothing extra to give — and it logs, because "procced but rolled
empty" and "never procced" are indistinguishable from the player's seat.

---

### Slick / Loose Footing / Lethal Hook / Human Machinegun / Nightmares / Glutton — findings 1az-1bh
Registry is now **67 effects (32 GOOD / 35 BAD)**. All six are Tier 2 (25-50), permanent,
`counterplay = true`, spread across five categories. **1bb is the correction most worth
reading: it overturns a claim this file has made twice about `ADD_MULTIPLIED_BASE`.**

#### 1az. BLOCK FRICTION IS ONE LOCAL WITH TWO CONSUMERS, AND CHANGING EITHER ALONE IS THE WRONG EFFECT
Slick needed no imitation of ice. `BlockBehaviour` carries a `protected final float friction`
(default **0.6**; ice, packed ice and frosted ice **0.98**; blue ice 0.989), and
`LivingEntity.travelInAir(Vec3)` reads it exactly once, at offset 23, into **local slot 3**:

```java
float f = onGround()
        ? level().getBlockState(getBlockPosBelowThatAffectsMyMovement()).getBlock().getFriction()
        : 1.0f;                                                              // fstore_3
```

**That local is then read twice, and the two reads are the two halves of what "slippery"
means:**

| offset | use | what it controls |
|---|---|---|
| 31-36 | `f * 0.91f` → slot 4 | the per-tick horizontal **decay** |
| 38-41 | `handleRelativeFrictionAndCalculateMovement(vec, f)` → `getFrictionInfluencedSpeed(f) = getSpeed() * (0.21600002f / f³)` | the **acceleration** |

The tidy-looking target is `@ModifyArg` on the second call. **It is failure mode 2**: it changes
how fast you get going and leaves how fast you stop at vanilla's 0.546 — a player who is merely
sluggish, not one who slides. The local itself is the only point before both reads.

**The numbers, and why the right one to quote is a distance:**

| | friction | accel factor | decay | steady speed | coast distance | ticks to settle |
|---|---|---|---|---|---|---|
| ordinary ground | 0.60 | 1.0000 | 0.5460 | 4.4053 b/s | 0.485 blocks | 6 |
| **ice** | **0.98** | **0.2295** | **0.8918** | 4.2421 b/s | **1.960 blocks** | **27** |

**Top speed moves by under 4%** — the two changes very nearly cancel at steady state, which is
exactly why ice makes you neither fast nor slow. **The felt magnitude is the 4.0x overshoot**, and
it is produced by the decay term specifically. A first draft of the harness asserted "5 and 46
ticks, a ninefold coast" from intuition and **failed against the real integration (6 and 27)**; the
shipped assertion is derived, and it is stated as a distance because a distance is what the player
watches themselves slide.

**Gate on `onGround()`.** Vanilla substitutes a literal `1.0f` when airborne and *still* feeds it
to the `f * 0.91f` decay, so overwriting it adds air drag the effect never claimed.

#### 1ba. ⚑ WHEN TWO SIDES SHARE A TARGET, `@ModifyVariable` IS THE CHAINABLE SHAPE
Slick needs a client half — **and it is load-bearing in a stronger sense than Slippery Grip's.**
That effect's compensator is a `MOVEMENT_SPEED` modifier, so the server's answer reaches the client
through `ClientboundUpdateAttributesPacket` anyway and its client mixin is a *prediction* fix.
**Friction is not an attribute: there is nothing to sync and nothing to converge on**, so a
server-only change would have the player slide on the server's copy and walk normally on their own
screen, surfacing as rubber-banding.

Two `@Redirect`s on one instruction is an apply-time conflict (the sprint-jump trap). The shape rule
generalises past `@ModifyArg`: **`@ModifyVariable` handlers chain too**, each receiving the previous
result. So both halves target slot 3, each scoped to the side it is the authority for (`ServerLevel`
/ `LocalPlayer`), and each returns the value untouched otherwise — order-independent by
construction. Both compute through one shared Minecraft-free `SlickBehavior.frictionFor`, so the two
sides cannot drift.

Loose Footing's pair is the *easy* version of the same situation, and the difference is worth
naming: **both halves only ever cancel**, adding and removing nothing, so — unlike Slippery Grip's
original pair — there is no ordering question at all and the scoping is discipline rather than a fix.

#### 1bb. ⚑ CORRECTION: `ADD_MULTIPLIED_BASE`'S "BASE" INCLUDES THE `ADD_VALUE` PASS
**This file has twice described `ADD_MULTIPLIED_BASE` as `value += base * amount` against the raw
base** (under Slippery Grip, and under Glass Cannon Pact as "a flat +0.5 regardless of weapon").
**That is wrong**, and the harness caught it: an assertion written from the belief predicted 5.25 and
the real `AttributeInstance` returned 1.75.

`AttributeInstance.calculateValue`, javap-verified:

```java
double d = getBaseValue();
for (m : ADD_VALUE)            d += m.amount();      // the weapon lands HERE
double e = d;
for (m : ADD_MULTIPLIED_BASE)  e += d * m.amount();  // <- d, NOT getBaseValue()
for (m : ADD_MULTIPLIED_TOTAL) e *= 1.0 + m.amount();
```

**The multiplicand is base + the `ADD_VALUE` pass — the weapon is already included.** Two
consequences that matter beyond this batch:

- **For a SINGLE modifier the two operations are numerically identical.** Both give
  `d × (1 + amount)`. So "use TOTAL to make a relative claim true on a weapon" — the reasoning Human
  Machinegun was first designed around — is not a real distinction, and any future effect choosing
  between them on those grounds is choosing on a false premise.
- **Glass Cannon Pact's +0.50 is +50% of the weapon-inclusive total, not +0.5 flat.** An iron sword
  is 9.0 under it, not 6.5. Its own javadoc still says otherwise; left uncorrected only because that
  effect was outside this session's scope, and flagged here so it is not re-derived from the wrong
  statement.

**The operations differ only on STACKING, and that is the real reason to choose:**
`ADD_MULTIPLIED_BASE` accumulates **additively** against a fixed `d`; `ADD_MULTIPLIED_TOTAL` composes
as a **product**. Two -0.75 modifiers give `d - 0.75d - 0.75d = -0.5d` → negative, clamped to **0.0
damage**, against `d × 0.25 × 0.25 = 0.0625d`, which can never reach zero for any amount above -1.
**This is Embrace the Moon's gravity argument on a different attribute** — and it is live rather than
hypothetical, because `ATTACK_DAMAGE` floors at 0.0 (unlike `MAX_HEALTH`'s harmless 1.0) and
anti-stacking is a *soft* rule dropped first.

#### 1bc. Human Machinegun: the derived values, and read the PLAYER's base not the attribute's
`ADD_MULTIPLIED_TOTAL` +0.90 speed and -0.75 damage. **Rule 1e applies to players too, in its
"read the supplier" half**: `Attributes.ATTACK_DAMAGE.getDefaultValue()` is **2.0** while
`DefaultAttributes.getSupplier(EntityType.PLAYER)` gives **1.0**, so reading the attribute doubles
every damage figure in the table. (The *squared*-speed half of 1e remains mob-only — see 1z.)

| | speed normal → cursed | cooldown | damage normal → cursed | DPS normal → cursed |
|---|---|---|---|---|
| bare hand | 4.00 → **7.60**/s | 5.00 → **2.63** ticks | 1.0 → **0.25** | 4.00 → **1.90** |
| iron sword | 1.60 → **3.04**/s | 12.50 → **6.58** ticks | 6.0 → **1.50** | 9.60 → **4.56** |
| netherite axe | 1.00 → **1.90**/s | 20.00 → **10.53** ticks | 10.0 → **2.50** | 10.00 → **4.75** |

Every row is **exactly** x1.90 and x0.25, because a product is independent of the rest of the pool.
**Net DPS is x0.475 uniformly, and that is what settles the phase**: registered **BAD** despite the
attack-speed half reading as a buff. With Glass Cannon Pact an iron sword is
`(1.0 + 5.0) × 1.5 × 0.25 = 2.25` — different passes, neither clobbering the other, since every
modifier carries its own `Identifier`.

#### 1bd. Loose Footing: the sneak-edge check is ONE pure function, and the regression is a list of ABSENCES
Crouch-edge safety is not spread through the movement code. It is
`Player.maybeBackOffFromEdge(Vec3, MoverType)`, called from `Entity.move`:

```java
if (!abilities.flying && vec.y <= 0.0
    && (type == MoverType.SELF || type == MoverType.PLAYER)
    && isStayingOnGroundSurface()          // == isShiftKeyDown(), offset 39
    && isAboveGround(maxUpStep())) { ...walk x and z toward 0 in 0.05 steps... }
return vec;                                // offsets 53-54
```

**It reads and writes nothing but the returned vector** — no field, no flag, no side effect — so
returning the argument is byte-for-byte the `return vec` vanilla itself takes for a non-sneaking
player. Nothing is partially applied and there is nothing to restore.

**`Player` is the outermost override** (`Avatar`, `ServerPlayer`, `AbstractClientPlayer`,
`LocalPlayer` declare none). Mapping note that cost a harness failure: it is
**`net.minecraft.world.entity.Avatar`, not `...entity.player.Avatar`** — the wrong package yields a
null `Class` and a check that fails for an unrelated reason.

**Both sides are needed**, and the reason is easy to miss: vanilla's guard accepts
`MoverType.PLAYER`, which is what `handleMovePlayer` moves a `ServerPlayer` with. A client-only
cancel is clamped straight back on the next position update, so the player rubber-bands on the lip
of every ledge instead of stepping off it.

**The regression for "sneaking still works" is best written as absence.** Every other sneak behaviour
lives on a different path — `refreshDimensions`/`Pose.CROUCHING` (hitbox and eye height),
`getFrictionInfluencedSpeed` (the slowdown), `getVisibilityPercent` (the 0.8x mob discount),
`isSecondaryUseActive` (place against a chest instead of opening it), each block's own handling
(ladders, scaffolding, honey) — so the harness asserts the mixins **reference none of them**. An
absence assertion is the only kind that catches "the fix reached further than intended". Note that
"not falling off while building" is two things and only one is this method: the ledge stop is
removed (that *is* the effect); placing against a container is `isSecondaryUseActive` and is intact.

#### 1be. A landed player melee applies knockback at TWO sites, and reversing one INVERTS ON SPRINT
Lethal Hook is Iron Will's problem mirrored, and the mirror is not symmetric:

| site | what it is | hook |
|---|---|---|
| `LivingEntity.hurtServer` → `knockback(DDD)` | the base hit's shove | **Iron Will's existing `@Redirect`, extended** |
| `Player.causeExtraKnockback` → `knockback(DDD)` | the sprint bonus (`+0.5f`) and the Knockback enchantment | `PlayerExtraKnockbackMixin` |

**Reversing only the base site is worse than reversing neither**: a sprinting attack would pull with
one call and shove with the other, so the effect looks right while walking and inverts the moment the
player sprints. That is Slippery Grip's sprint-jump bypass in a new place, and the fix generalises the
same way — **flip every branch that grants the same thing.**

The base site could not take a second `@Redirect` (apply-time conflict), so **the two effects share
one handler**. They cannot collide: Iron Will's branch requires `#is_projectile`, Lethal Hook's
requires its absence, so a run holding both is ordinary and the check order is irrelevant.

**The reversal is a sign flip on the DIRECTION, not the strength**, and that is load-bearing:

```java
strength *= 1.0 - getAttributeValue(KNOCKBACK_RESISTANCE);
if (strength <= 0.0) return;                                   // <- negating strength dies HERE
Vec3 push = new Vec3(x, 0.0, z).normalize().scale(strength);
setDeltaMovement(delta.x/2 - push.x,
                 onGround() ? Math.min(0.4, delta.y/2 + strength) : delta.y,
                 delta.z/2 - push.z);
```

Negating `x`/`z` inverts the horizontal push into a pull while **`KNOCKBACK_RESISTANCE` still
applies** and **the vertical pop survives** (it reads `strength`, not the direction) — which is what
makes the pull read as a yank rather than a teleport. Negating `strength` would instead trip the
early return and *cancel* knockback.

`causeExtraKnockback` needs no damage-source gate: **vanilla reaches it only from `Player.attack`**,
so melee-only holds there by construction. `Player` overrides `LivingEntity.causeExtraKnockback` and
is the outermost override.

**The buff (unspecified in the brief) is +1.5 `ENTITY_INTERACTION_RANGE`, 3.0 → 4.5.** Chosen because
reach *composes* with the mechanic instead of sitting beside it — an effect whose content is "close
the distance for you" wants the player able to open at a distance, and a hook that reaches further is
the same object as a hook that pulls. It is registered `setSyncable(true)` (offset 283 of
`Attributes`' clinit), so the client's own target raycast extends and there is no correction gap; and
it is **not** `BLOCK_INTERACTION_RANGE`, so mining and placing reach are untouched.

#### 1bf. Nightmares: the bed explosion is a DATA-DRIVEN rule, and flipping one boolean reuses all of it
"Beds explode outside the Overworld" is not a dimension check in this version. It is
`EnvironmentAttributes.BED_RULE`, and `BedBlock.useWithoutItem` consults it through **exactly one
call**, `BedRule.explodes()` at offset 73, whose `ifeq` guards the whole branch: both halves
`removeBlock`ed, `damageSources().badRespawnPointExplosion(centre)` (and therefore the death
message), power **5.0**, fire `true`, `ExplosionInteraction.BLOCK`.

**Redirecting that boolean is the entire effect — the mod makes no `Level.explode` call at all**,
which is why this was the cheapest build in the batch and why it cannot drift from vanilla.

- **Scoped per player**: the `Player` is parameter 4, and a redirect handler may capture the
  enclosing parameters after its own.
- **Server-only for free**: `useWithoutItem` opens with `if (level.isClientSide) return SUCCESS_SERVER`.
- **ORed with the original, never replacing it**, so the Nether and End are unchanged for everyone and
  a datapack's custom exploding dimension is honoured.
- **`BedBlock` has no subclasses** — the sixteen colours are sixteen instances with a `DyeColor` field.
- Setting spawn needs no separate block: vanilla's branch returns before `startSleepInBed`.

Since every non-Overworld dimension already explodes, **"explodes in the Overworld for the holder"
and "always explodes for the holder" are the same rule**, and the second cannot go stale when a
dimension is added. `counterplay = true` on Flamboyant's precedent: the flag means an in-game answer
exists, and here it is total — the trigger is one deliberate, unhurried click the player never has to
make, on an object vanilla has already trained everyone to associate with an explosion.

#### 1bg. Glutton: hook the PRIVATE funnel, and give `FoodData` the owner it lacks
The eating side has what the exhaustion side did not: a single private funnel. Both public `eat`
overloads are one-line delegations to **`FoodData.add(int, float)`**, and every restoration source in
the jar reaches it:

| caller | covers |
|---|---|
| `FoodProperties.onConsume(Level, LivingEntity, ItemStack, Consumable)` | **every food item** — food is a data component, so this is one hook for all of them, modded included |
| `CakeBlock.eat(...)` → `eat(2, 0.1f)` | cake, which is a block and never an item on the way in |
| `SaturationMobEffect.applyEffectTick` → `eat(amplifier + 1, 1.0f)` | the Saturation effect |

**Hooking `add` rather than the three callers is what makes "all sources, uniformly" structural
instead of a list that goes stale** — the same reasoning as Clumsy Digger's tag instead of an item
list. The reduction also lands *before* vanilla's clamps, so `saturation <= foodLevel` still holds and
nothing can be pushed out of range.

**`FoodData` holds no owner** — the same gap that put `PlayerExhaustionMixin` on
`Player.causeFoodExhaustion` — and here there is no caller high enough to substitute. So a `@Unique`
field is added to `FoodData` behind a `FoodDataOwner` interface (ordinary Mixin duck-typing) and
stamped at the **TAIL of `Player`'s one constructor**, `(Level, GameProfile)`. That is stronger than
injecting into `getFoodData()`: it guarantees the reference exists before any `add` can run, and it
re-stamps automatically on the brand-new `ServerPlayer` a death respawn builds. Not serialised —
derived state, rebuilt, like the attribute effects. An unstamped `FoodData` reports null and the hook
returns 1.0f, so the failure direction is vanilla behaviour rather than a crash.

**Rounding: `Math.round`, no floor.** `foodLevel` is an `int` and `(int)(2 * 0.25f)` is 0, the trap
`EffectHooks.scaleAmount` exists for on XP. Saturation is a float and is exact.

| food | nutrition → cursed | saturation mod → cursed |
|---|---|---|
| cooked beef | 8 → **2** | 0.8 → 0.2 |
| golden carrot | 6 → **2** | 1.2 → 0.3 |
| bread | 5 → **1** | 0.6 → 0.15 |
| cake slice / cookie | 2 → **1** | 0.1 → 0.025 |
| dried kelp | 1 → **0** | 0.6 → 0.15 |

**Flagged: a nutrition-1 food restores no hunger.** Dried kelp is the only vanilla item there. A floor
of 1 was rejected because it would make a 2-point food a 50% reduction and a 20-point one a 75%
reduction — exactly the non-uniformity the spec rules out. Its saturation still lands, so the item is
not wholly inert.

#### 1bh. The harness classpath is the MAIN source set, so a client half gets a LABELLED weaker check
Recorded because this batch has two client mixins and the constraint bites every time. `src/client`
is not on the harness classpath (the property that pushed the keybind snapshot to server-side
persistence and leaves Double Jump's client driver unreachable), so `Checks.classReferences` cannot
see those classes at all. The shipped checks read **the client mixin config and the client source
text from disk**, and every such assertion is prefixed `[source-text]` so it is obvious which claims
rest on bytecode and which do not. **Do not let an unlabelled source-text check pass for a bytecode
one** — it can only catch a rename, never a wrong injection target.

---

### The Tier 2 META batch — five effects that change the PICK LOOP, not the player
Registry is now **72 effects (34 GOOD / 38 BAD)**. Banked Entropy, Twin Fate (GOOD),
All In, Debt Collector, No Do-Overs (BAD). Findings 1bi-1bs. **This is the reference
entry for any future meta effect**, because it is where the shared infrastructure
lives: two new hooks on `EffectBehavior`, a remembered pending offer, a pool
override, a severity multiplier, and a nested persistence record.

**Every effect before this one was a function of the PLAYER.** These are functions
of the loop — what is offered, what a pick costs, how many effects it grants, what
a reroll is allowed to do. That is a different kind of thing and it needed
different extension points; the alternative was a central switch on effect id in
`EntropyManager`, which is exactly the fourth-file edit CLAUDE.md names as the
signal that an abstraction is missing.

#### 1bi. ⚑ TWO DEFAULT METHODS ON `EffectBehavior` ARE THE WHOLE EXTENSION POINT
Both default to doing nothing, so **every effect written before them is
byte-for-byte unaffected** and "adding an effect is exactly three things" still
holds. The harness asserts the default for all 71 other effects individually.

| hook | called from | answers |
|---|---|---|
| `expandGrant(offeredIds, chosenId)` | `onChoiceMade`, **before** anything is acquired | "one card was clicked — which effects does this pick grant?" |
| `onAcquired(EntropyManager)` | `onChoiceMade` **and** `grantEffect` | "this effect just joined the run — arm whatever it arms" |

**`onAcquired` is NOT `apply`, and the distinction is load-bearing.** `apply` runs
again on every respawn, rejoin and dimension change; "bank two reroll charges" is
not idempotent and would hand out two more per death. `onAcquired` runs **exactly
once per effect per run**, from both acquisition paths — including
`/entropygrant`, which is what makes these testable at all.

`expandGrant` running *before* acquisition is what keeps a multi-grant from needing
special cases downstream: no-repeat, anti-stacking, the history rows and `apply`
all then run **uniformly over a list** rather than over one effect plus a
bolted-on extra.

#### 1bj. ⚑ THE SERVER KEPT NOTHING ABOUT THE PENDING OFFER — Twin Fate needed it built
`triggerPick` built `choices`, sent them, and dropped them. So `onChoiceMade` knew
*what was clicked* and had no idea *what it was clicked instead of*. Twin Fate is
the first effect that needs the latter, and there was nothing to read.

`pendingChoiceIds` is **not persisted**, for exactly `waitingOnChoice`'s reason — a
pending offer cannot outlive the client answering it, and a half-remembered one is
worse than none. It holds **`roll.choices()`, not the payload's three slots**:
`OpenChoicePayload.fromChoices` pads a short roll by repeating a card, and the
honest list is the one the roll produced. A partial result (1 or 2 cards) is a
normal outcome, so Twin Fate degrades to granting two, one, or only itself rather
than treating it as an error.

**Free side effect worth keeping:** `onChoiceMade` can now reject a submission
naming an effect that was never offered. The real screen can only send one of the
three, so it guards against a hand-rolled client rather than against the game — but
it was previously impossible to check at all.

#### 1bk. ⚑ HISTORY FOR A MULTI-GRANT: ONE ROW PER EFFECT, NOT ONE ROW PER CLICK
The choice was between one row naming several effects and several rows sharing a
pick. **Several rows, and the deciding argument is `PickRecord`'s own javadoc** —
history records *what the player actually saw*, which is why name and description
are stored as strings rather than as an id reference. A Twin Fate pick is three
effects the player now holds; a single row would make "do I have X" unanswerable
by scanning history, which is the one thing it is for.

Stated as a rule it is not a Twin Fate carve-out at all: **one `PickRecord` per
effect added to the acquired set, all rows sharing that pick's `pickNumber` and
`entropyAtPick`.** Twin Fate gets a row too, because it is acquired too — so
history shows both the click and the outcome.

**Twin Fate IS acquired**, which is what subjects it to no-repeat like everything
else. Exempting it would have made it the only effect in the registry outside the
project's hard rule. The cost is that it occupies META for anti-stacking.

**The pick costs exactly 1 entropy and 1 pick count, however many effects it
grants.** Both counters move once, after the loop, and no path through
`onChoiceMade` touches them twice. The entropy step is its own named method
(`entropyGainForThisPick`) partly so that is inspectable.

**One case the loop must get right:** a repeat of the *chosen* effect is the repeat
fallback doing its job and still records and re-applies, exactly as before. A
repeat among the *extra* grants is skipped — re-applying something already held
would exercise, and could therefore hide, the idempotency guarantee the whole
respawn design rests on. Same reasoning as `/entropygrant` rejecting a re-grant.

#### 1bl. ⚑ "DOUBLED SEVERITY" HAS NO GENERIC MEANING — the real subset is EIGHT of thirty-five
All In's brief asked which BAD effects can be cleanly scaled. The investigation's
answer is small, and the shortness is the finding.

The rule is mechanical and has three parts: the effect must be an
`AttributeEffectBehavior` (so "twice as severe" is literally `amount * 2` with no
per-effect code), **and** every one of its `Change`s must be unambiguously a
penalty, **and** the doubled value must not land on a clamp that makes it
degenerate. `EffectRegistry.SCALABLE_SEVERITY_IDS`, with the per-member clamp table:

| effect | attribute | 1x → 2x | result at 2x |
|---|---|---|---|
| heavy_boots | MOVEMENT_SPEED | −0.15 → −0.30 | 0.1 → 0.07 (4.32 → 3.02 b/s) |
| brittle_bones | MAX_HEALTH | −4.0 → −8.0 | 20 → 12, six hearts; floor 1.0 |
| weak_grip | ATTACK_DAMAGE | −2.0 → −4.0 | iron sword 6.0 → 2.0 ⚑ |
| sluggish_strikes | ATTACK_SPEED | −0.20 → −0.40 | 4.0 → 2.4; floor 0.0 unreached |
| glass_jaw | FALL_DAMAGE_MULTIPLIER | +0.40 → +0.80 | 1.0 → 1.8 |
| dull_blade | BLOCK_BREAK_SPEED | −0.20 → −0.40 | 1.0 → 0.6 |
| leaden_legs | GRAVITY | +0.40 → +0.80 | 0.08 → 0.144; max 1.0 ⚑ |
| stone_feet | JUMP_STRENGTH | −0.40 → −0.80 | 0.42 → 0.084 ⚑ |

**Excluded, each for a stated reason rather than by omission:**

- **`unlucky`** — mechanically fine (`LUCK`'s floor is −1024), but −4 against −2 is
  a loot-weighting shift no player can observe. The perceptual-threshold failure
  this project has hit four times; a doubled severity nobody can feel reads as
  broken.
- **`giant_size`, `human_machinegun`** — attribute-driven but **mixed valence**.
  Doubling also doubles Giant Size's +10 hearts, −25% damage taken and +6.5 reach,
  and Human Machinegun's +90% attack speed. "Twice as severe" would make both
  *better*.
- **all 24 hook-driven curses** — their magnitude is a `static final` read by a
  mixin or a tick service, not a modifier amount, so there is **no generic doubling
  operation at all**: only twenty-four separate decisions. And several have no
  meaningful 2x even then — `exposed`'s 1.25 is already at its saturation point,
  `clumsy_digger`'s chance saturates at 2x wear, `blight_touched` is already *every*
  crop, and `loose_footing`/`nightmares`/`flamboyant`/`upside_down_camera`/
  `randomized_controls` are booleans that are already total.

⚑ **Three flagged members.** Doubled `stone_feet` leaves a jump apex near 0.06
blocks and doubled `leaden_legs` near 0.70 — neither clears anything, and the world
stays traversable only because `STEP_HEIGHT` is untouched at 0.6 so slabs and
stairs auto-step. Doubled `weak_grip` is **invisible bare-handed**, because the 1x
value already clamps that case to 0.0; the harness asserts that as the one named
exception rather than excusing it, and separately asserts the penalty IS observable
with a weapon fitted.

**The set lives in `EffectRegistry`, not in `AllInBehavior`**, and that is a
layering decision rather than taste: it is metadata *about registry entries*, and
`EffectRegistry` is deliberately free of Minecraft imports. Reaching into the
behavior package for it would pull `EffectContext` — and therefore
`MinecraftServer` — into the one file the headless harness drives everything from.

#### 1bm. The doubling is ONE multiplication, and idempotency survives it unchanged
`EffectContext` gained a `severityMultiplier()`, computed by `EntropyManager` and
passed in; `AttributeEffectBehavior.apply` multiplies every `Change` amount by it.
**One line covers every attribute curse in the registry**, which is precisely why
All In's pool is restricted to attribute-driven effects.

**It does not weaken the idempotency guarantee, and the reason is where the value
lives.** The multiplier is derived from persisted run state (`doubledEffectId`)
rather than remembered on the modifier, so every re-application after a respawn or
relog recomputes the same amount and `addOrUpdateTransientModifier` replaces by
`Identifier` exactly as it does at 1.0. Driven against real `AttributeInstance`s:
ten applications at 2.0 leave one modifier holding the doubled amount, equal to
what one application produces.

The four-argument `EffectContext` constructor delegates to a five-argument one with
`1.0`, so **every existing call site — including every harness one — is
untouched**. CLAUDE.md's "adding a field here is cheap" extension point working as
advertised.

#### 1bn. ⚑ A FORCED POOL MUST IGNORE THE ENTROPY WINDOW, OR ALL IN SILENTLY DOES NOTHING
`EffectRegistry.PoolOverride` replaces the eligibility step for one roll:
`SCALABLE_SEVERITY` (All In) and `EXTREME_TIER` (Debt Collector). **Both ignore
`eligibleAt` entirely, and for All In that is load-bearing rather than incidental**
— every member of the scalable subset is a Tier 1 curse capped at entropy 25, while
All In itself cannot be offered below 25. Honouring the window would leave the
forced pool permanently empty and the effect would do nothing, with nothing logged.

**The override narrows the pool; it does not suspend the rules.** No-repeat and
anti-stacking still run on the result in the usual priority order with the usual
fallbacks — asserted by draining the extreme tier and checking the repeat fallback
still fires. The five-argument `roll` is retained and is exactly
`PoolOverride.NONE`, asserted by seeding two identical `Random`s.

**`extremeTier(phase)` is DERIVED, not listed**: the highest `minEntropy` any
effect of that phase has, and everything sitting at it. For BAD today that is
entropy 40 — Unstable and Earthquake, plus Debt Collector itself, which no-repeat
removes. When Tier 3 lands the target moves with it and no constant goes stale.

**The flags are cleared when the marked pick is ANSWERED, not when it is rolled.**
That is what makes a forced pool survive a reroll: a player who spends Second Guess
or a banked charge gets three more cards from the same forced pool instead of
escaping back into the ordinary one. It also means an interval that opens no pick
does not burn the flag.

**Tie-break: All In outranks Debt Collector when both are armed**, and the reason is
asserted rather than merely ordered — the extreme tier contains no scalable effect,
so letting Debt Collector win would silently void All In's doubling with nothing to
show for it, whereas a Debt Collector flag that waits one more bad pick loses
nothing. The rule is "consume the flag that can still be honoured".

#### 1bo. RerollCharges are a SEPARATE resource, and the ban must be a CHECK not a reset
`rerollUsed` is untouched. `rerollCharges` is a new counter that exists whether or
not the player has ever held Second Guess; `requestReroll` became a three-line
dispatcher (`forbidden?` → `charges > 0?` → the original Second Guess body, which
is reached verbatim once charges run out and keeps its own guard, its
spend-then-refund ordering and its single `triggerPick` delegation).

**Charges are spent first, and `rerollState` reports `CHARGED` while any remain —
the two orderings must match.** A button labelled "Second Guess" that quietly
consumed a charge would name one resource and consume another. Once charges hit 0
the same button goes back to naming Second Guess, which is exactly when it becomes
true again. `RerollState` grew from three constants to five (`CHARGED`,
`FORBIDDEN`); it is sent by name, so the new constants needed no codec change.

**No Do-Overs is checked FIRST in both `rerollState` and `requestReroll`, and that
ordering IS the retroactive guarantee.** Charges banked before it was picked are
left in place and made unreachable — **not refunded, not decremented, not zeroed**.
Draining the counter would look equivalent and would destroy the run's ability to
tell "never had charges" from "had them taken", which is the exact distinction
`RerollState` exists to preserve on the Second Guess side. A run with nothing to
lose still shows no button at all.

Both charge-spending halves repeat Second Guess's ordering lesson: **the charge is
deducted before `triggerPick` builds the replacement payload**, because that
payload reads `rerollState`, and refunded if nothing opened.

`OpenChoicePayload` gained an `int rerollCharges` alongside the enum: the state
answers "which button do I draw", the count answers "what does its label say", and
an enum cannot carry a number. It is now **three adjacent ints** on that payload,
which is why the round-trip check is field by field with distinct values — 37/91/5
swapped in a way that cancels would pass a record `equals`.

#### 1bp. ⚑ BANKED ENTROPY: no-repeat makes a "second pick of the same effect" UNREACHABLE
The proposed design was "the first Banked Entropy pick adds 0 and sets a flag; a
second adds 1 and clears it", so two half-points sum to one integer. **It cannot
work, and the reason is a rule this project already has.** No-repeat is hard: an
effect picked once is removed from the pool for the rest of the run, so there is no
second Banked Entropy pick. The clearing branch is unreachable, the flag is set
forever and never read again, and what ships is "this one pick was free" with a
dead boolean persisted beside it.

**The fix is to consult the flag on EVERY pick once the effect is held** — flag
clear means +0 and set it, flag set means +1 and clear it. The arithmetic is
unchanged (still 0.5 + 0.5 with integers, no representation change); only *which*
picks participate. Net, exactly +1 per two picks, asserted at every even step over
20 picks rather than only at the end, so a carry that drifted and re-converged
could not hide.

The pick that *takes* the effect is itself free: by the time `onChoiceMade` reaches
the entropy step the id is already in `AcquiredEffects`.

> **The general rule: before designing a mechanic around "pick it again", check
> whether no-repeat permits a second pick. It does not.** This is the second time
> a design has assumed re-acquisition was reachable — and note Second Guess's
> "once" rests on a run flag for the *mirror-image* reason, that the repeat fallback
> **can** re-offer an already-taken effect once a phase's pool empties. **Neither
> direction can be assumed: no-repeat is not a guarantee that something recurs, and
> it is not a guarantee that it cannot.**

#### 1bq. ⚑ `RecordCodecBuilder.group()` TOPS OUT AT 16 FIELDS — and the run codec was at 13
Six more flat `optionalFieldOf` entries would not compile, and the failure is at
the API's edge rather than anywhere obvious. `MetaRunState` is the fix: one nested
record carrying all six, added as a single field.

**Every field is still `optionalFieldOf` with a default, and the whole record is
optional too**, defaulting to `MetaRunState.EMPTY`. That keeps the usual guarantee
in both directions — a save written before it existed has no `meta` key and loads
as a run holding no meta effects, which is exactly what it is; and a seventh flag
can be added inside the same safe way. It is built **on demand** by
`EntropyManager.meta()` rather than stored, so it cannot become a second copy of
the fields the loop actually reads.

Minecraft-import-free like `PickRecord`, so the harness round-trips it with no
bootstrap. Five of its six fields are booleans, which is exactly why that check is
field by field: a whole-record `equals` would pass on any pair of them swapped.

A doubled effect id the build no longer defines is **dropped on load**, the same
treatment an unknown id in the acquired set gets — otherwise `severityMultiplierFor`
would compare forever against a string nothing can match.

#### 1br. ⚑ HARNESS: `grantEffect` NOW CLASS-INITS EVERY BEHAVIOR, SO BOOTSTRAP MUST COME FIRST
`HarnessBootstrap.init()` used to be called by the sections that needed registry
access. `onAcquired` broke that: `grantEffect` now touches `EffectBehaviors`, which
class-inits every behavior, which class-inits `Attributes`, which touches
`BuiltInRegistries`. Reaching it before `Bootstrap.bootStrap()` **poisons
`BuiltInRegistries`' `<clinit>` with "Not bootstrapped" for the whole JVM**, and
every later section then fails with `NoClassDefFoundError` far from the cause.
`init()` is now the first line of `main()`; it is idempotent, so the sections that
call it themselves are unaffected.

**Also worth having: `Attribute` has no `toString` override.** A first draft of the
all-penalty check read `change.attribute().value().toString()`, matched
`"RangedAttribute@4a8e6e89"` against nothing, and passed vacuously for the two
attributes where *higher* is worse. Compare the `Holder` against
`Attributes.GRAVITY` / `Attributes.FALL_DAMAGE_MULTIPLIER` directly — sign alone
cannot answer "is this a penalty", since +0.40 fall damage is one and +0.15
movement speed is not.

#### 1bs. All five are META, and anti-stacking makes them near-mutually-exclusive
Stated as a known consequence rather than discovered later. `EffectCategory` has
nine values and they are a locked Part 2 invariant; META is semantically correct for
all five. But anti-stacking excludes a whole category once occupied, so holding any
one of these — **or Second Guess, Fast Learner or Slow Learner** — keeps the rest
out of the roll for the phase they share.

Anti-stacking is a **soft** rule, dropped first when the pool empties, so
collisions are reachable. In ordinary play they are close to mutually exclusive,
which means **All In banking charges for No Do-Overs to forbid will rarely assemble
by rolling.** `/entropygrant` is the supported way to test them together; it
bypasses the roll entirely while remaining the real acquisition path, and
`onAcquired` firing from it is what makes that work.

The two fixes both change locked design (a tenth category, or a category
exemption), so neither was taken unilaterally. **Open for a future session.**

#### Entropy windows, and the content gap one of them is drawn around
| effect | window | why |
|---|---|---|
| Banked Entropy | **45-60** | halving entropy gain doubles the *remaining* run, so it is worth far more at 10 than at 55. Late enough that it can extend a run's tail, never double the whole of one |
| Twin Fate | **40-50** | above the whole Tier 2 mass, so never an early- or mid-run option |
| All In | 25-50 | ordinary Tier 2; the doubled curse it marks is always a Tier 1 attribute curse |
| Debt Collector | **40-60** | forced, not chosen — see below |
| No Do-Overs | 25-55 | it removes a safety net and does nothing to the player |

**Debt Collector's window and its flag are both forced.** The extreme BAD tier is
Unstable and Earthquake, *both* `counterplay = false`, so an effect whose content is
"you will be handed one of those" cannot honestly be labelled survivable — that is
labelling the delivery rather than the thing delivered, the failure this project has
hit three times. And CLAUDE.md Part 2 forbids a `counterplay = false` effect below
entropy 40. The harness's `falseCount` check moved 2 → 3 and still asserts every one
sits at 40-60.

**Twin Fate's ceiling is drawn around a pre-existing content gap**, not around Twin
Fate: **above entropy 50 the GOOD pool collapses to Glass Cannon Pact alone, and
above 60 it is empty** (`NO_ELIGIBLE_EFFECTS`). A Twin Fate at 55 would be one card
of two — the default, not a highlight.

**And the structural note behind all of these: `EffectRegistry` has no rarity
weight.** The roll is a uniform shuffle of the eligible pool, so **narrowing a
window makes an effect rarer across a run but MORE likely per pick inside its
band.** The window is the only lever available. It genuinely delivers "never in the
first half of a run"; it cannot deliver "occasionally, even when eligible". If that
is ever wanted, it is a weight on `EffectDefinition`, not a narrower range.

#### Human Machinegun retuned to −0.60 alongside this batch
`ATTACK_DAMAGE_PENALTY` −0.75 → **−0.60**, i.e. damage ×0.25 → **×0.40**. Attack
speed is untouched at +0.90 (×1.90), so **net DPS is ×0.76 uniformly**.

| | speed norm→cursed | cooldown | damage norm→cursed | DPS norm→cursed |
|---|---|---|---|---|
| bare hand | 4.00 → **7.60**/s | 5.00 → **2.63** t | 1.0 → **0.40** | 4.00 → **3.04** |
| iron sword | 1.60 → **3.04**/s | 12.50 → **6.58** t | 6.0 → **2.40** | 9.60 → **7.30** |
| netherite axe | 1.00 → **1.90**/s | 20.00 → **10.53** t | 10.0 → **4.00** | 10.00 → **7.60** |

**The retune is much larger than the input constant suggests**, which is the part
worth recording: the damage *factor* rose by 60% of itself, so the DPS penalty went
from **−52.5% to −24%**. It stays BAD, but the phase now rests on a quarter of the
player's damage output rather than on more than half of it, and it is the mildest
damage curse in the registry. The lever if it reads as doing nothing is
`ATTACK_DAMAGE_PENALTY` alone; the two factors are independent terms in one product.

Three corrections shipped with it, each a stale statement rather than a bug:
the description said "a quarter as much" and now says two fifths (a card that
outlives its constant is the 1k/1q/1s failure in miniature); the javadoc table's
bare-hand cooldown said `20 → 2.63` where normal is **5.00**; and the Glass Cannon
Pact composition line read `(6.0 + 0.5) × 0.25 = 1.625`, which contradicts **1bb**
in the same file — the `BASE` term is +50% of the weapon-inclusive total, so an iron
sword under both is `(1.0 + 5.0) × 1.5 × 0.40 = 3.60`.

---

### The Tier 3/4 batch — 42 effects for entropy 61-100, and no new mixin
Registry is now **114 effects (56 GOOD / 58 BAD)**. Tier 3 is 61-100, Tier 4 is 81-100 and is *added* to Tier 3
rather than replacing it, so no window closes before the cap. **Nothing here has been observed in game.**

#### The four shapes, and why none of them is a mixin
| shape | count | examples |
|---|---|---|
| `AttributeEffectBehavior` | 23 | Titan Hide, Executioner, Crushing Gravity, Last Thread |
| `HookEffectBehavior`, a term on an existing `EffectHooks` multiplier | 6 | Paper Skin, Juggernaut, Starving, Bottomless Stomach, Prodigy, Forgetful |
| `StatusEffectBehavior` (new) | 12 | Night Eyes, Stoneskin, Marked, Venom |
| `HookEffectBehavior` + tick service | 1 | Sunburn |

The choice was deliberate. An attribute or a real `MobEffectInstance` cannot apply cleanly and never fire, which is
this project's most expensive failure mode.

#### Values on a plain player (all asserted against real `AttributeInstance`s)
| effect | change | result |
|---|---|---|
| Titan Hide | `MAX_HEALTH` +20 `ADD_VALUE` | 40 |
| Adamant Plating | `ARMOR` +10, `ARMOR_TOUGHNESS` +6 | 10 / 6 |
| Executioner / Apex Predator | `ATTACK_DAMAGE` x2 / x3 (+`ATTACK_SPEED` x1.5) | x6 together |
| Blur / Stormstride | `MOVEMENT_SPEED` x1.4 / x1.8 | walking 6.04 / 7.77 b/s |
| Long Arm / Short Arms | reach +3 / -2 block, -1.5 entity | 7.5 and 6.0 / 2.5 and 1.5 |
| Mountain Goat | `STEP_HEIGHT` +0.65, `SAFE_FALL_DISTANCE` +7 | 1.25 / 10 |
| Withered Frame / Last Thread | `MAX_HEALTH` x0.5 / x0.1 | 10 / 2; together 1.0 (the floor) |
| Crushing Gravity | `GRAVITY` x2 | 0.16, apex 0.77 blocks |
| Grounded | `JUMP_STRENGTH` x0 | cannot jump; `STEP_HEIGHT` untouched |
| Glass Bones | `FALL_DAMAGE_MULTIPLIER` x3, `SAFE_FALL_DISTANCE` -2 | 2-block drop 3 HP, 8-block 21 HP |
| Rusted Plating | `ARMOR` -10, `ARMOR_TOUGHNESS` -8 | diamond set 20 -> 10; naked player unchanged |
| Tinderbox | `BURNING_TIME` x4 | `LivingEntity.igniteForTicks` is `ceil(ticks x BURNING_TIME)` |

**Read player bases from the supplier.** `MOVEMENT_SPEED` is 0.1 for a player (attribute default 0.7) and
`ATTACK_DAMAGE` is 1.0 (default 2.0). The harness asserts both, per 1bc.

**Molasses' x0.6 is chosen against a threshold, not for size:** walking 2.59 b/s falls under a creeper's 2.75,
sprinting 3.37 stays over it. That is what keeps it `counterplay = true`.

#### Interactions that are deliberate
- **Salamander Blood cures Flamboyant and Sunburn.** `LivingEntity.hurtServer` refuses an `#is_fire` source while
  the entity has Fire Resistance, and that check is below `ServerPlayer.hurtServer`, where Flamboyant amplifies.
- **A zero on a hook wins.** Bottomless Stomach (x0) overrides Starving (x3); Forgetful (x0) overrides Prodigy.
- **Bottomless Stomach is narrower than "never hungry".** Natural regeneration spends food through
  `FoodData.addExhaustion` directly, which `PlayerExhaustionMixin` does not see. The Hunger effect *is* stopped: it
  spends food through `Player.causeFoodExhaustion`.
- **Mountain Goat answers every jump curse**, because none of them touches `STEP_HEIGHT`.

#### `StatusEffectBehavior`: 600 ticks, renewed every 100
Never `INFINITE_DURATION`: active effects are written to the player's NBT, so an infinite one would be a second
source of truth beside `AcquiredEffects` and would outlive the mod. The two numbers are constrained (1bt, 1bu in
CLAUDE.md): the remainder never drops below 500, clear of Night Vision's 200-tick blink and the 20-tick fade; and
both are multiples of 25 and 50, so Poison I still lands every 25 ticks and Regeneration I every 50 across a
renewal. `remove` is empty on purpose -- a blanket `removeEffect` would strip a potion's copy too. Milk buys at
most five seconds.

Vanilla facts verified for the family: Haste is +0.2 mining per level in `Player.getDestroySpeed` and +0.1
`ATTACK_SPEED` `ADD_MULTIPLIED_TOTAL` per level; Mining Fatigue is x0.3 / x0.09 / x0.0027 by amplifier, which is
why it was **not** used (level II is a 91% cut and level I duplicates Stone Hands); `BadOmenMobEffect` converts to
Raid Omen on `isVillage`, not in Peaceful and not for spectators; `InfestedMobEffect.onMobHurt` rolls
`chanceToSpawn` per hit.

#### Sunburn
`SunburnBehavior.shouldIgnite` is `Mob.isSunBurnTick` plus `burnUndead`'s helmet test as one Minecraft-free
function: `MONSTERS_BURN` environment attribute and `isBrightOutside`, `canSeeSky` at the eye, not in water, rain
or powder snow, nothing in the head slot. Two differences from a zombie, both in the player's favour: no
brightness roll, and the helmet is not worn down. Exactly 1 of the 32 input rows ignites.

#### Titan Hide's filled hearts, and every other `MAX_HEALTH` effect's (`HealthRestore`)
**The max always came back; the current health did not.** Titan Hide differs from Thick Hide only in its amount: same
base class, `ADD_VALUE`, transient, same `reapplyAll` hooks. A new `ServerPlayer` has no transient modifiers until a
hook runs, and vanilla sets its health *before* that, through `setHealth`, which clamps to `getMaxHealth()`:

| path | vanilla sets health at | our hook | Titan Hide before | after |
|---|---|---|---|---|
| death | `restoreFrom` 146-151, `setHealth(getMaxHealth())` | `AFTER_RESPAWN`, tail of `respawn` | 20/40 | 40/40 |
| End exit | `restoreFrom` 67-72, `setHealth(old.getHealth())` | same | 20/40 | as it was |
| login | `readAdditionalSaveData` 150-162 | `JOIN`, return of `placeNewPlayer` | 20/40 | as saved |
| portal | never: same entity | `AFTER_PLAYER_CHANGE_LEVEL` | unaffected | unaffected |

Thick Hide always had it too, at 20/24: two hearts that regenerate before anyone looks. Giant Size was 20/40.
**The fix is one step in the shared hook, after `reapplyAll`,** so it covers every `MAX_HEALTH` effect. It only raises,
never past the max, and a wounded player logs back in exactly as wounded. The login value is re-read with
`PlayerList.loadPlayerData`, the call vanilla's `PrepareSpawnTask` makes: the save was never wrong, only the read clamps.
The client agrees because `ServerEntity.sendDirtyEntityData` sends the player their own health and max.

`HealthRestoreChecks` drives this on a real `ServerPlayer` allocated without its constructor, which is reusable for
anything needing real attributes and `setHealth` but no level. It does not prove Fabric fires the hooks.

#### The six playtest findings (2026-12-22): `PlaytestFindingChecks`
All six suspicions were confirmed by running vanilla on a real `ServerPlayer` in a stub `ServerLevel`: real `tickEffects`,
`FoodData.tick`, `StatusEffectService` and `EffectHooks`. That stub world is reusable for anything about status effects,
health, food or XP. Options for the undecided ones are in `docs/PLAYTEST.md`, "Findings".

- **Marked: a renewed effect can feed a second one's timer.** Bad Omen converts into a 600-tick Raid Omen, and
  `MobEffectInstance.update` raises an equal-amplifier effect back to the longer duration. Renewing every 100 ticks held
  Raid Omen at 501-600 forever. `MarkedBehavior.grant` now waits while Raid Omen is present. Any future renewed effect
  that *turns into* something needs the same question asked. A running raid still absorbs further omens, up to level 5.
- **Venom cannot kill: `EffectHooks.survivableVenom`.** Vanilla poison is safe only because its hit is 1.0 and it checks
  for more than 1.0 health first, so any damage multiplier above 1 breaks it. The scaled hit is cut to what leaves 1 HP, never
  below vanilla's own 1.0. Poison has no damage type of its own: it is recognised as `MAGIC`, exactly 1.0, with
  `POISON` active and Venom held.
- **Venom never lets you heal: `FoodDataNaturalHealingMixin`.** Natural healing with saturation is 1 HP per 10 ticks, not
  80, and beats Poison I. The redirect answers "not hurt" at the two `isHurt` calls in `FoodData.tick`, so no food is
  spent either. Only natural healing is blocked: Second Wind slowing it is stated intent, and potions still work.
- **Spears carry `ATTACK_RANGE` (2 to 4.5), and `getAttackRangeWith` returns it instead of `ENTITY_INTERACTION_RANGE`.** Any
  entity-reach effect misses them. Unchanged, for Ian to decide.
- **Prodigy triples your own death orbs** (`min(7 x level, 100)` dropped), a net gain up to level 14. Unchanged.
- **Checking a mixin applies without playing:** `runServer` with `JAVA_TOOL_OPTIONS=-Dmixin.debug.export=true` and no accepted
  EULA exits by itself and leaves the transformed classes in `run/.mixin.out`. Only classes loaded by then appear.
  Both handlers above were seen in place that way. That is "applied", not "fired".

#### Tier 4 and Debt Collector
`extremeTier(BAD)` is now Last Thread and Venom. Both are `counterplay = false`; the harness check that every such
effect sat at 40-60 now asserts the invariant behind it (none below 40). Debt Collector, offered at 40-60, can
therefore deliver either one 40 entropy early.

#### Open
The Tier 3/4 pools are sized for one entropy per pick. Banked Entropy is taken in essentially every run, so the
late stretch takes twice the picks and about 36 of them per run are repeat-fallback picks. See CLAUDE.md.
