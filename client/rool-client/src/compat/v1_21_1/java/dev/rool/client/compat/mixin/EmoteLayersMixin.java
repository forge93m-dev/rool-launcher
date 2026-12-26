package dev.rool.client.compat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.rool.client.EmoteStore;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Armour and held things follow the ordinary body, which is not drawn while dancing. */
@Mixin({HumanoidArmorLayer.class, ItemInHandLayer.class})
public abstract class EmoteLayersMixin {
	@Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
		at = @At("HEAD"), cancellable = true)
	private void roolclient$dance(PoseStack pose, MultiBufferSource buffers, int light, LivingEntity entity, float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
		if (entity instanceof AbstractClientPlayer player && EmoteStore.emoteOf(player.getGameProfile().getName()) != null) {
			ci.cancel();
		}
	}
}
