# CLAUDE.md — Entropy Mod

Living source of truth for this project. Read this before touching code. If you
resolve one of the open questions below, update this file in the same session —
don't let decisions live only in chat history.

## One-liner

Fabric mod for MC 26.1.2. Every interval (default 3 min), pick 1 of 3 random
Blessings, then next interval 1 of 3 random Curses, alternating forever.
Every pick = +1 Entropy. Goal: beat the Ender Dragon before Entropy hits the
cap (default 100).

---

## Repository state (verified 2026-11-14)

### Branches: two things are staged, neither has landed on main
- **`tier3/entropy-61-100` is the newest work.** It is `merge/lineage-into-main` (`6317c08`) plus the Tier 3/4
  session: 42 effects for entropy 61-100, a firing probe on every mixin handler, and the harness checks for both.
  It is pushed. **It has not been played.**
- **`merge/lineage-into-main` is unchanged** and still holds the 31-branch lineage merged onto `main`
  (`a4b5826` + merge commit `460a615`). **`main` itself is untouched and still holds the early skeleton** until the
  owner tests in game and fast-forwards it. The branch map and ancestry proof are in `docs/history.md`.
- **Merge order is the owner's call.** `tier3/entropy-61-100` contains `merge/lineage-into-main`, so fast-forwarding
  `main` to the Tier 3 branch lands both; fast-forwarding to the merge branch lands only the lineage.
- **`run-lifecycle-ended` contains every older branch.** All 30 feature branches are ancestors of it.

### Build and harness, 2026-11-14 (both actually run this session)
| | Baseline, `merge/lineage-into-main` | `tier3/entropy-61-100` |
|---|---|---|
| `gradlew build` | BUILD SUCCESSFUL | BUILD SUCCESSFUL |
| `gradlew harness` | **2470 passed, 0 failed** | **3527 passed, 0 failed** |

The baseline matches the 2026-11-02 figure, so that number is now re-confirmed rather than inherited. Six existing
assertions were changed on the Tier 3 branch, all of them pins on the old shape of the registry ("the extreme BAD
tier is Unstable and Earthquake", "every `counterplay = false` effect sits at 40-60"). Each now asserts the
invariant it was protecting -- nothing without counterplay below entropy 40 -- and the three Tier 2 members are
still checked at 40-60 by name.

### Effect inventory and CI
- **`docs/EFFECTS.md`** lists every registered effect and is the playtest checklist. It is generated from
  `EffectRegistry`: run `./gradlew effectsDoc` after adding or changing an effect. Only the last column,
  "In-game tested", is edited by hand, and regenerating keeps it. The coverage tables at its top show the
  gaps by phase, entropy band and category. **The harness fails if the file is stale**, so commit the regenerated
  file with the effect. That check reads git history, so it needs a full clone.
- **`docs/PLAYTEST.md`** has a concrete in-game check for each untested effect.
- **The guide's six findings are settled** (`PlaytestFindingChecks`): three fixed, the rest are options for Ian in its Findings section.
- **CI** (`.github/workflows/ci.yml`) runs `build` and `harness` on every push and pull request. **It does not
  replace in-game testing**: it never launches Minecraft, so green says nothing about mixins firing or effects
  working in play.
- **Releases** (`.github/workflows/release.yml`): pushing a tag `v<mod_version>` builds, runs the harness and creates a
  **draft** release with the jar; Ian publishes it. A manual run only uploads the jar as an artifact.

### What is verified, and what is waiting on the play-test
**Verified headlessly, on this branch:**
- **The stall at 61 is gone.** `Tier3Checks.walkEveryLevel` walks entropy 0 to 99 and asserts both phases have a
  non-empty pool and a non-empty roll at every level (200 checks), and asserts that with the 42 new effects taken
  back out the pool is empty from 61 to 99 -- the regression, driven rather than described.
- **Whole runs reach the cap.** 800 simulated runs through the real `EffectRegistry.roll` and `AcquiredEffects`,
  none stalls. `triggerPick` itself is not called: its last line sends a packet.
- Every new attribute effect's value on a real player-based `AttributeInstance`, idempotency, removal, and the
  stacks that could land on a dangerous clamp. The status family's refresh cadence against vanilla's own
  `shouldApplyEffectTickThisTick`. Sunburn's 32-row decision table. All 42 through the real persistence codec.

**NOT verified -- needs a real game session:**
- **None of the 42 new effects has been observed in game.** Build plus harness only.
- **No mixin handler has been observed to fire.** The probes are wired and the harness proves each handler *reports*
  when it runs; it cannot prove one runs, because the harness does not run the Mixin transformer. `/entropymixins`
  and the `[mixin-probe] FIRED` log lines are the evidence, and they exist only after a `runClient`.
- The older in-game record is unchanged: the `entropy-effects` skill records in-game reports for Heavy Footsteps,
  Magnetic Boots, Second Guess, Slippery Grip, Double Jump, Unstable, Creeper Magnet, The Entourage, The Audience
  and Earthquake, each a bug found in play and then fixed. The other 62 pre-existing effects have no recorded
  in-game observation.

**Three things this session found that are real and still open:**
- **Banked Entropy is taken in essentially every run** (400 of 400 simulated). The GOOD pool at entropy 51-60 is
  exactly Glass Cannon Pact and Banked Entropy, and a run makes about five GOOD picks there. This is pre-existing
  and was not changed (rebalancing existing effects was out of scope).
- **So the 61-100 stretch takes about twice the picks, and the Tier 3/4 pools drain.** A real run makes 146-154
  picks to reach 100, and an average of **36 picks from 61 up are repeat-fallback picks** -- cards the player
  already holds. Never a stall. With Banked Entropy never offered the same runs take exactly 100 picks and hit the
  fallback zero times, so the content is sized for one entropy per pick and not for half. Fixes, none taken: move
  Banked Entropy's window, add roughly 20 more effects per phase, or change the repeat-fallback policy (Open
  Question 6).
