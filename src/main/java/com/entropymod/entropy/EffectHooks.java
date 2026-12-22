package com.entropymod.entropy;

import com.entropymod.EntropyMod;
import com.entropymod.entropy.behavior.BadReputationBehavior;
import com.entropymod.entropy.behavior.BottomlessStomachBehavior;
import com.entropymod.entropy.behavior.ForgetfulBehavior;
import com.entropymod.entropy.behavior.JuggernautBehavior;
import com.entropymod.entropy.behavior.PaperSkinBehavior;
import com.entropymod.entropy.behavior.ProdigyBehavior;
import com.entropymod.entropy.behavior.StarvingBehavior;
import com.entropymod.entropy.behavior.BehemothGauntletsBehavior;
import com.entropymod.entropy.behavior.ButterfingersExtremeBehavior;
import com.entropymod.entropy.behavior.BeastWhispererBehavior;
import com.entropymod.entropy.behavior.BeastWrathBehavior;
import com.entropymod.entropy.behavior.ClumsyDiggerBehavior;
import com.entropymod.entropy.behavior.CrouchInvincibilityBehavior;
import com.entropymod.entropy.behavior.EarthquakeBehavior;
import com.entropymod.entropy.behavior.FlamboyantBehavior;
import com.entropymod.entropy.behavior.GluttonBehavior;
import com.entropymod.entropy.behavior.LethalHookBehavior;
import com.entropymod.entropy.behavior.LooseFootingBehavior;
import com.entropymod.entropy.behavior.NightmaresBehavior;
import com.entropymod.entropy.behavior.SlickBehavior;
import com.entropymod.entropy.quake.EarthquakeService;
import com.entropymod.entropy.behavior.SlashedPocketsBehavior;
import com.entropymod.entropy.behavior.GreenThumbBehavior;
import com.entropymod.entropy.behavior.LeakyPocketsBehavior;
import com.entropymod.entropy.behavior.FastLearnerBehavior;
import com.entropymod.entropy.behavior.FragileBehavior;
import com.entropymod.entropy.behavior.GiantSizeBehavior;
import com.entropymod.entropy.behavior.FrostWalkerInnateBehavior;
import com.entropymod.entropy.behavior.GrowlingStomachBehavior;
import com.entropymod.entropy.behavior.ExposedBehavior;
import com.entropymod.entropy.behavior.IronSkinBehavior;
import com.entropymod.entropy.behavior.IronStomachBehavior;
import com.entropymod.entropy.behavior.IronWillBehavior;
import com.entropymod.entropy.behavior.PhoenixChamberedHeartBehavior;
import com.entropymod.entropy.behavior.SlipperyGripBehavior;
import com.entropymod.entropy.behavior.SlowLearnerBehavior;
import com.entropymod.entropy.behavior.VampireRulesBehavior;
import com.entropymod.entropy.behavior.VenomBehavior;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.entropymod.entropy.behavior.ReverseMidasBehavior;
import com.entropymod.entropy.block.ReverseMidasBlocks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The single door between the mixins and the run state. Every hook-driven effect
 * is a multiplier looked up here.
 *
 * <p>Mixins are the most fragile code in the project, so they are kept to one
 * line each: compute nothing, decide nothing, just multiply by what this returns.
 * All the "does this player have that effect" logic lives here where it is
 * ordinary readable Java.
 *
 * <p><b>Always returns a usable multiplier, never throws, never returns null.</b>
 * A mixin runs inside vanilla's own call stack; an exception thrown from one
 * takes the server down with a stack trace that blames Minecraft rather than
 * this mod. Every path here falls back to {@code 1.0f} (no change).
 *
 * <p><b>Client-side calls return 1.0f.</b> The acquired-effect set only exists
 * on the server, and {@code player.level()} is a {@code ClientLevel} on the
 * client, so the {@code instanceof ServerLevel} check below is what makes these
 * safe to call from a mixin that runs on both sides. The three effects routed
 * through here are all server-authoritative (hunger, damage, XP), so nothing is
 * lost by the client seeing 1.0.
 */
public final class EffectHooks {

	/** Scales hunger drain. Read by the Player.causeFoodExhaustion mixin. */
	public static float exhaustionMultiplier(Player player) {
		AcquiredEffects acquired = acquired(player);
		if (acquired == null) {
			return 1.0f;
		}
		float multiplier = 1.0f;
		if (acquired.contains(IronStomachBehavior.ID)) {
			multiplier *= IronStomachBehavior.MULTIPLIER;
		}
		if (acquired.contains(GrowlingStomachBehavior.ID)) {
			multiplier *= GrowlingStomachBehavior.MULTIPLIER;
		}
		// Tier 3. Same door, same product: Starving triples the cost and Bottomless
		// Stomach multiplies it by zero, so holding both is zero -- the blessing wins,
		// and that falls out of the arithmetic rather than out of a priority rule.
		if (acquired.contains(StarvingBehavior.ID)) {
			multiplier *= StarvingBehavior.MULTIPLIER;
		}
		if (acquired.contains(BottomlessStomachBehavior.ID)) {
			multiplier *= BottomlessStomachBehavior.MULTIPLIER;
		}
		return multiplier;
	}

