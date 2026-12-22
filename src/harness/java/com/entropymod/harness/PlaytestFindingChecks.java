package com.entropymod.harness;

import com.entropymod.command.EntropyCommands;
import com.entropymod.entropy.EffectBehaviors;
import com.entropymod.entropy.EffectContext;
import com.entropymod.entropy.EffectHooks;
import com.entropymod.entropy.EffectRegistry;
import com.entropymod.entropy.EntropyManager;
import com.entropymod.entropy.RunOutcome;
import com.entropymod.entropy.status.StatusEffectService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedPlayerList;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raids;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.entropymod.harness.Checks.check;
import static com.entropymod.harness.Checks.section;

/**
 * The six "Looks wrong on paper" findings of docs/PLAYTEST.md, settled by running vanilla rather than
 * by reading it.
 *
 * <p><b>Real:</b> {@code LivingEntity.tickEffects} and {@code addEffect}, the Bad Omen, Raid Omen,
 * Poison and Hunger effects, {@code FoodData.tick}, the XP methods, {@code Raid.absorbRaidOmen},
 * {@code getAttackRangeWith}, and this mod's {@code StatusEffectService} and {@code EffectHooks},
 * reading a real {@code EntropyManager} out of a real {@code SavedDataStorage}.
 *
 * <p><b>Stubbed:</b> the world around them ({@link StubLevel}: is this a village, is there a raid) and
 * packets. The harness does not run the Mixin transformer, so {@link StubPlayer} overrides each hooked
 * method and does there what the mixin's handler does.
 */
final class PlaytestFindingChecks {

	private static final int FIVE_MINUTES = 6000;

	static void run() {
		try {
			marked();
			venomKills();
			venomHeals();
			prodigy();
			spears();
			bottomless();
			forcePickMessage();
		} catch (Exception e) {
			e.printStackTrace(System.out);
			check(false, "the simulation could not run: " + e);
		}
	}

	// ------------------------------------------------------------------
	// 1. Marked
	// ------------------------------------------------------------------

	private static void marked() throws Exception {
		section("Finding 1, Marked: Raid Omen's countdown through vanilla's own effect tick");

		// Control: one plain Bad Omen, no renewal. This is vanilla, and it validates the stub world.
		World vanilla = new World();
		vanilla.level.village = true;
		vanilla.player.addEffect(omen());
		vanilla.run(FIVE_MINUTES, false);
		check(vanilla.level.raids.firstAt > 590 && vanilla.level.raids.firstAt < 610,
				"control: a single Bad Omen in a village raids once its 600 ticks run out (tick "
						+ vanilla.level.raids.firstAt + ")");

		// The old renewal, unconditional every 100 ticks.
		World old = new World();
		old.level.village = true;
		int lowest = Integer.MAX_VALUE;
		for (int t = 0; t < FIVE_MINUTES; t++) {
			if (t % 100 == 0) {
				old.player.addEffect(omen());
			}
			old.run(1, false);
			MobEffectInstance raidOmen = old.player.getEffect(MobEffects.RAID_OMEN);
			lowest = raidOmen == null ? lowest : Math.min(lowest, raidOmen.getDuration());
		}
		check(old.level.raids.calls == 0 && lowest >= 498,
				"CONFIRMED: renewed unconditionally, five minutes in a village start " + old.level.raids.calls
						+ " raids; Raid Omen never falls below " + lowest + " of 600");
		old.level.village = false;
		int left = old.ticks;
		for (int t = 0; t < 700; t++) {
			if (t % 100 == 0) {
				old.player.addEffect(omen());
			}
			old.run(1, false);
		}
		check(old.level.raids.calls == 1 && old.level.raids.firstAt - left <= 600,
				"...and the raid comes only after leaving, " + (old.level.raids.firstAt - left) + " ticks later");

		// What ships, through the real service.
		World now = new World("marked");
		now.level.village = true;
		now.run(710, true); // the refresh after tick 602 is the one at 700
		check(now.level.raids.calls == 1 && now.level.raids.firstAt <= 710,
				"FIXED: with StatusEffectService renewing, the raid starts while still inside, at tick "
						+ now.level.raids.firstAt);
		check(now.player.hasEffect(MobEffects.BAD_OMEN) || now.player.hasEffect(MobEffects.RAID_OMEN),
				"...and the omen is handed back afterwards, so the next village is raided too");
		now.run(FIVE_MINUTES - 710, true);
		System.out.println("  NOTE  staying put for five minutes: " + now.level.raids.calls
				+ " omens absorbed, raid at Raid Omen level " + now.level.raids.raid.getRaidOmenLevel()
				+ " (vanilla's own rule for an omen carried into a running raid; option in PLAYTEST.md)");

		World outside = new World("marked");
		outside.run(FIVE_MINUTES, true);
		check(outside.level.raids.calls == 0 && outside.player.getEffect(MobEffects.BAD_OMEN).getDuration() >= 498,
				"away from villages Bad Omen is still permanent and nothing is raided");
	}

