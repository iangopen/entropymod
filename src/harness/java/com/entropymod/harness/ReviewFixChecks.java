package com.entropymod.harness;

import com.entropymod.entropy.EffectDefinition;
import com.entropymod.entropy.EffectPhase;
import com.entropymod.entropy.EffectRegistry;
import com.entropymod.entropy.EntropyManager;
import com.entropymod.entropy.EffectCategory;
import com.entropymod.entropy.AttributeEffectBehavior;
import com.entropymod.entropy.EffectBehaviors;
import com.entropymod.entropy.EffectHooks;
import com.entropymod.entropy.HealthRestore;
import com.entropymod.entropy.behavior.TitanHideBehavior;
import com.entropymod.entropy.behavior.EarthquakeBehavior;
import com.entropymod.entropy.behavior.FragileBehavior;
import com.entropymod.entropy.behavior.LastThreadBehavior;
import com.entropymod.entropy.behavior.PaperSkinBehavior;
import com.entropymod.entropy.behavior.SunburnBehavior;
import com.entropymod.entropy.quake.EarthquakeService;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import com.entropymod.entropy.status.SunburnService;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.entropymod.harness.Checks.check;
import static com.entropymod.harness.Checks.classReferences;
import static com.entropymod.harness.Checks.constant;
import static com.entropymod.harness.Checks.section;

/**
 * Checks for the fixes made on {@code fix/tier3-review}, one section per finding
 * of the adversarial review of the Tier 3/4 branch ({@code REVIEW-tier3.md}).
 *
 * <p>Every section drives the real shipped code. The pick-path section in
 * particular goes through {@link EntropyManager#openPick} and
 * {@link EntropyManager#commitChoice} -- the two server-free halves of the tick
 * loop's {@code triggerPick} and the client's {@code onChoiceMade} -- and NOT
 * through {@code grantEffect}, because the grant path never consumes a pool
 * override and so could not see the bug.
 */
final class ReviewFixChecks {

	private ReviewFixChecks() {}

	static void run() {
		HarnessBootstrap.init();
		metaEffectsStayArmed();
		sunburnRespawnGrace();
		tremorCannotKill();
		titanHideHealthRestore();
	}

	// =====================================================================
	// F1: Debt Collector and All In, through the real pick path.
	// =====================================================================

	/** A run loaded through the real codec at a given entropy and pick count. */
	private static EntropyManager runAt(int entropy, int pickCount, List<String> acquired) {
		JsonObject json = new JsonObject();
		json.addProperty("entropy", entropy);
		json.addProperty("pick_count", pickCount);
		json.addProperty("run_state", "IN_PROGRESS");
		JsonArray ids = new JsonArray();
		acquired.forEach(ids::add);
		json.add("acquired", ids);
		return EntropyManager.CODEC.parse(JsonOps.INSTANCE, json)
				.getOrThrow(msg -> new IllegalStateException("decode failed: " + msg));
	}

	/**
	 * Re-rolls the real pick until {@code id} is on a card. The manager's own random
	 * is unseeded, so this is bounded rather than exact; at the levels used the
	 * effect is one of fewer than 25 eligible cards and 2,000 rolls cannot plausibly
	 * all miss it.
	 */
	private static boolean openUntilOffered(EntropyManager m, String id) {
		for (int i = 0; i < 2000; i++) {
			if (m.openPick().stream().anyMatch(d -> d.id().equals(id))) {
				return true;
			}
		}
		return false;
	}

	/** Opens a GOOD pick and answers it with a non-META card, so nothing else is armed. */
	private static boolean answerPlainGoodPick(EntropyManager m) {
		for (int i = 0; i < 2000; i++) {
			List<EffectDefinition> cards = m.openPick();
			for (EffectDefinition card : cards) {
				if (card.category() != EffectCategory.META) {
					return m.commitChoice(card.id()) != null;
				}
			}
		}
		return false;
	}