	/** Scales incoming damage. Read by the LivingEntity.hurtServer mixin. */
	public static float damageTakenMultiplier(Player player) {
		AcquiredEffects acquired = acquired(player);
		if (acquired == null) {
			return 1.0f;
		}
		float multiplier = 1.0f;
		if (acquired.contains(IronSkinBehavior.ID)) {
			multiplier *= IronSkinBehavior.MULTIPLIER;
		}
		if (acquired.contains(FragileBehavior.ID)) {
			multiplier *= FragileBehavior.MULTIPLIER;
		}
		// Giant Size rides the SAME hook rather than getting its own -- one door
		// between the damage mixin and the run state, so three effects compose
		// multiplicatively instead of three mechanisms racing to clamp one number.
		if (acquired.contains(GiantSizeBehavior.ID)) {
			multiplier *= GiantSizeBehavior.DAMAGE_MULTIPLIER;
		}
		// Tier 3/4, on the same hook for the same reason. Every factor is positive,
		// so the product can never reach zero whatever a run has stacked.
		if (acquired.contains(PaperSkinBehavior.ID)) {
			multiplier *= PaperSkinBehavior.MULTIPLIER;
		}
		if (acquired.contains(JuggernautBehavior.ID)) {
			multiplier *= JuggernautBehavior.MULTIPLIER;
		}
		return multiplier;
	}

	/**
	 * Keeps Venom's promise that it cannot kill, whatever damage multiplier is held.
	 * Read by the LivingEntity.hurtServer mixin, after {@link #damageTakenMultiplier}.
	 *
	 * <p>Vanilla's poison is safe only because it deals 1.0 and checks for health above
	 * 1.0 first; Paper Skin turns that same hit into 2.0. Vanilla poison has no damage
	 * type of its own, so the hit is recognised as unattributed magic of exactly that
	 * size, which leaves Instant Damage and every attacker's magic uncapped.
	 */
	public static float survivableVenom(Player player, DamageSource source, float amount, float scaled) {
		if (amount != VenomBehavior.POISON_DAMAGE || source == null || !source.is(DamageTypes.MAGIC)
				|| !player.hasEffect(MobEffects.POISON)) {
			return scaled;
		}
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(VenomBehavior.ID)
				? VenomBehavior.survivable(amount, scaled, player.getHealth())
				: scaled;
	}

	/** True if food must not heal this player (Venom). Read by the FoodData.tick mixin. */
	public static boolean blocksNaturalHealing(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(VenomBehavior.ID);
	}

	/** Scales experience gained. Read by the Player.giveExperiencePoints mixin. */
	public static float experienceMultiplier(Player player) {
		AcquiredEffects acquired = acquired(player);
		if (acquired == null) {
			return 1.0f;
		}
		float multiplier = 1.0f;
		if (acquired.contains(FastLearnerBehavior.ID)) {
			multiplier *= FastLearnerBehavior.MULTIPLIER;
		}
		if (acquired.contains(SlowLearnerBehavior.ID)) {
			multiplier *= SlowLearnerBehavior.MULTIPLIER;
		}
		// Tier 3. Forgetful is a zero, so it overrides Prodigy when both are held.
		if (acquired.contains(ProdigyBehavior.ID)) {
			multiplier *= ProdigyBehavior.MULTIPLIER;
		}
		if (acquired.contains(ForgetfulBehavior.ID)) {
			multiplier *= ForgetfulBehavior.MULTIPLIER;
		}
		return multiplier;
	}

	/**
	 * True if projectile knockback should be skipped for this player (Iron Will).
	 * Read by the {@code LivingEntity.hurtServer} knockback redirect, which has
	 * already established that the damage source is projectile-based -- this
	 * answers only "does this player have the effect".
	 */
	public static boolean ignoresProjectileKnockback(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(IronWillBehavior.ID);
	}

	/** True if this player's water-walking should be granted (Frost Walker Innate). */
	public static boolean hasInnateFrostWalker(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(FrostWalkerInnateBehavior.ID);
	}

	/** Scales footstep loudness. Read by the Entity.playStepSound mixin. */
	public static float stepSoundVolumeMultiplier(Player player) {
		AcquiredEffects acquired = acquired(player);
		if (acquired == null) {
			return 1.0f;
		}
		return acquired.contains(ExposedBehavior.ID)
				? ExposedBehavior.VOLUME_MULTIPLIER
				: 1.0f;
	}

