package dev.rool.client.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.rool.client.RoolClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(EntityRenderer.class)
public class NameSizeMixin {
	/** Nameplates: the text above mobs and players is drawn bigger or smaller, around the spot where it hangs. */
	@WrapMethod(method = "renderNameTag")
	private void roolclient$size(Entity entity, Component text, PoseStack pose, MultiBufferSource buffers, int light, float partial, Operation<Void> original) {
		float s = RoolClient.config.flag("nameplates", false) ? RoolClient.config.number("nameplates.size", 1f) : 1f;
		Vec3 at = entity.getAttachments().getNullable(net.minecraft.world.entity.EntityAttachment.NAME_TAG, 0, entity.getYRot());
		if (s == 1f || at == null) {
			original.call(entity, text, pose, buffers, light, partial);
			return;
		}
		pose.pushPose();
		pose.translate((float) at.x, (float) at.y, (float) at.z);
		pose.scale(s, s, s);
		pose.translate((float) -at.x, (float) -at.y, (float) -at.z);
		original.call(entity, text, pose, buffers, light, partial);
		pose.popPose();
	}
}
