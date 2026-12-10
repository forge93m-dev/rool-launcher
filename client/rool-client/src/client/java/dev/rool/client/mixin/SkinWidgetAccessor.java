package dev.rool.client.mixin;

import net.minecraft.client.gui.components.PlayerSkinWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerSkinWidget.class)
public interface SkinWidgetAccessor {
	@Accessor("rotationX")
	void roolclient$setRotationX(float v);

	@Accessor("rotationY")
	void roolclient$setRotationY(float v);
}
