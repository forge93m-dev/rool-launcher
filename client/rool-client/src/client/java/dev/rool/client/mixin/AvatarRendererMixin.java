package dev.rool.client.mixin;

import dev.rool.client.CosmeticLayer;
import dev.rool.client.CosmeticNamed;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
	/** Adds the layer that draws Rool wings and hats to every player renderer. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	@Inject(method = "<init>", at = @At("RETURN"))
	private void roolclient$addLayer(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
		((LivingRendererAccessor) (Object) this).roolclient$addLayer(new CosmeticLayer((RenderLayerParent) (Object) this));
	}

	/** Remembers whose state this is, since the state itself carries no name. */
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
	private void roolclient$name(Avatar entity, AvatarRenderState state, float partialTick, CallbackInfo ci) {
		if (state instanceof CosmeticNamed named) {
			named.roolclient$setName(entity instanceof AbstractClientPlayer player ? player.getGameProfile().name() : null);
			if (dev.rool.client.EmoteStore.emoteOf(named.roolclient$name()) != null) {
				// armour, held things and the cape follow the ordinary body, which is not drawn while dancing
				state.headEquipment = state.chestEquipment = state.legsEquipment = state.feetEquipment = net.minecraft.world.item.ItemStack.EMPTY;
				state.rightHandItemState.clear();
				state.leftHandItemState.clear();
				state.heldOnHead.clear();
				state.showCape = false;
			}
		}
	}
}
