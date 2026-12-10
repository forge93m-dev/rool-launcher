package dev.rool.client.mixin;

import dev.rool.client.RoolClient;
import dev.rool.client.Zoom;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
	/** While zooming, the scroll wheel changes the zoom level instead of the hotbar slot. */
	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void roolclient$scroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
		if (Zoom.active() && RoolClient.config.zoomScroll && yOffset != 0) {
			Zoom.scroll(yOffset);
			ci.cancel();
		}
	}
}
