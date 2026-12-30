package com.armas.client.mixin;

import com.armas.client.MenuScreen;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Gui.class)
public class GuiMixin {
	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen armas$menu(Screen screen) {
		return screen instanceof TitleScreen && !Boolean.getBoolean("armas.menuOriginal") ? new MenuScreen() : screen;
	}
}
