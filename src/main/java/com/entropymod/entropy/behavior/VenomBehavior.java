package com.entropymod.entropy.behavior;

import com.entropymod.entropy.StatusEffectBehavior;
import net.minecraft.world.effect.MobEffects;

/**
 * Venom (BAD / SURVIVAL, entropy 81-100) -- Permanently poisoned -- it cannot kill you, and it never lets you heal.
 *
 * <p>Poison I deals 1.0 magic damage every 25 ticks while health is above 1.0
 * (PoisonMobEffect: getHealth() > 1.0f, interval 25 >> amplifier) -- four times per 100-tick
 * refresh, with no drift. The player is held at half a heart for the rest of the run.
 * counterplay = FALSE: milk clears it for at most five seconds. The answers are other effects
 * -- Second Wind's regeneration slows it, nothing stops it.
 *
 * <p>Vanilla alone keeps neither half of that promise in this mod, so two hooks do:
 * <ul>
 *   <li><b>It cannot kill.</b> Vanilla's hit is safe because it is 1.0; Paper Skin and Fragile
 *       scale it past the health it checked. {@link #survivable} caps it.</li>
 *   <li><b>It never lets you heal.</b> Food with saturation heals 1 HP every 10 ticks, faster
 *       than the poison, so natural healing is off while this is held
 *       ({@code FoodDataNaturalHealingMixin}). Potions and other effects still heal.</li>
 * </ul>
 */
public final class VenomBehavior extends StatusEffectBehavior {

	public static final String ID = "venom";

	/** Zero-based, as vanilla stores it: 0 displays as level I. */
	public static final int AMPLIFIER = 0;

	/** What PoisonMobEffect passes to hurtServer, before any multiplier. */
	public static final float POISON_DAMAGE = 1.0f;

	public VenomBehavior() {
		super(MobEffects.POISON, AMPLIFIER);
	}

	/**
	 * The scaled hit, cut to what leaves 1 HP, but never below vanilla's own unscaled hit.
	 * Vanilla only deals it above 1.0 health, so either way some health is left.
	 */
	public static float survivable(float amount, float scaled, float health) {
		return Math.min(scaled, Math.max(amount, health - 1.0f));
	}
}
