package dev.rool.client.mixin;

import dev.rool.client.RoolClient;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

@Mixin(ChatComponent.class)
public class ChatTweaksMixin {
	private static final DateTimeFormatter H24 = DateTimeFormatter.ofPattern("HH:mm");
	private static final DateTimeFormatter H12 = DateTimeFormatter.ofPattern("h:mm a");

	/** Chat Tweaks: the time in front of every message. */
	@ModifyVariable(method = "addMessage", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private Component roolclient$timestamp(Component message) {
		if (!RoolClient.config.flag("chattweaks", false) || !RoolClient.config.flag("chat.time", true)) {
			return message;
		}
		String t = LocalTime.now().format(RoolClient.config.flag("chat.12h", false) ? H12 : H24);
		return Component.literal("[" + t + "] ").withStyle(ChatFormatting.GRAY).append(message);
	}

	/** Chat Tweaks: how many lines the chat remembers. */
	@ModifyConstant(method = {"addMessageToDisplayQueue", "addMessageToQueue"}, constant = @Constant(intValue = 100))
	private int roolclient$history(int vanilla) {
		return RoolClient.config.flag("chattweaks", false) ? Math.round(RoolClient.config.number("chat.history", 300f)) : vanilla;
	}
}
