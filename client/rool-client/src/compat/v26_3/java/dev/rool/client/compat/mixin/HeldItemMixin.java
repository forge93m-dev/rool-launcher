package dev.rool.client.compat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.rool.client.RoolClient;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public class HeldItemMixin {
	@Unique
	private static ItemStack roolclient$current = ItemStack.EMPTY;

	/** Remembers which item is being drawn, for the shield. */
	@Inject(method = "submitArmWithItem", at = @At("HEAD"))
	private void roolclient$remember(PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float a, float b, InteractionHand hand, float c, ItemStack stack, float d, PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		roolclient$current = stack;
	}

	/** Small Items and Low Shield: after the item has been put in place in front of the camera, it is moved and scaled. */
	@Inject(method = "applyItemArmTransform", at = @At("TAIL"))
	private void roolclient$size(PoseStack poseStack, HumanoidArm arm, float equip, CallbackInfo ci) {
		float side = arm == HumanoidArm.RIGHT ? 1f : -1f;
		if (RoolClient.config.flag("lowshield", false) && roolclient$current.is(Items.SHIELD)) {
			poseStack.translate(0f, -RoolClient.config.number("lowshield.amount", 0.2f), 0f);
		}
		if (RoolClient.config.flag("smallitems", false)) {
			poseStack.translate(side * RoolClient.config.number("smallitems.x", 0f), RoolClient.config.number("smallitems.y", 0f), 0f);
			float size = RoolClient.config.number("smallitems.size", 0.7f);
			poseStack.scale(size, size, size);
		}
	}
}