	private static MobEffectInstance omen() {
		return new MobEffectInstance(MobEffects.BAD_OMEN, 600, 0, true, false, true);
	}

	// ------------------------------------------------------------------
	// 2 and 3. Venom
	// ------------------------------------------------------------------

	private static void venomKills() throws Exception {
		section("Finding 2, Venom: can the poison kill?");
		for (String curse : List.of("paper_skin", "fragile")) {
			World old = new World("venom", curse);
			old.player.oldDamageRule = true;
			old.player.getFoodData().setFoodLevel(10);
			old.run(2000, true);
			check(old.player.getHealth() <= 0f,
					"CONFIRMED: Venom + " + curse + " under the plain multiplier ends at " + old.player.getHealth() + " HP");
		}
		for (List<String> held : List.of(List.of("venom"), List.of("venom", "paper_skin"), List.of("venom", "fragile"),
				List.of("venom", "paper_skin", "fragile"))) {
			// Every starting health in eighths, so the last hit lands on every fraction.
			float worst = Float.MAX_VALUE;
			for (float start = 0.125f; start <= 20f; start += 0.125f) {
				World now = new World(held.toArray(String[]::new));
				now.player.getFoodData().setFoodLevel(10);
				now.player.setHealth(start);
				now.run(700, true);
				worst = Math.min(worst, now.player.getHealth());
			}
			check(worst > 0f, "FIXED: " + held + " never kills from any of 160 starting healths (lowest " + worst + ")");
		}
		World paper = new World("venom", "paper_skin");
		DamageSource magic = paper.level.damageSources().magic();
		DamageSource generic = paper.level.damageSources.generic;
		check(hit(paper.player, magic, 1f, 20f) == 18f, "Paper Skin still doubles the poison while there is health to lose");
		check(hit(paper.player, magic, 6f, 5f) <= 0f, "a 6-damage magic hit (Instant Damage) is not capped");
		check(hit(paper.player, generic, 1f, 2f) <= 0f, "nor is any other 1-damage source");
		World noVenom = new World("paper_skin");
		check(hit(noVenom.player, noVenom.level.damageSources().magic(), 1f, 2f) <= 0f,
				"without Venom, Paper Skin is exactly what it was");
		check(Checks.classReferences(com.entropymod.mixin.LivingEntityDamageMixin.class, "survivableVenom"),
				"LivingEntityDamageMixin calls the cap");
	}

	private static float hit(StubPlayer player, DamageSource source, float amount, float health) {
		player.setHealth(health);
		player.hurtServer(player.level(), source, amount);
		return player.getHealth();
	}

	private static void venomHeals() throws Exception {
		section("Finding 3, Venom: does a full food bar out-heal the poison?");
		World old = new World("venom");
		old.player.oldHealRule = true;
		float peak = healthPeakFrom(old, 5f);
		check(peak > 10f, "CONFIRMED: under vanilla healing, 5 HP with full food climbs to " + peak + " despite the poison");

		World now = new World("venom");
		float held = healthPeakFrom(now, 5f);
		check(held <= 5f && now.player.getHealth() == 1f,
				"FIXED: with Venom held it never rises (peak " + held + ") and settles at " + now.player.getHealth());
		check(now.player.getFoodData().getFoodLevel() == 20 && now.player.getFoodData().getSaturationLevel() == 20f,
				"...and no food is spent on healing that does not happen");

		World wind = new World("venom", "second_wind");
		wind.player.setHealth(5f);
		wind.run(100, true);
		check(wind.player.getHealth() == 3f, "Second Wind still slows it, as Venom's javadoc says: 4 lost, 2 back in 100 ticks");

		World none = new World("paper_skin");
		check(healthPeakFrom(none, 5f) == 20f, "without Venom, natural healing is untouched");
		check(Checks.classReferences(com.entropymod.mixin.FoodDataNaturalHealingMixin.class, "blocksNaturalHealing"),
				"FoodDataNaturalHealingMixin reads the hook");
	}