	/**
	 * Scales how far away mobs notice this player. Read by the
	 * {@code LivingEntity.getVisibilityPercent} mixin, which feeds
	 * {@code TargetingConditions.test} -- the same value vanilla reduces to 0.8
	 * while sneaking.
	 */
	public static float detectionRangeMultiplier(Player player) {
		AcquiredEffects acquired = acquired(player);
		if (acquired == null) {
			return 1.0f;
		}
		return acquired.contains(ExposedBehavior.ID)
				? ExposedBehavior.DETECTION_MULTIPLIER
				: 1.0f;
	}

	/**
	 * True if animals should not flee from this player (Beast Whisperer). Read by
	 * both the {@code PanicGoal} and {@code AvoidEntityGoal} mixins.
	 *
	 * <p>Takes an {@code Entity} rather than a {@code Player} because both call
	 * sites hold something more general -- a damage source's attacker, and a
	 * goal's avoid target -- and pushing the {@code instanceof} in here keeps the
	 * mixins to the one-line shape the rest of this class exists to preserve.
	 */
	public static boolean suppressesFleeing(Entity entity) {
		return entity instanceof Player player
				&& acquired(player) != null
				&& acquired(player).contains(BeastWhispererBehavior.ID);
	}

	/**
	 * True if passive animals should treat this entity as prey (Beast Wrath). Read
	 * by the {@code TargetingConditions.Selector} that {@code MobPassiveAggressionMixin}
	 * hands to every animal's {@code NearestAttackableTargetGoal}.
	 *
	 * <p><b>This is the whole of the effect's player-scoping.</b> The selector runs
	 * per candidate during target <i>selection</i>, so an animal never picks a
	 * player without the effect as a target at all -- there is no already-chosen
	 * victim to re-check later. A second player standing in the same field is
	 * invisible to the goal.
	 *
	 * <p>Takes an {@code Entity} for the same reason {@link #suppressesFleeing}
	 * does: the call site holds a {@code LivingEntity} candidate, and keeping the
	 * {@code instanceof} here keeps the mixin to one line.
	 *
	 * <p><b>Deliberately does not check creative or spectator mode.</b> That was
	 * tried and removed as redundant: {@code TargetingConditions.test} calls this
	 * selector at offset 29 and then {@code canBeSeenByAnyone()} and
	 * {@code canBeSeenAsEnemy()} at 8 and 51, and the latter is
	 * {@code !isInvulnerable() && canBeSeenByAnyone()} -- which already excludes
	 * spectators and creative players, since a creative player is invulnerable.
	 * Restating it here would be a second copy of a rule vanilla already enforces.
	 *
	 * <p><b>The {@code attacker} parameter is what makes a tamed companion safe.</b>
	 * The aquatic/tameable expansion brought wolves, cats and parrots into scope,
	 * and this project hands the player a permanently tamed wolf pack through Loyal
	 * Pack -- so "is this mob owned by the very player it is being asked to bite"
	 * has to be part of the predicate. It cannot be answered at construction time,
	 * because taming happens long afterwards; see {@link #isOwnedBy}.
	 */
	public static boolean attractsAnimalAggression(Mob attacker, Entity entity) {
		return entity instanceof Player player
				&& acquired(player) != null
				&& acquired(player).contains(BeastWrathBehavior.ID)
				&& !isOwnedBy(attacker, player);
	}

	/**
	 * True if {@code mob} is a tamed animal belonging to {@code player}.
	 *
	 * <p><b>Compares UUIDs, and never resolves the owner entity.</b>
	 * {@code EntityReference.matches} is javap-verified as
	 * {@code getUUID().equals(other.getUUID())} -- no lookup at all -- which is the
	 * whole reason it is used here rather than {@code OwnableEntity.getOwner()}.
	 * That default method resolves through the level and inherits the loaded-only
	 * limitation the companion post-mortem recorded for
	 * {@code Level.getEntity(UUID)}: an owner who is offline, in another dimension
	 * or simply in an unloaded chunk would resolve to null, the mob would read as
	 * unowned, and <b>the player's own pack would turn on them precisely when they
	 * were far from it.</b> A UUID compare cannot fail that way.
	 *
	 * <p><b>Only the affected player's own animals are excluded.</b> A wolf tamed by
	 * somebody else is still eligible and still attacks -- the brief's reading, and
	 * the one consistent with every other effect being scoped to one player.
	 *
	 * <p>{@code isTame()} is checked first because an untamed wolf can still carry a
	 * stale owner reference; both must hold.
	 */
	private static boolean isOwnedBy(Mob mob, Player player) {
		if (!(mob instanceof TamableAnimal tamable) || !tamable.isTame()) {
			return false;
		}
		EntityReference<LivingEntity> owner = tamable.getOwnerReference();
		return owner != null && owner.matches(player);
	}

