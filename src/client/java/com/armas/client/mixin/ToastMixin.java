package com.armas.client.mixin;

import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sin logros, recetas ni tutoriales: no pintan nada en este juego. */
@Mixin(ToastManager.class)
public class ToastMixin {
	@Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
	private void armas$noVanilla(Toast toast, CallbackInfo ci) {
		if (toast instanceof AdvancementToast || toast instanceof RecipeToast || toast instanceof TutorialToast) ci.cancel();
	}
}