	private static void metaEffectsStayArmed() {
		section("Review F1: Debt Collector and All In stay armed through the REAL pick path");

		// ---- Debt Collector ----------------------------------------------------
		EntropyManager debt = runAt(45, 1, List.of());
		check(debt.currentPhase() == EffectPhase.BAD, "setup: pick #2 at entropy 45 is a BAD pick");
		check(openUntilOffered(debt, "debt_collector"), "setup: the real roll offers Debt Collector at 45");
		check(debt.commitChoice("debt_collector") != null, "Debt Collector is taken through commitChoice");
		check(debt.isExtremeTierPending(),
				"after the pick that TAKES Debt Collector, it is still armed (extremeTierPending) -- "
						+ "the pre-fix order consumed its own flag on this same pick");

		check(answerPlainGoodPick(debt), "the next pick is GOOD and is answered");
		check(debt.isExtremeTierPending(), "...and a GOOD pick does not resolve it");

		check(debt.currentPhase() == EffectPhase.BAD, "the pick after that is BAD");
		Set<String> extreme = EffectRegistry.extremeTier(EffectPhase.BAD).stream()
				.map(EffectDefinition::id).collect(Collectors.toSet());
		List<EffectDefinition> cards = debt.openPick();
		check(!cards.isEmpty() && cards.stream().allMatch(d -> extreme.contains(d.id())),
				"the next curse's cards are all drawn from the extreme tier " + extreme + ": "
						+ cards.stream().map(EffectDefinition::id).toList());
		String drawn = cards.isEmpty() ? "" : cards.get(0).id();
		check(debt.commitChoice(drawn) != null && debt.acquired().contains(drawn),
				"the extreme curse '" + drawn + "' is taken");
		check(!debt.isExtremeTierPending(), "...and that pick resolves Debt Collector");
		check(answerPlainGoodPick(debt), "a further GOOD pick is answered");
		List<EffectDefinition> after = debt.openPick();
		check(debt.currentPhase() == EffectPhase.BAD && !after.isEmpty()
						&& after.stream().noneMatch(d -> extreme.contains(d.id())),
				"...and the curse after that is an ordinary roll at entropy " + debt.getEntropy()
						+ " again, nothing from the extreme tier: "
						+ after.stream().map(EffectDefinition::id).toList());

		// ---- All In ------------------------------------------------------------
		EntropyManager allIn = runAt(30, 1, List.of());
		check(openUntilOffered(allIn, "all_in"), "setup: the real roll offers All In at 30");
		check(allIn.commitChoice("all_in") != null, "All In is taken through commitChoice");
		check(allIn.isDoubleNextCursePending(),
				"after the pick that TAKES All In, the doubling is still armed");
		check(allIn.getDoubledEffectId().isEmpty(),
				"...and All In has NOT doubled itself (pre-fix: doubledEffectId = 'all_in')");
		check(allIn.getRerollCharges() == 2, "its two reroll charges are banked");

		check(answerPlainGoodPick(allIn), "the next pick is GOOD and is answered");
		check(allIn.isDoubleNextCursePending(), "...and a GOOD pick does not resolve it");

		List<EffectDefinition> scalable = allIn.openPick();
		check(!scalable.isEmpty() && scalable.stream()
						.allMatch(d -> EffectRegistry.SCALABLE_SEVERITY_IDS.contains(d.id())),
				"the next curse's cards are all from the scalable pool: "
						+ scalable.stream().map(EffectDefinition::id).toList());
		String doubled = scalable.isEmpty() ? "" : scalable.get(0).id();
		check(allIn.commitChoice(doubled) != null, "the scalable curse '" + doubled + "' is taken");
		check(!allIn.isDoubleNextCursePending() && allIn.getDoubledEffectId().equals(doubled),
				"...and it is the one doubled for the rest of the run (doubledEffectId = '"
						+ allIn.getDoubledEffectId() + "')");
		check(allIn.severityMultiplierFor(doubled) == 2.0,
				"...at x2.0, read through the same severityMultiplierFor every EffectContext uses");

		// ---- A repeat-fallback re-pick is not an acquisition --------------------
		// Hold every BAD effect open at the level, so the only way to offer anything
		// is the repeat fallback -- and then take the meta effect again.
		List<String> allBadAt45 = EffectRegistry.all().stream()
				.filter(d -> d.phase() == EffectPhase.BAD && d.eligibleAt(45))
				.map(EffectDefinition::id).toList();
		EntropyManager repeat = runAt(45, 1, allBadAt45);
		check(openUntilOffered(repeat, "all_in"), "setup: a drained pool at 45 re-offers All In");
		check(repeat.commitChoice("all_in") != null, "All In is re-picked through the repeat fallback");
		check(repeat.getRerollCharges() == 0 && !repeat.isDoubleNextCursePending(),
				"a re-pick of an effect already held does NOT run onAcquired again: no charges "
						+ "banked (" + repeat.getRerollCharges() + "), nothing armed");

		EntropyManager repeatDebt = runAt(45, 1, allBadAt45);
		check(openUntilOffered(repeatDebt, "debt_collector"), "setup: a drained pool re-offers Debt Collector");
		check(repeatDebt.commitChoice("debt_collector") != null, "Debt Collector is re-picked");
		check(!repeatDebt.isExtremeTierPending(),
				"...and does not re-arm -- the review's 94% Last-Thread-by-61 exposure came from this");
	}