	/**
	 * The state a placement should actually write (Reverse Midas). Returns
	 * {@code state} unchanged for everyone and everything except a holder placing
	 * an ordinary block, in which case it returns a gold block.
	 *
	 * <p>Called from {@code BlockItemPlacementMixin} as the sole argument
	 * modification at {@code BlockItem.place}'s one {@code placeBlock} call, so
	 * this is the single place every gate for the effect lives.
	 *
	 * <p><b>Server-side only, deliberately.</b> The placing client predicts the
	 * placement locally and will briefly show the real block before the server's
	 * block update corrects it to gold -- the same one-frame cosmetic desync
	 * Slashed Pockets documents, and resolved the same way: the server is
	 * authoritative and the visual settles within a tick. The placer also hears
	 * their client-predicted <i>original</i> block's sound, because vanilla's own
	 * {@code Level.playSound} call in {@code place} passes the player as the
	 * entity to <b>exclude</b> (CLAUDE.md 1ad) -- that is vanilla behaving
	 * normally for a predicted action, not a bug in this effect. Bystanders hear
	 * gold.
	 *
	 * <p><b>A null player is a dispenser and is left alone.</b>
	 * {@code DirectionalPlaceContext}'s constructor passes {@code aconst_null} for
	 * the player, so this needs no block-source test -- dispenser placement is
	 * excluded by construction rather than by a check that could be forgotten.
	 *
	 * @see #sparesStoredContents for the one carve-out and why it exists
	 */
	public static BlockState reverseMidasPlacement(BlockPlaceContext context, BlockState state) {
		if (!(context.getLevel() instanceof ServerLevel)) {
			return state;
		}
		Player player = context.getPlayer();
		if (player == null) {
			return state;
		}
		AcquiredEffects acquired = acquired(player);
		if (acquired == null || !acquired.contains(ReverseMidasBehavior.ID)) {
			return state;
		}
		if (sparesStoredContents(context.getItemInHand())) {
			return state;
		}
		// Precedence, fixed and asserted by the harness: golden equivalent, then
		// multi-block, then plain gold. See ReverseMidasBlocks for both tables.
		Block golden = ReverseMidasBlocks.goldenEquivalent(state.getBlock());
		if (golden != null) {
			// The substitute computes its OWN placement state rather than
			// inheriting the original's properties: a rail's SHAPE can be a curve
			// that a powered rail has no value for, and letting the golden block
			// answer means it connects, waterlogs and faces the way vanilla would
			// have placed it. Null means it declined; a default state still places.
			BlockState substitute = golden.getStateForPlacement(context);
			return substitute != null ? substitute : golden.defaultBlockState();
		}
		if (ReverseMidasBlocks.placesTwoPositions(state.getBlock())) {
			// The one deliberate exception to the BEFORE rule. Vanilla places the
			// real door/bed/double plant, both cells, with its own orientation and
			// hinge logic, and reverseMidasAfterPlacement turns both to gold on the
			// way out of the same place() call.
			return state;
		}
		return Blocks.GOLD_BLOCK.defaultBlockState();
	}

	/**
	 * Turns both cells of a two-position placement to gold, on the way out of the
	 * same {@code BlockItem.place} call that made them (Reverse Midas).
	 *
	 * <p><b>This is the AFTER half of the effect and it exists for exactly three
	 * block families</b> -- doors, beds and double plants. Everything else is still
	 * replaced before {@code setBlock}, because doing it afterwards means the real
	 * block genuinely exists for an instant and the destruction is the part that can
	 * go wrong. These three earn the exception because the second cell is written by
	 * {@code setPlacedBy}, which {@code place} only reaches <i>after</i> the
	 * {@code @ModifyArg} -- and once the state is gold, {@code setPlacedBy} is
	 * dispatched on {@code Blocks.GOLD_BLOCK} and the second cell is never written.
	 * Reproducing each family's facing, hinge and half computation here instead
	 * would be re-implementing three pieces of vanilla to get the same answer.
	 *
	 * <p>Gated identically to {@link #reverseMidasPlacement}, and then gated again
	 * on the world: it converts only if the block actually standing at the clicked
	 * position is one of the three families. A placement that was already turned to
	 * gold reads back as gold and returns here immediately.
	 *
	 * <p>{@code context} is the caller's own argument rather than the updated one
	 * {@code place} works with internally, which is safe because
	 * {@code updatePlacementContext} is overridden by exactly one vanilla item
	 * ({@code ScaffoldingBlockItem}) and no member of these three families -- so the
	 * clicked position is the same object's.
	 */
	public static void reverseMidasAfterPlacement(BlockPlaceContext context, InteractionResult result) {
		if (result == null || !result.consumesAction()) {
			return;
		}
		if (!(context.getLevel() instanceof ServerLevel level)) {
			return;
		}
		Player player = context.getPlayer();
		if (player == null) {
			return;
		}
		AcquiredEffects acquired = acquired(player);
		if (acquired == null || !acquired.contains(ReverseMidasBehavior.ID)) {
			return;
		}
		BlockPos pos = context.getClickedPos();
		BlockState placed = level.getBlockState(pos);
		if (!ReverseMidasBlocks.placesTwoPositions(placed.getBlock())) {
			return;
		}
		int cells = ReverseMidasBlocks.convertBothHalves(level, pos, placed);
		EntropyMod.LOGGER.debug("Reverse Midas: {} at {} converted to gold in {} cell(s)",
				placed.getBlock(), pos, cells);
	}

