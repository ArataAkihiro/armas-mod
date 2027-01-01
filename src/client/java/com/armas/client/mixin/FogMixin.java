package com.armas.client.mixin;

import com.armas.client.Sky;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
public class FogMixin { @Inject(method = "setupFog", at = @At("RETURN")) private void armas$sky(CallbackInfoReturnable<FogData> cir) { Sky.fog(cir.getReturnValue()); } }