	// =====================================================================
	// F2: Sunburn respawn grace.
	// =====================================================================

	/**
	 * The first tick on which the service would ignite a player who appears in full,
	 * dry, bare-headed daylight at tickCount 0 -- the state a daytime death respawn
	 * puts them in. Steps on the service's own cadence and runs the service's own two
	 * decisions in the service's order.
	 */
	private static int firstIgnitionAfterRespawn() {
		int cadence = (int) constant(SunburnBehavior.class, "CHECK_INTERVAL_TICKS");
		for (int tick = 0; tick <= 24_000; tick += cadence) {
			if (SunburnBehavior.inRespawnGrace(tick)) {
				continue;
			}
			if (SunburnBehavior.shouldIgnite(true, true, false, false, false)) {
				return tick;
			}
		}
		return -1;
	}

	private static void sunburnRespawnGrace() {
		section("Review F2: Sunburn leaves a freshly respawned player alone for 30 seconds");

		check((int) constant(SunburnBehavior.class, "RESPAWN_GRACE_TICKS") == 600,
				"RESPAWN_GRACE_TICKS is 600 ticks = 30 s, a named constant read by reflection");
		check(SunburnBehavior.inRespawnGrace(0), "tick 0 of a new player entity is inside the grace");
		check(SunburnBehavior.inRespawnGrace(599), "...and so is tick 599");
		check(!SunburnBehavior.inRespawnGrace(600), "...and tick 600 is not: the grace is exactly 30 s");

		int first = firstIgnitionAfterRespawn();
		check(first == 600,
				"a player respawned into noon sun, dry and bare-headed, is first set alight at tick "
						+ first + " (30 s), not on the first check -- the death loop needed tick 0");
		check(SunburnBehavior.shouldIgnite(true, true, false, false, false),
				"...and the burn rule itself is unchanged: after the grace the same player burns, "
						+ "so Sunburn + Flamboyant still kills on the first exposure");

		check(classReferences(SunburnService.class, "inRespawnGrace"),
				"the service consults inRespawnGrace");
		check(classReferences(SunburnService.class, "tickCount"),
				"...with the player's Entity.tickCount, which a respawn and a join both reset to 0 "
						+ "(a new ServerPlayer; javap: only ServerLevel's tick paths ever write it)");
	}

	// =====================================================================
	// F3: Earthquake + Last Thread.
	// =====================================================================

