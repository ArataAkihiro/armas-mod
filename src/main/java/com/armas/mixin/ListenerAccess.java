package com.armas.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Un cliente de verdad avisa de que ya ve el mundo; sin eso, nada le hace daño. */
@Mixin(ServerGamePacketListenerImpl.class)
public interface ListenerAccess {
	@Invoker("markClientLoaded") void armas$loaded();
}
