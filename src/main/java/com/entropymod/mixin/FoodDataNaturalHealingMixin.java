package com.entropymod.mixin;

import com.entropymod.entropy.EffectHooks;
import com.entropymod.entropy.probe.MixinProbe;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Stops natural healing for Venom, whose description promises "it never lets you heal".
 *
 * <p>{@code FoodData.tick} asks {@code isHurt()} exactly twice, once to enter each of its two healing
 * branches (the fast one with saturation, the slow one from 18 food), and nowhere else. Answering
 * "not hurt" there skips the heal <b>and</b> the food it would have cost. Redirecting {@code heal}
 * would have kept charging for healing that never came. Starvation is a later branch and is unaffected.
 */
@Mixin(FoodData.class)
public abstract class FoodDataNaturalHealingMixin {

	@Redirect(
			method = "tick",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isHurt()Z"),
			require = 2
	)
	private boolean entropymod$venomBlocksHealing(ServerPlayer player) {
		MixinProbe.FOOD_DATA_NATURAL_HEALING.hit();
		return player.isHurt() && !EffectHooks.blocksNaturalHealing(player);
	}
}
