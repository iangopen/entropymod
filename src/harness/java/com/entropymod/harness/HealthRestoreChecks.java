package com.entropymod.harness;

import com.entropymod.EntropyMod;
import com.entropymod.entropy.AttributeEffectBehavior;
import com.entropymod.entropy.EffectBehaviors;
import com.entropymod.entropy.EffectContext;
import com.entropymod.entropy.EffectRegistry;
import com.entropymod.entropy.EntropyManager;
import com.entropymod.entropy.HealthRestore;
import com.entropymod.entropy.behavior.GiantSizeBehavior;
import com.entropymod.entropy.behavior.ThickHideBehavior;
import com.entropymod.entropy.behavior.TitanHideBehavior;
import com.google.gson.JsonElement;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static com.entropymod.harness.Checks.check;
import static com.entropymod.harness.Checks.section;

/**
 * Death, relog, End exit and portal for a player holding a MAX_HEALTH effect, on a real
 * {@code ServerPlayer}: vanilla's own {@code setHealth} and {@code AttributeMap}, and this mod's own
 * codec, {@code reapplyAll} and {@code restoreHealth}.
 *
 * <p><b>What is simulated</b> is only what vanilla does around them, each step at the offset javap
 * shows. The player is allocated without its constructor, which needs a server, and given the three
 * fields those methods read. That Fabric fires the hooks is not proven here; only a play session is.
 */
final class HealthRestoreChecks {

	static void run() {
		section("Titan Hide: health through a real ServerPlayer, before and after the restore");
		try {
			// Same class shape, same hooks, same loss: the size of the bonus is the only difference.
			lifecycle(ThickHideBehavior.ID, 24f);
			lifecycle(GiantSizeBehavior.ID, 40f);
			lifecycle(TitanHideBehavior.ID, 40f);
			titanHideModifier();
			hooks();
		} catch (Exception e) {
			e.printStackTrace(System.out);
			check(false, "the simulation could not run: " + e);
		}
	}

	private static void lifecycle(String id, float full) throws Exception {
		EntropyManager manager = holderOf(id);
		ServerPlayer old = newPlayer();
		manager.reapplyAll(null, old);
		old.setHealth(full);
		check(old.getHealth() == full && old.getMaxHealth() == full, id + ": holder at " + bar(old));

		// Death: ServerPlayer.restoreFrom(old, false) 146-151 is setHealth(getMaxHealth()).
		ServerPlayer dead = newPlayer();
		dead.setHealth(dead.getMaxHealth());
		step(manager, dead, id, "death respawn", HealthRestore.afterRespawn(false, 0f), full, full);

		// End exit: restoreFrom(old, true) 67-72 is setHealth(old.getHealth()).
		old.setHealth(full - 1f);
		ServerPlayer end = newPlayer();
		end.setHealth(old.getHealth());
		step(manager, end, id, "End exit", HealthRestore.afterRespawn(true, old.getHealth()), full, full - 1f);

		// Relog: the run through its own codec, the player through the "Health" tag, which
		// readAdditionalSaveData 150-162 passes to setHealth.
		JsonElement saved = EntropyManager.CODEC.encodeStart(JsonOps.INSTANCE, manager).getOrThrow();
		EntropyManager reloaded = EntropyManager.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
		CompoundTag tag = new CompoundTag();
		tag.putFloat("Health", full);
		ServerPlayer joined = newPlayer();
		joined.setHealth(tag.getFloatOr("Health", joined.getMaxHealth()));
		step(reloaded, joined, id, "save, reload, relog", tag.getFloatOr("Health", HealthRestore.NONE), full, full);

		// Nether portal: the same entity, so nothing was clamped and nothing may change.
		joined.setHealth(full - 3f);
		reloaded.reapplyAll(null, joined);
		EntropyMod.restoreHealth(joined, HealthRestore.NONE);
		check(joined.getHealth() == full - 3f && joined.getMaxHealth() == full,
				id + ": portal leaves a wounded holder at " + bar(joined));
	}

	/** Runs the two halves of the re-apply hook, printing the state between them: the old behaviour. */
	private static void step(EntropyManager manager, ServerPlayer player, String id, String event,
							 float healthBefore, float max, float expected) {
		manager.reapplyAll(null, player);
		String before = bar(player);
		check(player.getHealth() == 20f && player.getMaxHealth() == max,
				id + ": " + event + " BEFORE the fix is " + before + " -- the max is back, the filled hearts are not");
		EntropyMod.restoreHealth(player, healthBefore);
		check(player.getHealth() == expected && player.getMaxHealth() == max,
				id + ": " + event + " AFTER the fix is " + bar(player) + " (was " + before + ")");
	}

