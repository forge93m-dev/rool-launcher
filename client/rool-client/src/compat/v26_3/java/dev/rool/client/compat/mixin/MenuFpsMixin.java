package dev.rool.client.compat.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import dev.rool.client.RoolClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
public class MenuFpsMixin {
	/** Outside a world the game holds menus to 60 frames a second, which looks choppy on a fast screen; the menus follow the player's own limit instead. */
	@Inject(method = "getFramerateLimit()I", at = @At("RETURN"), cancellable = true)
	private void roolclient$menuFps(CallbackInfoReturnable<Integer> cir) {
		if (cir.getReturnValueI() != 60 || !RoolClient.config.flag("menufps", true)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			cir.setReturnValue(mc.options.framerateLimit().get());
		}
	}
}