	private static float healthPeakFrom(World world, float start) {
		world.player.getFoodData().setFoodLevel(20);
		world.player.getFoodData().setSaturation(20f);
		world.player.setHealth(start);
		float peak = start;
		for (int t = 0; t < 1200; t++) {
			world.run(1, true);
			peak = Math.max(peak, world.player.getHealth());
		}
		return peak;
	}

	// ------------------------------------------------------------------
	// 4. Prodigy, 5. spears, 6. Bottomless Stomach: evidence only, no code change
	// ------------------------------------------------------------------

	private static void prodigy() throws Exception {
		section("Finding 4, Prodigy: dying and collecting your own orbs");
		World world = new World("prodigy");
		int lastProfit = -1;
		for (int level = 1; level <= 40; level++) {
			int before = totalPoints(world.player, level);
			int dropped = world.player.deathDrop(level);
			world.player.experienceLevel = 0;
			world.player.experienceProgress = 0f;
			world.player.giveExperiencePoints(dropped);
			int after = totalPoints(world.player, world.player.experienceLevel)
					+ Math.round(world.player.experienceProgress * world.player.getXpNeededForNextLevel());
			if (level == 5) {
				check(before == 55 && dropped == 35 && after == 105,
						"CONFIRMED: level 5 is " + before + " points, death drops " + dropped + ", collecting gives " + after);
			}
			if (after > before) {
				lastProfit = level;
			}
		}
		check(lastProfit == 14, "...and dying pays up to level " + lastProfit);
	}

	private static int totalPoints(StubPlayer player, int level) {
		int total = 0;
		for (int l = 0; l < level; l++) {
			player.experienceLevel = l;
			total += player.getXpNeededForNextLevel();
		}
		player.experienceLevel = level;
		return total;
	}

	private static void spears() throws Exception {
		section("Finding 5, Long Arm / Short Arms: the attack range vanilla uses, by weapon");
		for (String id : List.of("long_arm", "short_arms")) {
			World world = new World(id);
			EffectBehaviors.get(id).apply(new EffectContext(null, world.player, EffectRegistry.byId(id),
					EffectContext.Reason.REAPPLIED));
			float sword = world.player.getAttackRangeWith(stack(null)).effectiveMaxRange(world.player);
			// The six numbers Item.Properties.spear gives every spear.
			float spear = world.player.getAttackRangeWith(stack(new AttackRange(2f, 4.5f, 2f, 6.5f, 0.125f, 0.5f)))
					.effectiveMaxRange(world.player);
			check(sword == (id.equals("long_arm") ? 6f : 1.5f) && spear == 4.5f,
					"CONFIRMED: " + id + ": ordinary weapon reaches " + sword + ", a spear still " + spear);
		}
	}

	/** A stack carrying only ATTACK_RANGE; a normal one needs datapack-bound components (1aw). */
	private static ItemStack stack(AttackRange range) throws Exception {
		PatchedDataComponentMap components = new PatchedDataComponentMap(DataComponentMap.EMPTY);
		if (range != null) {
			components.set(DataComponents.ATTACK_RANGE, range);
		}
		ItemStack stack = HealthRestoreChecks.allocate(ItemStack.class);
		HealthRestoreChecks.set(ItemStack.class, stack, "components", components);
		HealthRestoreChecks.set(ItemStack.class, stack, "item", net.minecraft.world.item.Items.STICK.builtInRegistryHolder());
		HealthRestoreChecks.set(ItemStack.class, stack, "count", 1);
		return stack;
	}

	private static void bottomless() throws Exception {
		section("Finding 6, Bottomless Stomach: the Hunger effect");
		int[] food = new int[2];
		for (int i = 0; i < 2; i++) {
			World world = i == 0 ? new World("paper_skin") : new World("bottomless_stomach");
			world.player.getFoodData().setSaturation(0f);
			world.player.addEffect(new MobEffectInstance(MobEffects.HUNGER, 600, 5));
			world.run(600, true);
			food[i] = world.player.getFoodData().getFoodLevel();
		}
		check(food[0] < 20 && food[1] == 20,
				"CONFIRMED: 30 s of Hunger VI takes food to " + food[0] + " normally and " + food[1] + " with Bottomless Stomach");
	}