	/**
	 * True if this stack carries a container's contents inside <i>itself</i>, and
	 * so must be allowed to place normally.
	 *
	 * <p><b>The only carve-out in Reverse Midas, and the reasoning is worth
	 * keeping.</b> The intuition is that placing a chest under this curse destroys
	 * the chest's contents. It cannot: a chest item carries nothing, its inventory
	 * only ever exists in the world, and under this effect the chest never reaches
	 * the world -- the player loses one chest item, exactly as they lose one dirt
	 * block. Verified downstream too: vanilla's post-placement
	 * {@code updateCustomBlockEntityTag} returns at its own
	 * {@code getBlockEntity(pos) == null} check, so nothing is half-written.
	 *
	 * <p>A <b>shulker box</b> is the genuine exception. Its contents live in the
	 * item as {@code DataComponents.CONTAINER}, and placing it consumes the stack
	 * -- so up to 27 stacks of the player's own collected inventory would vanish
	 * silently, from one misclick, with no feedback and no way back. That is a
	 * different category from Blight Touched's "any crop, no exceptions": a crop
	 * is a world block the player can replant.
	 *
	 * <p>So this is checked, and it is one predicate rather than an item list, so
	 * any modded container item is covered too. <b>Removing this single call gives
	 * the literal no-exceptions version of the effect.</b> An <i>empty</i> shulker
	 * box has nothing to lose and is turned to gold like anything else.
	 */
	public static boolean sparesStoredContents(ItemStack stack) {
		return carriesStoredContents(stack.get(DataComponents.CONTAINER));
	}

	/**
	 * The carve-out's actual decision, split off the {@code ItemStack} so it can be
	 * driven headlessly.
	 *
	 * <p>Necessary rather than tidy: <b>item components are datapack-bound in this
	 * version</b>, so {@code new ItemStack(Items.CHEST)} throws
	 * {@code NullPointerException: Components not bound yet} in a bootstrapped
	 * harness, and {@code Item.components()} cannot be used to repair it because it
	 * delegates straight back to the same unbound holder. Keeping the rule on a
	 * plain component value leaves it testable.
	 *
	 * <p>Null means the item declares no container at all -- a chest, a furnace,
	 * every ordinary block. Present-but-empty means an empty shulker box, which has
	 * nothing to lose and is turned to gold like anything else. Only actual stored
	 * items buy the exemption.
	 */
	public static boolean carriesStoredContents(ItemContainerContents contents) {
		return contents != null && contents.nonEmptyItems().iterator().hasNext();
	}

	/**
	 * True if a player holding Green Thumb is within {@link GreenThumbBehavior#RADIUS}
	 * of this block. Read by {@code GreenThumbGrowth} to re-verify a crop at the
	 * moment of each scheduled advance.
	 *
	 * <p>"Nearest" rather than "any" so two players cannot both claim the same
	 * block. This is the last remaining crop-proximity check in the mod: the
	 * {@code cropGrowthMultiplier} hook that used to sit beside it was deleted
	 * along with Blight Touched's growth-slowdown mechanic, since Blight Touched
	 * was the only effect still feeding it. See {@code BlightTouchedTrample}.
	 */
	public static boolean hasGreenThumbNearby(Level level, BlockPos pos) {
		AcquiredEffects acquired = acquired(nearestPlayerTo(level, pos));
		return acquired != null && acquired.contains(GreenThumbBehavior.ID);
	}