	/**
	 * An attribute's value on a player-based instance carrying these effects' real
	 * modifiers, exactly as {@code AttributeEffectBehavior} adds them.
	 */
	static double playerValueWith(Holder<Attribute> attribute, String... effects) {
		AttributeInstance instance = new AttributeInstance(attribute, a -> { });
		instance.setBaseValue(DefaultAttributes.getSupplier(EntityType.PLAYER).getBaseValue(attribute));
		for (String effect : effects) {
			AttributeEffectBehavior behavior = (AttributeEffectBehavior) EffectBehaviors.get(effect);
			for (AttributeEffectBehavior.Change change : behavior.changes()) {
				if (change.attribute().equals(attribute)) {
					instance.addOrUpdateTransientModifier(new AttributeModifier(
							AttributeEffectBehavior.modifierId(effect), change.amount(), change.operation()));
				}
			}
		}
		return instance.getValue();
	}

	/**
	 * Health after one whole tremor: every hit in {@code DAMAGE_TICKS}, each through
	 * the service's own cap, then multiplied as {@code LivingEntityDamageMixin} does.
	 * Armour and enchantments are bypassed by the damage type, so nothing else applies.
	 */
	private static double healthAfterTremor(float health, float multiplier) {
		for (int tick : EarthquakeBehavior.DAMAGE_TICKS) {
			if (!EarthquakeBehavior.isDamageTick(tick)) {
				continue;
			}
			float amount = EarthquakeBehavior.tremorDamage(health, multiplier);
			if (amount <= 0f) {
				continue;
			}
			health -= amount * multiplier;
		}
		return health;
	}

	private static void tremorCannotKill() {
		section("Review F3: a tremor cannot kill -- Last Thread + Paper Skin + Fragile survives one");

		float maxHealth = (float) playerValueWith(Attributes.MAX_HEALTH, LastThreadBehavior.ID);
		check(Math.abs(maxHealth - 2.0f) < 1e-6,
				"Last Thread leaves 2.0 max health, read off a real player AttributeInstance (" + maxHealth + ")");

		// damageTakenMultiplier needs a live server to find the run, so its product is
		// rebuilt here from the same shipped constants, read by reflection.
		float multiplier = (float) (constant(PaperSkinBehavior.class, "MULTIPLIER")
				* constant(FragileBehavior.class, "MULTIPLIER"));
		check(Math.abs(multiplier - 2.5f) < 1e-6, "Paper Skin x Fragile = x" + multiplier);
		check(EarthquakeBehavior.TREMOR_DAMAGE * multiplier >= maxHealth,
				"the scenario is genuinely lethal uncapped: one hit is "
						+ (EarthquakeBehavior.TREMOR_DAMAGE * multiplier) + " against " + maxHealth + " HP");

		double after = healthAfterTremor(maxHealth, multiplier);
		check(after > 0.0,
				"a FULL-HEALTH player (2.0) holding Last Thread, Paper Skin and Fragile survives one "
						+ "whole tremor (both hits), ending at " + after + " HP");
		check(Math.abs(after - EarthquakeBehavior.TREMOR_HEALTH_FLOOR) < 1e-5,
				"...at exactly the half-heart floor: the first hit still lands, for as much as it can");
		check(healthAfterTremor(EarthquakeBehavior.TREMOR_HEALTH_FLOOR, multiplier)
						== EarthquakeBehavior.TREMOR_HEALTH_FLOOR,
				"...and the next tremor at half a heart takes nothing, rather than finishing them");

		boolean neverKills = true;
		for (float health = 0.25f; health <= 40f; health += 0.25f) {
			for (float m = 0.1f; m <= 10f; m += 0.05f) {
				neverKills &= healthAfterTremor(health, m) > 0.0;
			}
		}
		check(neverKills, "no health from 0.25 to 40 and no damage-taken product from x0.1 to x10 dies to a tremor");

		check(EarthquakeBehavior.tremorDamage(20f, 1f) == EarthquakeBehavior.TREMOR_DAMAGE
						&& EarthquakeBehavior.tremorDamage(20f, multiplier) == EarthquakeBehavior.TREMOR_DAMAGE
						&& EarthquakeBehavior.tremorDamage(3.5f, multiplier) == EarthquakeBehavior.TREMOR_DAMAGE,
				"a tremor that was not going to kill is unchanged: the full 1.0 is passed at 20 HP and "
						+ "at 3.5 HP under x2.5");

		check(classReferences(EarthquakeService.class, "tremorDamage")
						&& classReferences(EarthquakeService.class, "damageTakenMultiplier"),
				"the service passes tremorDamage(health, EffectHooks.damageTakenMultiplier) to hurtServer");
		check(classReferences(EffectHooks.class, "PaperSkinBehavior")
						&& classReferences(EffectHooks.class, "FragileBehavior"),
				"...and damageTakenMultiplier is the hook that holds both factors");
	}

