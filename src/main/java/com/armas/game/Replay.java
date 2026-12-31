package com.armas.game;

import com.armas.Bots;
import com.armas.Net;
import com.armas.Sounds;
import com.armas.mixin.MannequinAccess;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Repetición de la última baja: se graba siempre lo último que ha pasado y al acabar lo representan maniquíes. */
final class Replay {
	private static final int KEEP = 130, AFTER = 24;
	private record Frame(Vec3 at, float yaw, float pitch, Pose pose, ItemStack held, ItemStack head, ItemStack chest, boolean alive) {}
	private record Shot(UUID by, boolean silenced, int every, List<org.joml.Vector3fc> balls, String cls) {}
	private static final class Tick { final Map<UUID, Frame> who = new HashMap<>(); final List<Shot> shots = new ArrayList<>(); }

	private final ServerLevel level;
	private final List<Tick> tape = new ArrayList<>();
	private Tick open = new Tick();
	private int wait = -1;
	private double head;
	private boolean playing;
	private ServerPlayer killer, victim;
	private String gun = "";
	private final Map<UUID, com.mojang.authlib.GameProfile> faces = new HashMap<>();
	private final Map<UUID, Mannequin> cast = new HashMap<>();
	private ArmorStand camera;
	private int killAt, age;

	Replay(ServerLevel level) { this.level = level; }

	void shot(ServerPlayer p, Net.Trace t, String cls) { if (!playing) open.shots.add(new Shot(p.getUUID(), t.silenced(), t.every(), t.shots(), cls)); }
	/** Se llama una vez por tick mientras se juega. */
	void record(List<ServerPlayer> players) {
		if (playing) return;
		for (ServerPlayer p : players) if (p.level() == level && !p.isSpectator()) { open.who.put(p.getUUID(), new Frame(p.position(), p.getYRot(), p.getXRot(), p.getPose(), p.getMainHandItem().copy(), p.getItemBySlot(EquipmentSlot.HEAD).copy(), p.getItemBySlot(EquipmentSlot.CHEST).copy(), p.isAlive())); faces.put(p.getUUID(), p.getGameProfile()); }
		tape.add(open); open = new Tick();
		if (tape.size() > KEEP) { tape.removeFirst(); killAt--; }
	}
	boolean busy() { return wait >= 0 || playing; }
	boolean playing() { return playing; }

	/** Prepara la repetición; empieza cuando se ha visto caer a la víctima. */
	void begin(ServerPlayer killer, ServerPlayer victim, String gun) { this.killer = killer; this.victim = victim; this.gun = gun; wait = AFTER; killAt = tape.size(); }

	/** Devuelve true en el tick en que termina. */
	boolean tick(List<ServerPlayer> players) {
		if (wait >= 0) { if (--wait < 0) start(); return false; }
		if (!playing) return false;
		int i = (int) head;
		if (i >= tape.size()) { stop(players); return true; }
		Tick t = tape.get(i);
		boolean fresh = head == i;
		cast.forEach((id, m) -> {
			Frame f = t.who.get(id);
			if (f == null) return;
			if (!f.alive) { if (m.isAlive()) { m.setHealth(0); level.broadcastEntityEvent(m, (byte) 3); } return; }
			m.snapTo(f.at.x, f.at.y, f.at.z, f.yaw, f.pitch); m.setYHeadRot(f.yaw); m.setYBodyRot(f.yaw); m.setPose(f.pose);
			if (!ItemStack.matches(m.getMainHandItem(), f.held)) m.setItemSlot(EquipmentSlot.MAINHAND, f.held);
		});
		if (fresh) for (Shot s : t.shots) {
			Mannequin m = cast.get(s.by); if (m == null) continue;
			var trace = new Net.Trace(m.getId(), s.silenced, 1, s.balls);
			for (ServerPlayer p : players) if (ServerPlayNetworking.canSend(p, Net.Trace.TYPE)) ServerPlayNetworking.send(p, trace);
			level.playSound(null, m.getX(), m.getEyeY(), m.getZ(), Sounds.get(s.cls), SoundSource.PLAYERS, 3, 1);
		}
		Frame k = t.who.get(killer.getUUID());
		if (k != null) aim(k);
		if (++age == 4) for (ServerPlayer p : players) if (!Bots.is(p)) { p.setGameMode(GameType.SPECTATOR); p.setCamera(camera); }
		head += i > killAt - 14 && i < killAt + 4 ? .5 : 1; // el momento de la baja, a cámara lenta
		return false;
	}
	private void aim(Frame k) {
		// Por encima de un hombro, el que deje sitio. Con una pared detrás la cabeza taparía la pantalla: entonces se ve por sus ojos
		Vec3 look = Vec3.directionFromRotation(k.pitch, k.yaw), right = Vec3.directionFromRotation(0, k.yaw + 90), eye = k.at.add(0, k.pose == Pose.SWIMMING ? .5 : 1.62, 0), at = null;
		for (double side : new double[] {.75, -.75}) {
			Vec3 to = clip(eye, eye.add(look.scale(-2.3)).add(right.scale(side)).add(0, .25, 0));
			if (to.distanceTo(eye) > 1.6) { at = to; break; }
		}
		if (at == null) at = clip(eye, eye.add(look.scale(.45)));
		camera.snapTo(at.x, at.y - camera.getEyeHeight(), at.z, k.yaw, k.pitch); camera.setYHeadRot(k.yaw);
	}
	private Vec3 clip(Vec3 eye, Vec3 want) { return eye.lerp(level.clip(new ClipContext(eye, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getLocation(), .9); }
	private void start() {
		playing = true; age = 0; head = Math.max(0, killAt - 88);
		Tick first = tape.get((int) head), end = tape.getLast(); Frame k = first.who.getOrDefault(killer.getUUID(), end.who.get(killer.getUUID()));
		if (k == null) { head = tape.size(); return; }
		// Solo salen los que estaban cerca
		faces.forEach((id, face) -> {
			Frame f = first.who.getOrDefault(id, end.who.get(id));
			if (f == null || f.at.distanceTo(k.at) > 90) return;
			Mannequin m = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.EVENT); if (m == null) return;
			((MannequinAccess) m).armas$profile(ResolvableProfile.createResolved(face)); ((MannequinAccess) m).armas$plain(true); ((MannequinAccess) m).armas$fixed(true);
			m.setNoGravity(true); m.snapTo(f.at.x, f.at.y, f.at.z, f.yaw, f.pitch); m.setItemSlot(EquipmentSlot.HEAD, f.head); m.setItemSlot(EquipmentSlot.CHEST, f.chest); m.setItemSlot(EquipmentSlot.MAINHAND, f.held);
			level.addFreshEntity(m); cast.put(id, m);
		});
		camera = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.EVENT);
		camera.setInvisible(true); camera.setNoGravity(true); camera.setSilent(true); aim(k); level.addFreshEntity(camera);
		tell(true);
	}
	private void tell(boolean on) {
		var msg = new Net.Final(on, killer.getScoreboardName(), victim.getScoreboardName(), gun);
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) if (ServerPlayNetworking.canSend(p, Net.Final.TYPE)) ServerPlayNetworking.send(p, msg);
	}
	/** Quita los maniquíes y devuelve la cámara a cada uno. */
	void stop(List<ServerPlayer> players) {
		if (!busy()) return;
		boolean was = playing; wait = -1; playing = false; tape.clear(); open = new Tick();
		cast.values().forEach(m -> m.discard()); cast.clear(); if (camera != null) camera.discard(); camera = null;
		if (was) { for (ServerPlayer p : players) if (!Bots.is(p)) p.setCamera(p); tell(false); }
	}
}