	/** The nearest player within the crop radius of a block, or null (including client-side). */
	private static Player nearestPlayerTo(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel serverLevel)) {
			return null;
		}
		return serverLevel.getNearestPlayer(
				pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
				GreenThumbBehavior.RADIUS, false);
	}

	/** True if this jump should spill an item (Leaky Pockets). Rolls the chance itself. */
	public static boolean rollLeakyPockets(Player player, RandomSource random) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null
				&& acquired.contains(LeakyPocketsBehavior.ID)
				&& random.nextFloat() < LeakyPocketsBehavior.CHANCE;
	}

	/**
	 * Extra durability damage for this use, or 0 (Clumsy Digger). Rolls the chance
	 * itself so the mixin stays a single expression.
	 *
	 * <p>Logs each successful roll at DEBUG. This effect is invisible by
	 * construction -- there is no sound, no message and no on-screen change, only a
	 * durability bar moving marginally faster -- so "is it firing at all" and "is it
	 * just rare" are indistinguishable in play, which is exactly how it was
	 * reported. The log line is what separates them: grep {@code Clumsy Digger} in
	 * {@code run/logs/debug-N.log.gz} and count. It costs nothing for players
	 * without the effect, since both returns above it are taken first.
	 */
	public static int rollClumsyDiggerExtraDamage(Player player, RandomSource random, ItemStack stack) {
		AcquiredEffects acquired = acquired(player);
		if (acquired == null || !acquired.contains(ClumsyDiggerBehavior.ID)) {
			return 0;
		}
		// Scope gate, BEFORE the roll. The hook fires for every source of durability
		// loss including armour and the elytra, which this effect must not touch --
		// and gating ahead of the roll is also what keeps the DEBUG line below a
		// truthful record of tool procs only.
		if (!ClumsyDiggerBehavior.appliesTo(stack)) {
			return 0;
		}
		if (random.nextFloat() >= ClumsyDiggerBehavior.CHANCE) {
			return 0;
		}
		int extra = ClumsyDiggerBehavior.extraDamageFor(stack.getMaxDamage());
		EntropyMod.LOGGER.debug("Clumsy Digger: +{} durability damage to {} (max {}) for {}",
				extra, stack.getItemName().getString(), stack.getMaxDamage(),
				player.getName().getString());
		return extra;
	}

	/**
	 * Scales one melee hit for Behemoth Gauntlets: {@code +20} bare-handed,
	 * {@code x0.25} with anything in hand.
	 *
	 * <p>Read by the {@code Player.attack} redirect at the point the fully
	 * computed damage is handed to the target. The empty-hand test is
	 * {@code getWeaponItem().isEmpty()}, which for a player is the main-hand
	 * stack -- see {@link BehemothGauntletsBehavior} for why "holding anything"
	 * rather than "holding a weapon" is the deliberate rule.
	 */
	public static float meleeDamage(Player player, float damage) {
		AcquiredEffects acquired = acquired(player);
		if (acquired == null || !acquired.contains(BehemothGauntletsBehavior.ID)) {
			return damage;
		}
		return BehemothGauntletsBehavior.damageFor(damage, player.getWeaponItem().isEmpty());
	}

	/**
	 * True if this hit should be ignored entirely (Crouch Invincibility).
	 *
	 * <p>Gated on {@code isCrouching()} -- vanilla's pose-derived state, matching
	 * what the player sees -- rather than the raw {@code isShiftKeyDown()} input
	 * flag, and evaluated per hit so standing up ends the protection immediately.
	 */
	public static boolean ignoresAllDamage(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null
				&& acquired.contains(CrouchInvincibilityBehavior.ID)
				&& player.isCrouching();
	}

	/**
	 * Amplifies fire damage to a certainly-lethal amount (Flamboyant), or returns
	 * it unchanged.
	 *
	 * <p>Gated on the vanilla {@code #minecraft:is_fire} damage-type tag, so it
	 * covers standing in fire, burning, lava, campfires, magma blocks and both
	 * fireball types -- and nothing else. Every non-fire source passes through
	 * untouched, which the harness asserts explicitly.
	 *
	 * <p>Scaled from max health rather than being a fixed number so that armour,
	 * Resistance, absorption and Iron Skin -- all applied after this point --
	 * cannot leave the player alive on a sliver.
	 */
	public static float fireDamage(Player player, DamageSource source, float damage) {
		AcquiredEffects acquired = acquired(player);
		if (acquired == null
				|| !acquired.contains(FlamboyantBehavior.ID)
				|| source == null
				|| !source.is(DamageTypeTags.IS_FIRE)) {
			return damage;
		}
		return FlamboyantBehavior.lethalDamage(damage, player.getMaxHealth());
	}

	/**
	 * True if this inventory slot is locked shut for this player (Slashed
	 * Pockets). Read by the slot-placement and free-slot mixins.
	 */
	public static boolean isInventorySlotLocked(Player player, int slot) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null
				&& acquired.contains(SlashedPocketsBehavior.ID)
				&& SlashedPocketsBehavior.isLocked(slot);
	}

	/**
	 * True if this player is rooted in place by an Earthquake tremor
	 * (server side only). Read by {@code PlayerImmobileMixin}.
	 *
	 * <p><b>This is the SERVER's half of the answer and nothing else.</b> The client
	 * keeps its own countdown in {@code ClientRunState}, fed by
	 * {@code TremorLockPayload}, and reads it from {@code ClientImmobileMixin}. The two
	 * halves are side-scoped rather than sharing a source for the reason this whole
	 * class exists -- {@code EffectHooks} lives in the main source set and cannot see
	 * the client one, and the acquired set does not exist client-side at all.
	 *
	 * <p>Splitting it is safe here in a way it was not for Slippery Grip: both halves
	 * only ever answer <em>true</em>, never remove anything, so there is no ordering
	 * question even if both somehow ran. The scoping is the project's rule rather than a
	 * correctness requirement in this instance.
	 *
	 * <p>Returns false client-side, like every other hook here, which is exactly why the
	 * client half exists.
	 */
	public static boolean isMovementLocked(Player player) {
		if (!(player.level() instanceof ServerLevel)) {
			return false;
		}
		AcquiredEffects acquired = acquired(player);
		return acquired != null
				&& acquired.contains(EarthquakeBehavior.ID)
				&& EarthquakeService.isTremorActive(player.getUUID());
	}

	/** True if this player has Slashed Pockets at all. Cheap gate for the per-tick sweep. */
	public static boolean hasSlashedPockets(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(SlashedPocketsBehavior.ID);
	}

	/**
	 * True if sprinting should cost this player speed instead of gaining it
	 * (Slippery Grip). Sprinting itself is not blocked -- see
	 * {@code SlipperyGripSprint} for what happens instead.
	 */
	public static boolean halvesSprintSpeed(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(SlipperyGripBehavior.ID);
	}

	/**
	 * Phoenix Chambered Heart's death save. Returns true if the player was rescued and
	 * vanilla should skip its death branch entirely.
	 *
	 * <p>Called from the {@code checkTotemDeathProtection} mixin, so by this point
	 * vanilla has already zeroed the health -- everything that restores it lives in
	 * {@code EntropyManager.consumePhoenixHeart}, which also spends the run flag.
	 *
	 * <p>The {@code BYPASSES_INVULNERABILITY} test mirrors vanilla's own first line
	 * in that method, deliberately: {@code /kill} and the void must still kill. An
	 * effect that survived {@code /kill} would be a debugging trap.
	 */
	public static boolean tryPhoenixHeart(Player player, DamageSource source) {
		if (!(player instanceof ServerPlayer serverPlayer)) {
			return false;
		}
		if (source != null && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		MinecraftServer server = serverPlayer.level().getServer();
		if (server == null) {
			return false;
		}
		return EntropyManager.get(server).consumePhoenixHeart(serverPlayer);
	}

	/** True if villagers should overcharge this player (Bad Reputation). */
	public static boolean hasBadReputation(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(BadReputationBehavior.ID);
	}

	/**
	 * Butterfingers Extreme: true if this attack should fling the held item.
	 *
	 * <p>Rolls the chance itself so the mixin stays a single expression, and rolls it
	 * <b>only when there is something to fling</b> -- an empty main hand returns false
	 * without consuming a roll, which is what makes bare-handed combat a complete
	 * counterplay rather than an unlucky one.
	 *
	 * <p>Logged at DEBUG for the reason Clumsy Digger is: the outcome is visible, but
	 * "how often" is not, and a rate reported from memory after a play session is not
	 * evidence. Grep {@code Butterfingers} in {@code run/logs/debug-N.log.gz} and count
	 * against {@link ButterfingersExtremeBehavior#CHANCE}.
	 */
	public static boolean rollButterfingers(Player player, RandomSource random) {
		AcquiredEffects acquired = acquired(player);
		if (acquired == null || !acquired.contains(ButterfingersExtremeBehavior.ID)) {
			return false;
		}
		if (player.getMainHandItem().isEmpty()) {
			return false;
		}
		if (random.nextFloat() >= ButterfingersExtremeBehavior.CHANCE) {
			return false;
		}
		EntropyMod.LOGGER.debug("Butterfingers Extreme: flinging {} from {}",
				player.getMainHandItem().getItemName().getString(),
				player.getName().getString());
		return true;
	}

	/**
	 * Vampire Rules: converts damage this player just dealt into food.
	 *
	 * <p>Called from the {@code CombatTracker.recordDamage} hook inside
	 * {@code LivingEntity.actuallyHurt}, so {@code damage} is the post-armour,
	 * post-enchantment, post-resistance, post-absorption amount the victim is about to
	 * lose -- see {@link VampireRulesBehavior} for why none of the earlier, more
	 * obvious hooks carry that number.
	 *
	 * <p>The {@code attacker != victim} guard is load-bearing rather than defensive:
	 * without it, fall damage and any other self-attributed source would feed the
	 * player for hurting themselves.
	 *
	 * <p>Writes {@code setFoodLevel}/{@code setSaturation} directly rather than calling
	 * {@code FoodData.eat}, because {@code eat} routes through the private {@code add},
	 * which clamps saturation to the current food level and would discard the entire
	 * overflow this effect exists to produce.
	 */
	public static void vampireDrain(Entity attacker, Entity victim, float damage) {
		if (!(attacker instanceof Player player) || attacker == victim || damage <= 0.0f) {
			return;
		}
		AcquiredEffects acquired = acquired(player);
		if (acquired == null || !acquired.contains(VampireRulesBehavior.ID)) {
			return;
		}
		FoodData food = player.getFoodData();
		float[] fed = VampireRulesBehavior.feed(damage, food.getFoodLevel(), food.getSaturationLevel());
		food.setFoodLevel((int) fed[0]);
		food.setSaturation(fed[1]);
	}

	/**
	 * The run's acquired set, or null if unavailable.
	 *
	 * <p>The {@code ServerLevel} cast is the accessor pattern recorded in
	 * CLAUDE.md — {@code ServerPlayer.server} is a private field in this mapping,
	 * and there is no {@code serverLevel()} method. Here the {@code instanceof}
	 * doubles as the client-side guard.
	 */
	private static AcquiredEffects acquired(Player player) {
		if (player == null || !(player.level() instanceof ServerLevel level)) {
			return null;
		}
		MinecraftServer server = level.getServer();
		if (server == null) {
			return null;
		}
		return EntropyManager.get(server).acquired();
	}

	// ------------------------------------------------------------------
	// The Slick / Loose Footing / Lethal Hook / Nightmares / Glutton batch.
	// ------------------------------------------------------------------

	/**
	 * True if every block under this player should report ice's friction (Slick).
	 *
	 * <p>Read by {@code LivingEntityFrictionMixin}. The on-ground gate and the
	 * constant itself live in {@link SlickBehavior#frictionFor}, so this answers
	 * only "does this player have the effect" -- the same division of labour
	 * {@link #ignoresProjectileKnockback} uses.
	 */
	public static boolean slidesOnEveryBlock(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(SlickBehavior.ID);
	}

	/**
	 * True if sneaking should stop preventing this player walking off a ledge
	 * (Loose Footing). Read by {@code PlayerEdgeSafetyMixin}.
	 */
	public static boolean ignoresEdgeSafety(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(LooseFootingBehavior.ID);
	}

	/**
	 * True if this player's melee knockback should be reversed into a pull
	 * (Lethal Hook).
	 *
	 * <p>Read by both knockback sites -- {@code LivingEntityKnockbackMixin}, which
	 * Iron Will already owns, and {@code PlayerExtraKnockbackMixin}. <b>The
	 * projectile exclusion is here rather than in the callers</b>, so the two
	 * sites cannot drift into disagreeing about what counts as melee: the base hit
	 * and the sprint bonus must reverse together or a sprinting attack pulls with
	 * one call and shoves with the other.
	 *
	 * @param attacker whoever the {@code DamageSource} names, which is very often
	 *                 not a player and is frequently null
	 */
	public static boolean reversesMeleeKnockback(Entity attacker, DamageSource source) {
		if (source == null || source.is(DamageTypeTags.IS_PROJECTILE)) {
			return false;
		}
		if (!(attacker instanceof Player player)) {
			return false;
		}
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(LethalHookBehavior.ID);
	}

	/**
	 * The same question at a call site that has no {@code DamageSource} and needs
	 * none: {@code Player.causeExtraKnockback}, which vanilla reaches only from
	 * {@code Player.attack} and which is therefore melee by construction.
	 *
	 * <p>Kept as a separate overload rather than letting the other one accept a
	 * null source, so that "no source given" cannot silently become "not a
	 * projectile" at some future site where that is the wrong answer.
	 */
	public static boolean reversesMeleeKnockback(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(LethalHookBehavior.ID);
	}

	/**
	 * True if a bed this player is using should explode (Nightmares).
	 *
	 * <p>Read by {@code BedExplosionMixin}, which ORs it with vanilla's own
	 * {@code BedRule.explodes()} -- so this only ever adds the outcome and the
	 * Nether keeps behaving exactly as it does for everyone else.
	 */
	public static boolean bedsExplode(Player player) {
		AcquiredEffects acquired = acquired(player);
		return acquired != null && acquired.contains(NightmaresBehavior.ID);
	}

	/**
	 * Scales hunger and saturation restored by any source (Glutton).
	 *
	 * <p>Read by {@code FoodDataRestoreMixin} on the private
	 * {@code FoodData.add(int, float)} -- the one funnel all three of vanilla's
	 * restoration sources reach. See {@link GluttonBehavior} for the enumeration
	 * and for why the nutrition side rounds.
	 */
	public static float foodRestoreMultiplier(Player player) {
		AcquiredEffects acquired = acquired(player);
		if (acquired == null) {
			return 1.0f;
		}
		return acquired.contains(GluttonBehavior.ID)
				? GluttonBehavior.MULTIPLIER
				: 1.0f;
	}

	/**
	 * Pairs a multiplier with a whole-number amount without letting rounding eat
	 * small values. {@code (int)(1 * 1.5f)} is 1, so a stream of 1-XP orbs under
	 * Fast Learner would gain nothing at all; rounding instead of truncating makes
	 * it 2 half the time, which is the intended average. Guaranteed non-negative.
	 */
	public static int scaleAmount(int amount, float multiplier) {
		return Math.max(0, Math.round(amount * multiplier));
	}

	private EffectHooks() {}
}