	// =====================================================================
	// F6: Titan Hide's hearts after a relog or respawn.
	// =====================================================================

	private static void titanHideHealthRestore() {
		section("Review F6: Titan Hide's filled hearts survive relog, death respawn and End exit");

		float base = (float) playerValueWith(Attributes.MAX_HEALTH);
		float titan = (float) playerValueWith(Attributes.MAX_HEALTH, TitanHideBehavior.ID);
		check(base == 20f && titan == 40f,
				"Titan Hide raises max health 20 -> 40 on a real player AttributeInstance (" + base + " -> " + titan + ")");

		// Vanilla's own clamp, as javap shows it: Health is set at readAdditionalSaveData
		// 150-162 through setHealth, against the max of that moment -- base, because the
		// transient modifier is not back until the JOIN hook.
		float saved = 40f;
		float loaded = Math.min(saved, base);
		check(loaded == 20f, "the bug: a 40/40 player is loaded at " + loaded + " before the JOIN hook runs");
		check(HealthRestore.restored(loaded, titan, saved) == 40f,
				"relog: after re-application the saved 40 is restored -> 40/40, not 20/40");
		check(HealthRestore.restored(20f, titan, 31.5f) == 31.5f,
				"relog wounded above the base: saved 31.5 comes back as 31.5");
		check(HealthRestore.restored(15f, titan, 15f) == 15f,
				"relog wounded below the base: nothing was clamped and nothing changes -- relogging never heals");

		check(HealthRestore.restored(base, titan, HealthRestore.FULL) == 40f,
				"death respawn: vanilla's 'respawn at full' (restoreFrom sets getMaxHealth() = 20) now "
						+ "means the real full, 40/40");
		check(HealthRestore.restored(base, titan, 37f) == 37f,
				"End exit (restoreFrom keeps health, clamped to 20): the old entity's 37 is restored");
		check(HealthRestore.restored(33f, titan, HealthRestore.NONE) == 33f,
				"dimension change: the same entity kept its modifiers, so health is left alone");

		check(HealthRestore.restored(2f, 2f, 40f) == 2f,
				"never past the max: under Last Thread a saved 40 restores to its 2.0 ceiling");
		check(HealthRestore.restored(2f, 2f, HealthRestore.FULL) == 2f,
				"...and a death respawn under Last Thread is still 2.0");
		check(HealthRestore.restored(18f, titan, 0f) == 18f,
				"never lowers: a saved 0 (logged out dead) changes nothing");
		check(HealthRestore.restored(18f, titan, 10f) == 18f,
				"...nor does any target below current health");

		Class<?> mod = loadWithoutInit("com.entropymod.EntropyMod");
		check(mod != null && classReferences(mod, "loadPlayerData") && classReferences(mod, "restored")
						&& classReferences(mod, "nameAndId"),
				"EntropyMod re-reads the saved Health via PlayerList.loadPlayerData(nameAndId) and applies "
						+ "HealthRestore.restored after reapplyAll");
	}

	private static Class<?> loadWithoutInit(String name) {
		try {
			return Class.forName(name, false, ReviewFixChecks.class.getClassLoader());
		} catch (ClassNotFoundException e) {
			return null;
		}
	}
}
