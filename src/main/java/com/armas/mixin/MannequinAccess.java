package com.armas.mixin;

import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Mannequin.class)
public interface MannequinAccess {
	@Invoker("setProfile") void armas$profile(ResolvableProfile p);
	@Invoker("setHideDescription") void armas$plain(boolean on);
	@Invoker("setImmovable") void armas$fixed(boolean on);
}