	// ------------------------------------------------------------------
	// /entropyforcepick
	// ------------------------------------------------------------------

	private static void forcePickMessage() {
		section("/entropyforcepick: what a finished run reports");
		String win = EntropyCommands.runOverMessage(RunOutcome.WIN_DRAGON);
		String loss = EntropyCommands.runOverMessage(RunOutcome.LOSS_ENTROPY_CAP);
		String unknown = EntropyCommands.runOverMessage(null);
		check(win.contains("Victory") && !win.toLowerCase().contains("cap"), "a win: " + win);
		check(loss.contains("Defeat") && loss.contains("cap"), "a loss: " + loss);
		check(unknown.contains("already over") && !unknown.contains("null") && !unknown.contains("cap"),
				"no readable outcome: " + unknown);
	}

	// ------------------------------------------------------------------
	// The stub world
	// ------------------------------------------------------------------

	/** One player in one level on one server, holding the given effects. */
	private static final class World {
		final DedicatedServer server = HealthRestoreChecks.allocate(DedicatedServer.class);
		final StubLevel level = HealthRestoreChecks.allocate(StubLevel.class);
		final StubPlayer player = HealthRestoreChecks.newPlayer(StubPlayer.class);
		int ticks;

		World(String... held) throws Exception {
			EntropyManager manager = new EntropyManager();
			for (String id : held) {
				check0(EffectRegistry.byId(id) != null, id);
				manager.acquired().add(id);
			}
			Map<SavedDataType<?>, Optional<?>> cache = new HashMap<>();
			java.lang.reflect.Field type = EntropyManager.class.getDeclaredField("TYPE");
			type.setAccessible(true);
			cache.put((SavedDataType<?>) type.get(null), Optional.of(manager));
			level.storage = HealthRestoreChecks.allocate(SavedDataStorage.class);
			HealthRestoreChecks.set(SavedDataStorage.class, level.storage, "cache", cache);
			level.server = server;
			HealthRestoreChecks.set(Level.class, level, "soundSeedGenerator", net.minecraft.util.RandomSource.create(1L));
			level.raids = HealthRestoreChecks.allocate(StubRaids.class);
			level.raids.world = this;
			level.damageSources = HealthRestoreChecks.allocate(StubDamage.class);
			level.damageSources.magic = new DamageSource(damageType(DamageTypes.MAGIC));
			level.damageSources.generic = new DamageSource(damageType(DamageTypes.GENERIC));
			level.rules = new GameRules(FeatureFlags.DEFAULT_FLAGS);

			DedicatedPlayerList players = HealthRestoreChecks.allocate(DedicatedPlayerList.class);
			HealthRestoreChecks.set(PlayerList.class, players, "players", List.of(player));
			HealthRestoreChecks.set(MinecraftServer.class, server, "playerList", players);
			HealthRestoreChecks.set(MinecraftServer.class, server, "levels", Map.of(Level.OVERWORLD, level));

			HealthRestoreChecks.set(Entity.class, player, "level", level);
			HealthRestoreChecks.set(Entity.class, player, "position", net.minecraft.world.phys.Vec3.ZERO);
			HealthRestoreChecks.set(Entity.class, player, "blockPosition", BlockPos.ZERO);
			HealthRestoreChecks.set(LivingEntity.class, player, "activeEffects",
					new HashMap<Holder<MobEffect>, MobEffectInstance>());
			HealthRestoreChecks.set(Player.class, player, "foodData", new FoodData());
			HealthRestoreChecks.set(Player.class, player, "abilities",
					new net.minecraft.world.entity.player.Abilities());
			player.setHealth(20f);
		}

		/** Vanilla's order: the player's effects, its food, then (END_SERVER_TICK) this mod's service. */
		void run(int count, boolean service) {
			for (int i = 0; i < count && player.getHealth() > 0f; i++) {
				if (service) {
					tickCount(ticks);
					StatusEffectService.tick(server);
				}
				ticks++;
				player.tickVanillaEffects();
				player.getFoodData().tick(player);
			}
		}

		private void tickCount(int value) {
			try {
				HealthRestoreChecks.set(MinecraftServer.class, server, "tickCount", value);
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		}
	}

	private static void check0(boolean condition, String id) {
		if (!condition) {
			throw new IllegalArgumentException("no such effect: " + id);
		}
	}

	private static net.minecraft.core.HolderLookup.Provider registries;

