package dev.rool.client.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.rool.client.RoolClient;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderer.class)
public class NameSizeMixin {
	/** Nameplates: the text above mobs and players is drawn bigger or smaller, around the spot where it hangs. */
	@WrapOperation(
		method = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitNameTag(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;ILnet/minecraft/network/chat/Component;ZIDLnet/minecraft/client/renderer/state/level/CameraRenderState;)V"))
	private void roolclient$size(SubmitNodeCollector collector, PoseStack pose, Vec3 at, int line, Component text, boolean discrete, int light, double dist, CameraRenderState camera, Operation<Void> original) {
		float s = RoolClient.config.flag("nameplates", false) ? RoolClient.config.number("nameplates.size", 1f) : 1f;
		if (s == 1f) {
			original.call(collector, pose, at, line, text, discrete, light, dist, camera);
			return;
		}
		pose.pushPose();
		pose.translate((float) at.x, (float) at.y, (float) at.z);
		pose.scale(s, s, s);
		pose.translate((float) -at.x, (float) -at.y, (float) -at.z);
		original.call(collector, pose, at, line, text, discrete, light, dist, camera);
		pose.popPose();
	}
}
