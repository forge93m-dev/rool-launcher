package dev.rool.client.compat.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.rool.client.Look;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class LookMixin {
	@Shadow
	@org.spongepowered.asm.mixin.Final
	private Minecraft minecraft;

	@Unique
	private PostChain roolclient$chain;
	@Unique
	private ResourceLocation roolclient$loaded;
	@Unique
	private int roolclient$w;
	@Unique
	private int roolclient$h;

	/** Rool Look is a post effect of its own, drawn right after the world, next to the game's single slot for spectator effects. */
	@Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V", shift = At.Shift.AFTER))
	private void roolclient$look(DeltaTracker delta, boolean advance, CallbackInfo ci) {
		ResourceLocation wanted = Look.effect();
		if (wanted == null) {
			return;
		}
		ResourceLocation file = ResourceLocation.fromNamespaceAndPath(wanted.getNamespace(), "shaders/post/" + wanted.getPath() + ".json");
		int w = this.minecraft.getWindow().getWidth();
		int h = this.minecraft.getWindow().getHeight();
		try {
			if (file.equals(roolclient$loaded) && roolclient$chain == null) {
				return; // it failed to load once; not tried again every frame
			}
			if (roolclient$chain == null || !file.equals(roolclient$loaded)) {
				if (roolclient$chain != null) {
					roolclient$chain.close();
				}
				roolclient$chain = new PostChain(this.minecraft.getTextureManager(), this.minecraft.getResourceManager(), this.minecraft.getMainRenderTarget(), file);
				roolclient$chain.resize(w, h);
				roolclient$loaded = file;
				roolclient$w = w;
				roolclient$h = h;
			} else if (w != roolclient$w || h != roolclient$h) {
				roolclient$chain.resize(w, h);
				roolclient$w = w;
				roolclient$h = h;
			}
		} catch (Exception e) {
			roolclient$chain = null;
			roolclient$loaded = file;
			dev.rool.client.RoolClient.LOGGER.error("Rool Look failed to load {}", file, e);
			return;
		}
		RenderSystem.disableBlend();
		RenderSystem.disableDepthTest();
		RenderSystem.resetTextureMatrix();
		roolclient$chain.process(delta.getGameTimeDeltaPartialTick(false));
		this.minecraft.getMainRenderTarget().bindWrite(true);
	}
}
