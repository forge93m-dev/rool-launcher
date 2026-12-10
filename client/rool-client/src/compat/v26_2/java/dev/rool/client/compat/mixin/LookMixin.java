package dev.rool.client.compat.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import dev.rool.client.Look;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class LookMixin {
	@Shadow
	@org.spongepowered.asm.mixin.Final
	private Minecraft minecraft;
	@Shadow
	@org.spongepowered.asm.mixin.Final
	private CrossFrameResourcePool resourcePool;
	@Shadow
	@org.spongepowered.asm.mixin.Final
	private RenderTarget mainRenderTarget;

	/** This version has one slot for post effects (used when spectating a mob), so Rool Look is drawn on its own right after the world. */
	@Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V", shift = At.Shift.AFTER))
	private void roolclient$look(DeltaTracker delta, boolean advance, CallbackInfo ci) {
		Identifier look = Look.effect();
		if (look == null) {
			return;
		}
		PostChain chain = this.minecraft.getShaderManager().getPostChain(look, LevelTargetBundle.MAIN_TARGETS);
		if (chain != null) {
			chain.process(this.mainRenderTarget, this.resourcePool);
		}
	}
}
