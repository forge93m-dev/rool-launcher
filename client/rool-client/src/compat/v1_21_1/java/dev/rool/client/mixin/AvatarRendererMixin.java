package dev.rool.client.mixin;

import dev.rool.client.CosmeticLayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerRenderer.class)
public abstract class AvatarRendererMixin {
	/** Adds the layer that draws Rool wings and hats to every player renderer. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	@Inject(method = "<init>", at = @At("RETURN"))
	private void roolclient$addLayer(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
		((LivingRendererAccessor) (Object) this).roolclient$addLayer(new CosmeticLayer((RenderLayerParent) (Object) this));
	}
}
