package com.armas;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.player.Player;

/** Quién está tumbado o deslizándose. El anfitrión tiene cliente y servidor a la vez, por eso van separados. */
public final class Stance {
	private static final Set<UUID> SERVER = ConcurrentHashMap.newKeySet();
	/** Solo para el jugador de este cliente; a los demás se les ve por la pose que envía el servidor. */
	public static volatile boolean mine;

	public static boolean down(Player p) { return (p.level().isClientSide() ? mine : SERVER.contains(p.getUUID())) && !p.isInWater() && !p.isFallFlying() && !p.isPassenger() && !p.isSpectator(); }
	public static void set(Player p, boolean on) { if (on && p.isAlive()) SERVER.add(p.getUUID()); else SERVER.remove(p.getUUID()); }
	public static void clear() { SERVER.clear(); LEAN.clear(); }

	// ---- inclinarse: -1 izquierda, 1 derecha ----
	private static final java.util.Map<UUID, Integer> LEAN = new ConcurrentHashMap<>();
	/** Lo que este cliente sabe de los demás, y lo que hace su jugador. */
	public static final java.util.Map<UUID, Integer> SEEN = new ConcurrentHashMap<>();
	public static volatile int myLean;
	public static int lean(Player p) {
		int dir = p.level().isClientSide() ? p.isLocalPlayer() ? myLean : SEEN.getOrDefault(p.getUUID(), 0) : LEAN.getOrDefault(p.getUUID(), 0);
		return dir == 0 || !p.isAlive() || p.isSpectator() || p.isSprinting() || p.isPassenger() || p.isFallFlying() || p.getPose() == net.minecraft.world.entity.Pose.SWIMMING ? 0 : dir;
	}
	public static void lean(net.minecraft.server.level.ServerPlayer p, int dir) {
		dir = Integer.signum(dir);
		if (dir == 0) LEAN.remove(p.getUUID()); else LEAN.put(p.getUUID(), dir);
		tell(p.level().getServer(), p.getUUID(), dir);
	}
	private static void tell(net.minecraft.server.MinecraftServer s, UUID who, int dir) {
		for (var o : s.getPlayerList().getPlayers()) if (!o.getUUID().equals(who) && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(o, Net.LeanOf.TYPE)) net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(o, new Net.LeanOf(who, dir));
	}
	/** De vez en cuando se repite, para quien acaba de entrar. */
	static void tick(net.minecraft.server.MinecraftServer s) { if (s.getTickCount() % 40 == 0) LEAN.forEach((id, dir) -> { if (s.getPlayerList().getPlayer(id) == null) LEAN.remove(id); else tell(s, id, dir); }); }
	/** Cuánto se desplazan los ojos; se queda corto si hay una pared. */
	public static net.minecraft.world.phys.Vec3 shift(Player p, float amount) {
		if (Math.abs(amount) < .01f) return net.minecraft.world.phys.Vec3.ZERO;
		double a = Math.toRadians(p.getYRot()), s = Math.signum(amount);
		var side = new net.minecraft.world.phys.Vec3(-Math.cos(a) * s, 0, -Math.sin(a) * s); var eye = p.getEyePosition();
		double want = .6 * Math.abs(amount);
		var hit = p.level().clip(new net.minecraft.world.level.ClipContext(eye, eye.add(side.scale(want + .2)), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
		return side.scale(Math.clamp(hit.getLocation().distanceTo(eye) - .2, 0, want)).add(0, -.12 * Math.abs(amount), 0);
	}
}
