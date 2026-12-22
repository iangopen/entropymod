package com.entropymod.entropy;

/**
 * What a player's health should be once their effects are re-applied to a NEW player
 * entity -- a login, a death respawn, or the End-exit respawn.
 *
 * <h2>Why re-application loses filled hearts</h2>
 *
 * <p>Every {@code MAX_HEALTH} effect is a transient modifier, and a new entity has
 * none of them until the re-apply hook runs. But its health is set <em>before</em>
 * that, through {@code setHealth}, which clamps to the max of the moment:
 * <ul>
 *   <li><b>Login.</b> {@code LivingEntity.readAdditionalSaveData} reads
 *       {@code "attributes"} (permanent modifiers only) at offset 32 and then
 *       {@code setHealth(getFloatOr("Health", getMaxHealth()))} at 150-162 (javap). A
 *       40/40 Titan Hide player is saved at 40, loaded at 20, and the JOIN hook then
 *       raises the max to 40: 20/40.</li>
 *   <li><b>Death respawn.</b> {@code ServerPlayer.restoreFrom(old, false)} calls
 *       {@code setHealth(getMaxHealth())} at offset 151: full -- of the base 20.</li>
 *   <li><b>End exit.</b> {@code restoreFrom(old, true)} calls
 *       {@code setHealth(old.getHealth())} at 72, clamped the same way.</li>
 * </ul>
 * An ordinary portal moves the same entity, keeps its modifiers and clamps nothing.
 *
 * <p>The saved value was never wrong -- only the read clamps it -- so the login target
 * is re-read from the same {@code PlayerList.loadPlayerData} vanilla's own
 * {@code PrepareSpawnTask} loaded the player from. No run state, no second copy.
 *
 * <p>Minecraft-free so the harness drives the rule itself.
 */
public final class HealthRestore {

	private HealthRestore() {}

	/** "Respawn at full health": vanilla's death-respawn rule, applied with the real max. */
	public static final float FULL = Float.POSITIVE_INFINITY;

	/** "Nothing was clamped": the same entity kept its modifiers, so leave health alone. */
	public static final float NONE = Float.NaN;

	/**
	 * What a respawned player had before the new entity clamped it.
	 *
	 * @param alive     Fabric's {@code AFTER_RESPAWN} flag: true for the End exit, which keeps health;
	 *                  false for a death, which vanilla refills
	 * @param oldHealth the replaced entity's health
	 */
	public static float afterRespawn(boolean alive, float oldHealth) {
		return alive ? oldHealth : FULL;
	}

	/**
	 * The health to set after re-application.
	 *
	 * <p><b>It only ever raises, and never past the max.</b> Raising is the whole fix;
	 * lowering is not this rule's job -- the max-reducing effects (Last Thread,
	 * Withered Frame, Brittle Bones) clamp current health in their own
	 * {@code afterApply}, and a target above the new max is capped at it. A target of
	 * {@link #NONE}, zero, or anything not above current health changes nothing, so a
	 * player who logged out wounded comes back exactly as wounded.
	 *
	 * @param current health now, after re-application
	 * @param max     max health now, after re-application
	 * @param target  what the player had before the new entity clamped it
	 */
	public static float restored(float current, float max, float target) {
		if (!(target > current)) {
			return current;
		}
		return Math.max(current, Math.min(target, max));
	}
}