	private static void titanHideModifier() throws Exception {
		ServerPlayer player = newPlayer();
		EffectContext ctx = new EffectContext(null, player, EffectRegistry.byId(TitanHideBehavior.ID),
				EffectContext.Reason.REAPPLIED);
		AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
		for (int i = 0; i < 10; i++) {
			EffectBehaviors.get(TitanHideBehavior.ID).apply(ctx);
		}
		check(maxHealth.getModifiers().size() == 1 && maxHealth.getValue() == 40.0,
				"ten applications of Titan Hide leave one modifier and a max of " + maxHealth.getValue());
		check(maxHealth.hasModifier(AttributeEffectBehavior.modifierId(TitanHideBehavior.ID))
						&& maxHealth.getPermanentModifiers().isEmpty(),
				"...its own, and transient: never written to the player's save");
		EffectBehaviors.get(TitanHideBehavior.ID).remove(ctx);
		check(maxHealth.getModifiers().isEmpty() && maxHealth.getValue() == 20.0,
				"...and removal restores the base " + maxHealth.getValue());
	}

	/** By source text: the hook bodies need a running server, so their order cannot be driven here. */
	private static void hooks() throws Exception {
		String source = Files.readString(Path.of("src/main/java/com/entropymod/EntropyMod.java"))
				.replaceAll("\\s+", " ");
		int reapply = source.indexOf("manager.reapplyAll(server, player);");
		check(reapply > 0 && reapply < source.indexOf("restoreHealth(player, healthBefore);"),
				"the shared hook restores health after reapplyAll, when the max is already raised");
		check(source.contains("JOIN.register(player -> reapplyTo(player, savedHealth(player)))")
						&& source.contains("reapplyTo(newPlayer, HealthRestore.afterRespawn(alive, oldPlayer.getHealth()))")
						&& source.contains("(player, origin, destination) -> reapplyTo(player, HealthRestore.NONE)"),
				"join, respawn and dimension change all go through that one path");
	}

	private static EntropyManager holderOf(String id) {
		EntropyManager manager = new EntropyManager();
		manager.acquired().add(id);
		return manager;
	}

	private static String bar(ServerPlayer player) {
		return player.getHealth() + "/" + player.getMaxHealth();
	}

	/** A player entity as vanilla has it before any re-apply hook: base attributes, no modifiers. */
	static ServerPlayer newPlayer() throws Exception {
		return newPlayer(ServerPlayer.class);
	}

	static <T extends ServerPlayer> T newPlayer(Class<T> type) throws Exception {
		T player = allocate(type);
		set(LivingEntity.class, player, "attributes",
				new AttributeMap(DefaultAttributes.getSupplier(EntityType.PLAYER)));
		set(Player.class, player, "gameProfile", new GameProfile(new UUID(0, 1), "harness"));
		set(Entity.class, player, "entityData", entityData(player));
		return player;
	}

	/** An instance whose constructor never ran: every field is null or zero until set. */
	static <T> T allocate(Class<T> type) throws Exception {
		Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		return type.cast(((sun.misc.Unsafe) unsafeField.get(null)).allocateInstance(type));
	}

	@SuppressWarnings("unchecked")
	private static SynchedEntityData entityData(ServerPlayer player) throws Exception {
		List<EntityDataAccessor<Object>> accessors = new ArrayList<>();
		for (Class<?> c = ServerPlayer.class; c != Object.class; c = c.getSuperclass()) {
			for (Field field : c.getDeclaredFields()) {
				if (Modifier.isStatic(field.getModifiers()) && field.getType() == EntityDataAccessor.class) {
					field.setAccessible(true);
					accessors.add((EntityDataAccessor<Object>) field.get(null));
				}
			}
		}
		accessors.sort(Comparator.comparingInt(EntityDataAccessor::id));
		Field health = LivingEntity.class.getDeclaredField("DATA_HEALTH_ID");
		health.setAccessible(true);
		SynchedEntityData.Builder builder = new SynchedEntityData.Builder(player);
		for (EntityDataAccessor<Object> accessor : accessors) {
			builder.define(accessor, accessor.equals(health.get(null)) ? (Object) 1f : null);
		}
		return builder.build();
	}

	static void set(Class<?> owner, Object target, String name, Object value) throws Exception {
		Field field = owner.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private HealthRestoreChecks() {}
}
