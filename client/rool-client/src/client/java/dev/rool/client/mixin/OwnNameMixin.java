package dev.rool.client.mixin;

import dev.rool.client.RoolClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public class OwnNameMixin {
	/** Nameplates: your own name is shown above you when you look at yourself in third person. */
	@Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("RETURN"), cancellable = true)
	private void roolclient$own(LivingEntity entity, double distance, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() || !(RoolClient.config.flag("ownname", true) || (RoolClient.config.flag("nameplates", false) && RoolClient.config.flag("nameplates.own", false)))) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (entity == mc.player && !mc.options.getCameraType().isFirstPerson()) {
			cir.setReturnValue(true);
		}
	}
}
