package dev.rool.client.mixin;

import dev.rool.client.CosmeticNamed;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
public abstract class AvatarRenderStateMixin implements CosmeticNamed {
	@Unique
	private String roolclient$name;

	@Override
	public String roolclient$name() {
		return roolclient$name;
	}

	@Override
	public void roolclient$setName(String name) {
		this.roolclient$name = name;
	}
}