- **Debt Collector now delivers a Tier 4 curse.** `extremeTier(BAD)` is derived, so it moved from Unstable and
  Earthquake to Last Thread and Venom exactly as its javadoc said it would. Debt Collector is offered at 40-60, so
  it can hand over a one-heart or permanent-poison curse 40 entropy early. It was already `counterplay = false`.

### History rewrite and restore
- **History rewritten 2026-11-02.** Committed `build/`, `run/`, `.gradle/`, `.idea/` and `logs/` were
  removed from every commit with `git filter-repo`, and the result was force-pushed with per-branch leases,
  atomically. All 64 commits and 31 branches were kept, with authors and dates intact. Every commit hash changed.
  A fresh clone is about 1.2 MiB (it was 196 MB) and passes `git fsck --full`. `.gitignore` (on `main`) keeps
  build, run and IDE output out from now on.
- **The repo is clean.** No secrets, keys, personal paths or build output in history (scanned before the push).
  Dependabot alerts, secret scanning and push protection are on.
- **Any clone made before 2026-11-02 is old history. Don't push from it, and don't pull it into a new clone.**
  Re-clone instead. The old local clone is `C:\devwork\github projects\entropymod-old`, with its push URL disabled.
- PR #1 (Spagles) was closed by the rewrite. Its 3 commits are saved as patches in
  `C:\devwork\backups\entropymod-2026-10-25\pr1-spagles-patches\` (apply with `git am -3`).
- Steps for restoring the pre-rewrite history are in `docs/history.md`, "Restoring the pre-rewrite history".

---

## Part 1: Core architecture — the rules that hold everywhere

*(Per-component status and known gaps moved to the `entropy-design` skill.
Per-effect implementation findings moved to the `entropy-effects` skill.)*

### Effect execution — BUILT, and now with real content
Picking an effect routes through a per-effect class in
`com.entropymod.entropy.behavior`. **As of the permanent-effects session these
are no longer stubs** — all 20 Tier 1 effects change real game state.

**Adding a new effect is exactly three things, and nothing else:**

1. one `register(...)` line in `EffectRegistry`
2. one new class in `com.entropymod.entropy.behavior`
3. one `register(...)` line in `EffectBehaviors`

Most new effects should extend `AttributeEffectBehavior` and be ~10 lines. If a
new effect makes you edit a fourth file, that's a signal the abstraction is
missing something; fix the abstraction rather than the caller.

**There are four behavior shapes, and a new effect should be one of them:**
`AttributeEffectBehavior` (a modifier), `HookEffectBehavior` (membership in the
acquired set is the effect; a mixin or a service reads it), **`StatusEffectBehavior`**
(a real vanilla `MobEffectInstance`, granted for 600 ticks and renewed every 100 by
`StatusEffectService` -- never infinite, because active effects live in the player's
NBT and an infinite one would be a second source of truth beside `AcquiredEffects`),
or a direct `EffectBehavior` for the few with one-shot world state. `StatusEffectService`
finds its effects by type, so a new status effect is still exactly the three steps.
A hook effect that only adds a term to an existing `EffectHooks` multiplier does
edit `EffectHooks` -- that is the hook's own door, not a fourth file.

**Two optional hooks on `EffectBehavior` exist for effects whose content is a
change to the PICK LOOP rather than to the player.** Both default to doing
nothing, so every effect written before them is unaffected and the three-things
rule still holds:

- `expandGrant(offeredIds, chosenId)` — "one card was clicked; which effects does
  this pick grant?" Called before anything is acquired, so no-repeat,
  anti-stacking, history and `apply` all then run uniformly over a list. Twin
  Fate is the only user. **The pick still costs exactly 1 entropy and 1 pick.**
- `onAcquired(EntropyManager)` — "this effect just joined the run; arm whatever it
  arms." **Not `apply`**, and the distinction is load-bearing: `apply` runs again
  on every respawn, and "bank two reroll charges" is not idempotent. This runs
  exactly once per effect per run, from `onChoiceMade` **and** `/entropygrant`.

They are deliberately not a central switch on effect id in `EntropyManager` —
that would be the fourth-file edit this section warns about. See the
`entropy-effects` skill, "The Tier 2 META batch", for the full architecture,
including why `EffectRegistry.SCALABLE_SEVERITY_IDS` is only eight effects and
why a design built on "pick it again" cannot work under no-repeat.

- `EffectBehavior` — `apply(EffectContext)` / `remove(EffectContext)`. Per
  Open Question 9 this is option (b), one class per effect, not a big switch.
- `EffectContext` — wraps the server, the `EffectDefinition`, **a specific
  target `ServerPlayer`**, and a `Reason` (`PICKED` vs `REAPPLIED`). The target
  is not optional: re-application happens one player at a time, and the old
  "first player in the list" shortcut would have buffed the wrong player the
  moment a second one existed.
- `EffectBehaviors` — id → behavior map. Ids are matched to `EffectRegistry` by
  **string**, which the compiler cannot check, so each behavior exposes an `ID`
  constant that both files use, and `validate()` reports both directions of
  mismatch at init.

**`apply` MUST be idempotent.** This is the most important rule in the codebase
now and the easiest to break. `apply` runs once on the pick and then *again on
every respawn, rejoin and dimension change* — an unbounded number of times.
`AttributeEffectBehavior` gets this right via `addOrUpdateTransientModifier`;
see the `entropy-mappings` skill for why `addTransientModifier` is the trap.

### Permanent effects — the architecture shift, and why
**Every effect is permanent. `EffectDefinition` has no duration field at all.**

It used to have `durationTicks`, an int whose value encoded three different
lifetimes: `0` = fire once and never track, `-1` = until the next interval,
`>0` = a tick countdown. That was replaced rather than extended, because an
overloaded magic number cannot tell you which of its meanings is in play at the
point you read it, and every consumer had to branch on all three.

**If temporary effects ever return, they must not return as an int.** Add a
`sealed interface EffectDuration` with `Permanent` and `Ticks(int)` cases so the
compiler forces every call site to handle both. This is written into
`EffectDefinition`'s javadoc as well.

What this deleted, rather than left unreachable:
- `ActiveEffect` — the entire class. Its only job was holding `remainingTicks`
  and the interval-scoped flag.
- `ActiveEffectTracker.tickAndCollectExpired()` and `expireIntervalScoped()`.
- The expiry pass in `EntropyManager.tick()`, which is back to just counting.
- `EffectContext.announceApply()/announceRemove()` — the stub-era scaffolding.
  The pick announcement moved to `EntropyManager`, because it is a statement
  about the *run* ("you chose this"), and behaviors now also run on every
  respawn where announcing would be pure spam.

`ActiveEffectTracker` became **`AcquiredEffects`** — renamed because "tracker"
described countdown machinery that no longer exists. It is an insertion-ordered
`LinkedHashSet<String>` of effect ids and nothing more.

**The important consequence: three concerns collapsed into one set.** With
permanence, "currently active", "already picked", and "which categories are
occupied" are the same fact. They were three separate things under the old
model and are now one, which means they cannot drift apart. Do not reintroduce a
second set for any of them.

### Persistence — BUILT (was: "not built")
`EntropyManager` **is** a `SavedData`, stored on the overworld's
`SavedDataStorage`. This replaced the in-memory
`WeakHashMap<MinecraftServer, EntropyManager>`.

This became mandatory, not nice-to-have, the moment effects became permanent: in
singleplayer, quitting to the title screen stops the integrated server, so
without it every acquired effect and the entire run vanished on a trip through
the main menu. "Effects survive logout/login" cannot be delivered by
re-application alone if the list of what to re-apply is gone.

- Persisted: entropy, pick count, game-over, cap, interval, the acquired-effect
  ids, and the full pick history.
- **Not** persisted, deliberately: `tickCounter` (a saved partial countdown
  would let a player reload repeatedly to sit just below the threshold forever;
  losing at most one interval on load is the better failure) and
  `waitingOnChoice` (a pending choice cannot outlive the client answering it).
- **Every mutation must call `setDirty()`** or it is not written. That is the
  one easy-to-miss rule in the file.
- **Every codec field is `optionalFieldOf` with a default.** That is what lets a
  save from an older build load in a newer one. Adding a *required* field would
  make every existing save unloadable — don't.
- An effect id in a save that this build no longer defines is skipped with a
  warning, not a load failure.

### Re-application across death, relog and dimensions — BUILT
**Verified, not assumed:** vanilla's `ServerPlayer.restoreFrom` calls
`AttributeMap.assignPermanentModifiers` only inside an `ifeq` on its boolean
parameter, and `PlayerList.respawn` passes that parameter straight through —
`false` for a death. A death respawn also constructs a brand-new `ServerPlayer`.
So **attribute modifiers are dropped on death respawn.**

The fix is three hooks in `EntropyMod`, all calling `reapplyAll`:
`ServerPlayerEvents.JOIN`, `ServerPlayerEvents.AFTER_RESPAWN`, and
`ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL` (an ordinary portal
moves the same entity and does *not* go through respawn, so without the third
hook a trip to the Nether would quietly drop everything).

**These hooks are not a safety net — they are the only thing that puts effects
back.** Modifiers are applied *transiently*, deliberately:
`addOrReplacePermanentModifier` would write them into the player's own NBT,
making the save file a second source of truth that could disagree with
`AcquiredEffects` — including leaving orphaned buffs behind if the mod were
removed. Transient means the acquired set is the **only** truth and attributes
are derived state, rebuilt from it every time. The cost is that re-application
is mandatory; that is a good trade for an invariant that cannot drift.
**A new entity's health is clamped to the base max before these hooks run**, so the shared hook also restores it after
`reapplyAll` (`HealthRestore`). Don't restore health per effect; see `entropy-effects`, "Titan Hide's filled hearts".

### No-repeat — BUILT, and distinct from anti-stacking
These are two different rules and are easy to confuse. They are applied in
priority order in `EffectRegistry.roll`:

| | No-repeat | Anti-stacking |
|---|---|---|
| Keyed on | effect **id** | effect **category** |
| Scope | the whole run, permanently | while a category is occupied |
| Status | **hard rule**, applied first | **soft rule**, dropped first |

**No-repeat:** once an effect is picked it never appears again for the rest of
the run. Under permanence, being re-offered something you already have is
meaningless — there is nothing to refresh.

**Priority matters and is deliberate.** If both filters together empty the pool,
anti-stacking is abandoned *first* and no-repeat is kept: a second MOVEMENT
effect is a real playable outcome, a duplicate of an effect you already own is
not. Only if no-repeat *alone* empties the pool is it dropped, flagged via
`RollResult.repeatFallback()`.

**The repeat fallback is genuinely reachable today**, not theoretical: with 17
GOOD and 17 BAD effects it fires on the 18th pick of either phase — asserted
exactly, at that pick number, by the headless harness. It is a
tested path, and it is still PLACEHOLDER policy — Open Question 6 remains open,
and more content is the real fix.

A partial result (1 or 2 cards) is not a fallback and is not flagged. It is the
honest answer when the pool is that small, and it is the normal experience for
the last two picks of a phase.

### Rules from the moved sections that always apply
*(Failure modes and findings 1-2 are in `entropy-pitfalls`, debug commands and the harness in
`entropy-testing`, run lifecycle and pick history in `entropy-design`.)*

- **"The mixin applied" and "the behaviour changed" are separate claims.** A subclass may override the target
  without calling super, something downstream may re-clamp the value, or the change may be too small to notice.
  An effect is done when a value has been observed to change in game. Read `run/logs/latest.log` before forming
  a hypothesis.
- **Every new mixin handler needs a `MixinProbe` constant**, hit as its first statement.
- **When a common and a client mixin target one method, scope each to the side it is the authority for.**
- **Spawn entities only on `EffectContext.isFreshPick()`**, and through `SafeSpawn`.
- **`EntropyManager.endRun` is the only way a run ends.** `ENDED` stops the entropy loop and nothing else.
- **A debug command that fabricates data must say so in its name**, and one that tests real behaviour must call the
  real entry point. `/entropygrant <id>` is the standard way to test an effect; `/entropypreview` is fake.

## Part 2: Design invariants already locked in (don't relitigate these casually)

- Categories for anti-stacking: `MOVEMENT, SURVIVAL, TOOL, COMBAT, GEAR,
  COMPANION, UTILITY, DEBUFF, META` — max 1 active effect per category,
  **enforced by exclusion from the roll pool, not by replacement** (a
  conflicting option never appears in the three cards; picking never silently
  cancels something you already have). *Now enforced in code.*
- Effect behavior is one class per effect (`EffectBehavior` implementations in
  `com.entropymod.entropy.behavior`), never a central switch. New effect =
  new file + two registration lines, zero edits to existing code.
- **All effects are permanent.** No durations, no expiry. `EffectDefinition` has
  no duration field and must not regrow one as a magic int. (A `StatusEffectBehavior`
  grant has a duration; the *effect* does not -- it is renewed for as long as the id
  is in `AcquiredEffects`.)
- **Both phases must be selectable at every entropy from 0 to the cap.** Phase
  alternates on pick count, not entropy, and Banked Entropy decouples the two, so
  a level with only one phase available can stall. The harness walks it.
- **`EffectBehavior.apply` must be idempotent** — it runs again on every
  respawn, rejoin, and dimension change.
- **No-repeat: an effect picked once never appears again that run.** Distinct
  from anti-stacking (id vs category) and outranks it.
- **`AcquiredEffects` is the single source of truth** for what the player has —
  active set, already-picked set, and category occupancy all read from it, and
  attribute state is derived from it rather than stored alongside it.
- Phase alternates strictly GOOD → BAD → GOOD → BAD, never two of the same
  phase in a row
- Bad effects below entropy 40 must be counterplay-survivable (no
  unavoidable-death effects until later tiers)
- Picking is mandatory — no way to dismiss/skip a pick without choosing
- Fabric is the confirmed loader choice (not Forge/NeoForge/CurseForge —
  CurseForge is a distribution platform, not a loader)
- Effects are data-driven (`EffectDefinition` records), never hardcoded into
  the timer/GUI/networking layer

---


---

## Where the rest of this document lives

This file used to carry every verified finding inline and had grown past the size
where Claude Code warns about a single memory file. The material was **moved, not
deleted** — it now loads on demand instead of in every session.

| Skill | Load it when | What's in it |
|---|---|---|
| `entropy-pitfalls` | **Writing or debugging any mixin, tick service, entity spawn, attribute or status effect**; something builds green but does nothing in game | The mixin failure modes, `MixinProbe`, and the numbered findings (1, 1b-1bv, 2) |
| `entropy-testing` | Testing an effect; changing a debug command, harness check, payload or codec | Which debug commands are real and which are fake, and what the harness can and cannot prove |
| `entropy-effects` | Implementing, tuning, renaming or debugging a specific effect; **writing any new mixin**; **spawning any entity** | Attribute clamps and floors, the javap-verified mixin target table, the `@Shadow` crash trap, Frost Walker's data-driven finding, `SafeSpawn`/`SpawnSchedule` (the shared groundwork every spawn-based effect must reuse), and the full derivation behind every shipped effect's constants |
| `entropy-design` | Planning what to build next, deciding scope, resolving an open question | Per-component status and gaps, the run lifecycle and its architecture, pick history, the three paths to `ENDED`, and all open design questions |
| `entropy-mappings` | **Writing any Minecraft API code**; anything that won't compile; a method that "does not override" what it should | The Yarn→Mojang name table, the changed screen/HUD render pipeline, verified GUI/command/attribute signatures, and the `javap` recipe for checking a symbol against the shipped jar |

**Two things to read before you start, because they will not be loaded for you:**

- **Load `entropy-mappings` before you write Minecraft API code**, and reach for
  it rather than a tutorial the moment something won't compile. Almost every
  Minecraft snippet you'll find is written in Yarn names; this project uses
  Mojang mappings and targets a version Yarn never covered, so the tutorial is
  wrong before you start.
- **Before writing a mixin → load `entropy-pitfalls` and `entropy-effects` first.** Three traps live
  there that build green and fail at runtime: `@Shadow` does not resolve
  inherited fields (hard crash on every world launch), a subclass may override
  the method you targeted, and a value you successfully modify may be re-clamped
  downstream. Compiling proves nothing about a mixin.
