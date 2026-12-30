package com.armas.client.mixin;

import com.armas.client.MenuScreen;
import com.armas.client.PauseMenu;
import com.armas.client.WeaponScreen;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Gui.class)
public class GuiMixin {
	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen armas$menu(Screen screen) {
		if (screen instanceof TitleScreen && !Boolean.getBoolean("armas.menuOriginal")) return new MenuScreen();
		if (screen instanceof PauseScreen p && p.showsPauseMenu()) return new PauseMenu();
		if (screen instanceof InventoryScreen) return new WeaponScreen();
		return screen;
	}
}