	private static Holder<net.minecraft.world.damagesource.DamageType> damageType(
			net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> key) {
		if (registries == null) {
			registries = VanillaRegistries.createLookup();
		}
		return registries.lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(key);
	}

	private static final class StubPlayer extends ServerPlayer {
		boolean oldDamageRule;
		boolean oldHealRule;

		private StubPlayer() {
			super(null, null, null, null);
		}

		void tickVanillaEffects() {
			tickEffects();
		}

		int deathDrop(int level) {
			experienceLevel = level;
			return getBaseExperienceReward(level());
		}

		/** LivingEntityDamageMixin's handler, then the health loss. Armour and Resistance only lower it. */
		@Override
		public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
			float scaled = amount * EffectHooks.damageTakenMultiplier(this);
			setHealth(getHealth() - (oldDamageRule ? scaled : EffectHooks.survivableVenom(this, source, amount, scaled)));
			return true;
		}

		/** FoodDataNaturalHealingMixin's handler: FoodData.tick is the only caller in this simulation. */
		@Override
		public boolean isHurt() {
			return super.isHurt() && (oldHealRule || !EffectHooks.blocksNaturalHealing(this));
		}

		/** PlayerExhaustionMixin's handler. */
		@Override
		public void causeFoodExhaustion(float exhaustion) {
			super.causeFoodExhaustion(exhaustion * EffectHooks.exhaustionMultiplier(this));
		}

		/** PlayerExperienceMixin's handler. */
		@Override
		public void giveExperiencePoints(int amount) {
			super.giveExperiencePoints(EffectHooks.scaleAmount(amount, EffectHooks.experienceMultiplier(this)));
		}

		@Override
		public boolean canBeAffected(MobEffectInstance effect) {
			return true;
		}

		@Override
		public boolean isSpectator() {
			return false;
		}

		@Override
		public boolean isCreative() {
			return false;
		}

		@Override
		public void increaseScore(int amount) {
		}

		// Packets and attribute refreshes.
		@Override
		protected void onEffectAdded(MobEffectInstance effect, Entity source) {
		}

		@Override
		protected void onEffectUpdated(MobEffectInstance effect, boolean refresh, Entity source) {
		}

		@Override
		protected void onEffectsRemoved(Collection<MobEffectInstance> effects) {
		}
	}

	private static final class StubLevel extends ServerLevel {
		boolean village;
		MinecraftServer server;
		SavedDataStorage storage;
		StubRaids raids;
		StubDamage damageSources;
		GameRules rules;

		private StubLevel() {
			super(null, null, null, null, null, null, false, 0L, null, false);
		}

		@Override
		public void playSeededSound(Entity except, double x, double y, double z,
				Holder<net.minecraft.sounds.SoundEvent> sound, net.minecraft.sounds.SoundSource source,
				float volume, float pitch, long seed) {
		}

		@Override
		public Difficulty getDifficulty() {
			return Difficulty.NORMAL;
		}

		@Override
		public boolean isVillage(BlockPos pos) {
			return village;
		}

		@Override
		public Raid getRaidAt(BlockPos pos) {
			return raids.raid;
		}

		@Override
		public Raids getRaids() {
			return raids;
		}

		@Override
		public MinecraftServer getServer() {
			return server;
		}

		@Override
		public SavedDataStorage getDataStorage() {
			return storage;
		}

		@Override
		public GameRules getGameRules() {
			return rules;
		}

		@Override
		public DamageSources damageSources() {
			return damageSources;
		}
	}

	/** Creates the raid without looking for a village centre; the omen is absorbed by the real Raid. */
	private static final class StubRaids extends Raids {
		World world;
		Raid raid;
		int calls;
		int firstAt;

		@Override
		public Raid createOrExtendRaid(ServerPlayer player, BlockPos pos) {
			calls++;
			if (raid == null) {
				firstAt = world.ticks;
				raid = new Raid(pos, Difficulty.NORMAL);
				try {
					// Past the first wave, so absorbing awards no stat (which needs a connection).
					HealthRestoreChecks.set(Raid.class, raid, "groupsSpawned", 1);
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
			}
			raid.absorbRaidOmen(player);
			return raid;
		}
	}

	private static final class StubDamage extends DamageSources {
		DamageSource magic;
		DamageSource generic;

		private StubDamage() {
			super(null);
		}

		@Override
		public DamageSource magic() {
			return magic;
		}
	}

	private PlaytestFindingChecks() {}
}
