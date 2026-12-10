package dev.rool.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.rool.client.Cps;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyMapping.class)
public class KeyMappingMixin {
	/** Every key or mouse press goes through here, which is how the CPS counter sees clicks. */
	@Inject(method = "click", at = @At("HEAD"))
	private static void roolclient$click(InputConstants.Key key, CallbackInfo ci) {
		Cps.onKeyClick(key);
	}
}
