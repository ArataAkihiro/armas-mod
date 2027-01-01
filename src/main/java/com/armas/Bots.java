package com.armas;

import com.armas.game.Game;
import com.armas.mixin.ListenerAccess;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Jugadores que maneja el servidor. Son jugadores de verdad para los modos, el marcador y las armas:
 * disparan, recargan y se curan con las mismas reglas que las personas.
 */
public final class Bots {
	private static final String[] NAMES = {"Lobo", "Cobra", "Halcón", "Oso", "Zorro", "Lince", "Cuervo", "Puma", "Jabalí", "Víbora", "Toro", "Búho", "Tejón", "Gamo", "Mamba"};
	// Por dificultad
	private static final int[] REACT = {17, 11, 6, 3}, PAUSE = {17, 11, 7, 4};
	private static final double[] WOBBLE = {5.2, 2.9, 1.6, .8}, TURN = {9, 15, 24, 38}, SIGHT = {42, 58, 75, 95}, HEAD = {0, .06, .2, .4};

	/** Carácter de cada bot, siempre el mismo para cada nombre: así se les acaba conociendo. */
	public enum Style {
		/** Va de frente. */ ASALTO("smg", "sg", "ar"), /** Busca sitios altos y espera. */ TIRADOR("sr", "dmr"), /** Va con los suyos. */ APOYO("lmg", "ar"), /** Rodea. */ FLANCO("smg", "ar");
		private final List<String> guns;
		Style(String... guns) { this.guns = List.of(guns); }
		public boolean likes(String cls) { return guns.contains(cls); }
	}
	public static Style style(ServerPlayer p) { String n = p.getScoreboardName().replace("Bot ", ""); for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(n)) return Style.values()[i % 4]; return Style.ASALTO; }

	private static final Map<UUID, Mind> MINDS = new LinkedHashMap<>();
	/** Mientras entra o sale un bot no se avisa por el chat. */
	public static boolean quiet;

	/** No tiene a nadie al otro lado: todo lo que se le envía se descarta. */
	private static final class Silent extends Connection {
		Silent() { super(PacketFlow.SERVERBOUND); }
		@Override public void send(Packet<?> p) {}
		@Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener l) {}
		@Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener l, boolean flush) {}
		@Override public void flushChannel() {}
		@Override public void tick() {}
		@Override public boolean isConnected() { return true; }
		@Override public boolean isMemoryConnection() { return true; }
		@Override public void setReadOnly() {}
		@Override public void handleDisconnection() {}
		@Override public java.net.SocketAddress getRemoteAddress() { return new java.net.InetSocketAddress("127.0.0.1", 1); }
		@Override public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> i, T l) {}
		@Override public void setupOutboundProtocol(ProtocolInfo<?> i) {}
	}

	public static boolean is(Entity e) { return e instanceof ServerPlayer && MINDS.containsKey(e.getUUID()); }
	public static Mind mind(ServerPlayer p) { return MINDS.get(p.getUUID()); }
	public static List<ServerPlayer> all() { return MINDS.values().stream().map(m -> m.p).toList(); }
	public static int count() { return MINDS.size(); }
	public static void clear() { MINDS.clear(); Nav.forget(); }

	public static ServerPlayer add(MinecraftServer s) {
		String name = null;
		for (String n : NAMES) if (s.getPlayerList().getPlayerByName("Bot " + n) == null) { name = "Bot " + n; break; }
		if (name == null) return null;
		GameProfile who = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)), name);
		var d = ClientInformation.createDefault();
		var info = new ClientInformation(d.language(), 2, d.chatVisibility(), d.chatColors(), 127, d.mainHand(), d.textFilteringEnabled(), d.allowsListing(), d.particleStatus());
		ServerPlayer p = new ServerPlayer(s, s.overworld(), who, info);
		Mind m = new Mind(p); MINDS.put(who.id(), m);
		quiet = true;
		try { s.getPlayerList().placeNewPlayer(new Silent(), p, CommonListenerCookie.createInitial(who, false)); } finally { quiet = false; }
		m.awake();
		return p;
	}
	public static void remove(ServerPlayer p) {
		quiet = true;
		try { p.stopRiding(); Game.gone(p); p.connection.onDisconnect(new DisconnectionDetails(Component.empty())); } finally { quiet = false; MINDS.remove(p.getUUID()); }
	}

	/** Mete o saca bots poco a poco hasta tener los que tocan. */
	public static void fit(MinecraftServer s, int want, java.util.function.Supplier<ServerPlayer> spare) {
		if (MINDS.size() < want) add(s);
		else if (MINDS.size() > want) { ServerPlayer p = spare.get(); remove(p == null ? new ArrayList<>(all()).getLast() : p); }
	}

	/** Un disparo se oye: quien esté cerca se gira hacia él. */
	static void heard(ServerPlayer by, double radius) {
		for (Mind m : MINDS.values()) if (m.p != by && m.p.level() == by.level() && m.p.distanceTo(by) < radius && Game.active() && Game.current().hostile(m.p, by) && (m.noise == null || m.rnd.nextInt(4) == 0)) { m.noise = by.position(); m.noiseAt = m.now; }
	}
	static void dazzle(ServerPlayer p, int ticks) { Mind m = mind(p); if (m != null) m.blind = m.now + ticks; }

	static void tick(MinecraftServer s) { for (Mind m : List.copyOf(MINDS.values())) m.tick(s.getTickCount()); }

	/** Lo que piensa un bot. Los modos pueden leerlo y cambiar su destino. */
	public static final class Mind {
		public ServerPlayer p;
		public final RandomSource rnd = RandomSource.create();
		public LivingEntity target;
		public Vec3 goal;
		/** Quieto en su sitio: las presas escondidas o quien coloca la bomba. */
		public boolean still;
		/** Memoria libre para cada modo. */
		public int job, jobAt;
		private int now, seenAt = -999, spotted, blind, noiseAt, dead, goalAt, pathAt, stuck, strafe = 1, strafeAt, fireAt, burst, errAt, coverAt, hurtAt = -999, hideUntil, campUntil, tossAt, noCar, jam, jams;
		private Vec3 lastSeen, noise, flank, safe; private int safeAt; private Vehicle car;
		private Vec3 was = Vec3.ZERO;
		private float errYaw, errPitch;
		private List<BlockPos> path = List.of();
		private int at;

		Mind(ServerPlayer p) { this.p = p; }
		private void awake() { p.hasChangedDimension(); ((ListenerAccess) p.connection).armas$loaded(); }
		public void forget() { target = null; goal = null; lastSeen = null; noise = null; flank = null; safe = null; car = null; hideUntil = campUntil = 0; path = List.of(); still = false; job = 0; }
		/** Va a ese sitio desde ya. */
		public void go(Vec3 to) { if (goal == null || goal.distanceToSqr(to) > 2) { goal = to; goalAt = now; path = List.of(); pathAt = 0; } }
		private int skill() { return Math.clamp(Match.level, 0, 3); }

		void tick(int now) {
			this.now = now;
			p = p.connection.player;
			awake();
			p.xxa = p.zza = 0; p.setJumping(false);
			if (!p.isAlive()) {
				if (++dead > 22) { dead = 0; forget(); p.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN)); p = p.connection.player; awake(); }
				else p.doTick();
				return;
			}
			dead = 0;
			if (Game.active() && !p.isSpectator() && !p.isPassenger()) { Game.current().think(p, this); if (!Game.current().drives(p, this)) act(); }
			else if (Game.active() && !p.isSpectator() && p.getVehicle() instanceof Vehicle v && !v.plane()) { Game.current().think(p, this); ride(v); }
			p.doTick();
			if (now % 8 == 0) p.level().getChunkSource().move(p);
		}

		private void act() {
			Game g = Game.current();
			if ((now + p.getId()) % 3 == 0) sense(g);
			if (now % 50 == 0 && g.scene() != null) { int s = com.armas.game.Scene.sky(); g.lamp(p, (s == 1 || s == 4) && style(p) != Style.TIRADOR && target == null && p.getId() % 2 == 0); } // de noche, la mitad patrulla con linterna y la apaga al pelear
			boolean armed = g.canFight(p) && arm(g);
			boolean sees = target != null && now - seenAt <= 4;
			if (flee()) return;
			if (p.isUsingItem()) { if (sees && p.getHealth() < 14 && p.distanceTo(target) < 12) p.stopUsingItem(); else { p.setSprinting(false); return; } }
			if (sees && armed && p.getMainHandItem().getItem() instanceof GunItem) { fight(g); return; } // si acaba de soltar la venda, saca el arma en el tic siguiente
			burst = 0;
			if (!armed && target != null && g.canFight(p) && claw(g, sees)) return;
			if (!still && p.getHealth() < p.getMaxHealth() * .55 && now - seenAt > 30 && heal()) return;
			if (armed && p.getMainHandItem().getItem() instanceof GunItem gun && GunItem.ammo(p.getMainHandItem()) < gun.magSize(p.getMainHandItem()) * .6) Combat.reload(p);
			if (still) { p.setSprinting(false); if (now % 40 == 0) errYaw = p.getYRot() + rnd.nextInt(121) - 60; turn(errYaw, 0, 4); return; }
			// A cubierto: aprovecha para curarse o recargar antes de volver a asomarse
			if (now < hideUntil && !g.rush(p)) { if (lastSeen != null) turnTo(lastSeen.add(0, 1.4, 0), 12); if (goal != null && p.position().distanceTo(goal) > 1) walk(false); return; }
			if (lastSeen != null) { // lo ha perdido de vista: le tira algo, lo rodea o va a por él
				if (!g.rush(p)) {
					if (now - seenAt > 10 && now > tossAt && rnd.nextInt(5) <= skill()) lob(g, lastSeen, "granada", "molotov", "aturdidora");
					if (now - seenAt < 12 && flank == null && skill() > 0 && rnd.nextInt(style(p) == Style.FLANCO ? 6 : 30) == 0) flank = around(lastSeen);
					if (flank != null && (p.position().distanceTo(flank) < 2 || now - seenAt > 200)) flank = null;
					if (flank != null) go(flank); else if (style(p) != Style.TIRADOR || now - seenAt > 60) go(lastSeen); else { turnTo(lastSeen.add(0, 1.4, 0), 10); return; }
				}
				if (now - seenAt > 240 || flank == null && now - seenAt > 130 || p.position().distanceTo(lastSeen) < 2) { lastSeen = null; target = null; goal = null; }
			} else if (noise != null && !g.rush(p)) {
				if (now - noiseAt > 160 || p.position().distanceTo(noise) < 6) { noise = null; goal = null; } else go(noise);
			}
			if (goal == null || now - goalAt > 500) { goal = g.goal(p, this); goalAt = now; path = List.of(); pathAt = 0; campUntil = 0; }
			if (goal == null) return;
			if (board(g)) return;
			boolean there = p.position().distanceTo(goal) < 1.6;
			if (there && campUntil == 0) campUntil = now + (style(p) == Style.TIRADOR && !g.rush(p) ? 100 + rnd.nextInt(160) : 1);
			if (there) { if (g.wait(p, this) || now < campUntil) { p.setSprinting(false); if (now % 30 == 0) errYaw = p.getYRot() + rnd.nextInt(161) - 80; turn(errYaw, 0, 7); } else goal = null; return; }
			walk(true);
		}

		// ---- sentidos ----
		private boolean clear(Vec3 from, Vec3 to) { return p.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS && !Grenades.smoky(p.level(), from, to); }
		public boolean sees(LivingEntity e) { Vec3 eye = p.getEyePosition(); return clear(eye, e.getEyePosition()) || clear(eye, e.position().add(0, e.getBbHeight() * .45, 0)); }
		private void sense(Game g) {
			if (now < blind) { target = null; return; }
			double range = SIGHT[skill()];
			Vec3 look = p.getLookAngle();
			var near = g.foes(p).stream().filter(e -> e.isAlive() && e.level() == p.level() && e.distanceTo(p) < com.armas.game.Scene.sight(range, g.lit(e))).sorted(Comparator.comparingDouble(e -> e.distanceToSqr(p) * (e == target ? .4 : 1))).limit(12).toList();
			for (LivingEntity e : near) {
				double d = e.distanceTo(p); Vec3 to = e.getEyePosition().subtract(p.getEyePosition()).normalize();
				boolean aware = e == target && now - seenAt < 60 || d < 4 || look.dot(to) > .35;
				if (!aware || !g.spots(p, e) || !sees(e)) continue;
				if (e != target || now - seenAt > 40) spotted = now + (int) (rnd.nextInt(4) + d / 14);
				target = e; seenAt = now; lastSeen = e.position(); noise = null;
				return;
			}
			if (target != null && !target.isAlive()) { target = null; lastSeen = null; goal = null; }
		}
		/** Le han dado: se gira hacia quien ha sido. */
		public void hurtBy(LivingEntity e) { hurtAt = now; if (target == null || now - seenAt > 20) { target = e; lastSeen = e.position(); turnTo(e.getEyePosition(), 90); } }

		// ---- combate ----
		private boolean arm(Game g) {
			var inv = p.getInventory();
			if (p.isUsingItem()) return true;
			int best = -1;
			for (int i : new int[] {0, 1, 2}) if (inv.getItem(i).getItem() instanceof GunItem gun && (g.refills(p) || GunItem.ammo(inv.getItem(i)) > 0 || Combat.reserve(p, gun) > 0)) { best = i; break; }
			if (best < 0) return false;
			if (inv.getSelectedSlot() != best) Inv.select(p, best);
			GunItem gun = (GunItem) inv.getItem(best).getItem();
			if (GunItem.ammo(inv.getItem(best)) == 0) {
				if (Combat.reserve(p, gun) == 0) for (int i = 9; i < 36; i++) if (inv.getItem(i).isEmpty()) { inv.setItem(i, new ItemStack(Armas.ITEMS.get("ammo_" + gun.stats.ammo()), 60)); break; }
				Combat.reload(p);
			}
			return true;
		}
		/** Sin arma de fuego: a por él con lo que lleve en la mano, o granadas si las tiene. */
		private boolean claw(Game g, boolean sees) {
			var inv = p.getInventory(); if (!(inv.getItem(5).getItem() instanceof MeleeItem)) return false;
			if (inv.getSelectedSlot() != 5) Inv.select(p, 5);
			if (!sees) return false;
			double d = p.distanceTo(target);
			if (d > 7 && now > tossAt && lob(g, target.position(), "granada", "molotov")) return true;
			turnTo(target.position().add(0, target.getBbHeight() * .7, 0), TURN[skill()] * 1.6);
			if (d < 2.7 && now >= fireAt) { Combat.melee(p); fireAt = now + 11 + PAUSE[skill()] / 2; }
			if (d > 1.3) { go(target.position()); walk(false); p.setSprinting(p.zza > .7); if (d < 5 && d > 2.5 && p.onGround() && rnd.nextInt(12) == 0) p.setJumping(true); }
			return true;
		}
		private boolean heal() {
			for (int i : new int[] {4, 3}) if (p.getInventory().getItem(i).getItem() instanceof HealItem h) { Inv.select(p, i); h.use(p.level(), p, InteractionHand.MAIN_HAND); return p.isUsingItem(); }
			return false;
		}
		/** Lanza una granada calculando el arco, si no hay compañeros donde va a caer. */
		private boolean lob(Game g, Vec3 at, String... kinds) {
			double d = p.position().distanceTo(at); tossAt = now + 25;
			if (d < 7 || d > 27 || skill() == 0 && rnd.nextBoolean()) return false;
			ItemStack s = ItemStack.EMPTY;
			for (String k : kinds) for (int i = 6; i < 9 && s.isEmpty(); i++) if (p.getInventory().getItem(i).getItem() instanceof ThrowItem t && t.id.equals(k)) s = p.getInventory().getItem(i);
			if (s.isEmpty() || p.level().players().stream().anyMatch(o -> o != p && o.isAlive() && !o.isSpectator() && !g.hostile(p, o) && o.position().distanceTo(at) < 7)) return false;
			Vec3 to = at.subtract(p.getEyePosition()); float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z)), pitch = Grenades.arc(p, at, yaw);
			if (pitch > 90) return false;
			float y = p.getYRot(), x = p.getXRot(); p.setYRot(yaw + (float) rnd.nextGaussian() * (4 - skill())); p.setXRot(pitch); Grenades.toss(p, s); p.setYRot(y); p.setXRot(x);
			tossAt = now + 160 + rnd.nextInt(160);
			return true;
		}
		/** Si tiene una granada o fuego cerca, se aparta. */
		private boolean flee() {
			if (skill() == 0 || still) return false;
			if (now % 4 == 0) { Vec3 bad = Grenades.threat(p); if (bad != null && (safe == null || now > safeAt)) { safe = Nav.of(p.level()).around(p.position(), 8).stream().map(b -> Vec3.atBottomCenterOf(b)).max(Comparator.comparingDouble(v -> Math.min(9, v.distanceTo(bad)) + (clear(bad.add(0, .4, 0), v.add(0, 1, 0)) ? 0 : 4) - v.distanceTo(p.position()) * .3)).orElse(null); safeAt = now + 30; } }
			if (safe == null) return false;
			if (now > safeAt || p.position().distanceTo(safe) < 1.2) { safe = null; goal = null; return false; }
			go(safe); walk(true); return true;
		}
		/** Un sitio a su costado y fuera de su vista desde el que entrarle. */
		private Vec3 around(Vec3 at) {
			var cells = new ArrayList<>(Nav.of(p.level()).around(at, 13)); Vec3 eye = at.add(0, 1.6, 0), me = p.position().subtract(at).multiply(1, 0, 1).normalize(); Vec3 best = null; double score = 0;
			for (int i = 0; i < 26 && !cells.isEmpty(); i++) {
				Vec3 v = Vec3.atBottomCenterOf(cells.get(rnd.nextInt(cells.size()))), d = v.subtract(at).multiply(1, 0, 1); double far = d.length(); if (far < 6) continue;
				double side = 1 - me.dot(d.normalize()), s = side + (clear(eye, v.add(0, 1.4, 0)) ? 0 : .8); // detrás suma 2; de frente, nada
				if (side > .6 && s > score) { score = s; best = v; }
			}
			return best;
		}

		// ---- al volante ----
		/** Con un trecho largo por delante y un coche libre cerca, lo coge. */
		private boolean board(Game g) {
			if (car != null && (car.isRemoved() || !car.getPassengers().isEmpty() || p.distanceTo(car) > 24)) { car = null; noCar = now + 200; }
			if (car == null) {
				if (now < noCar || now % 20 != 0 || g.rush(p) && skill() < 2 || p.position().distanceTo(goal) < 30 || !g.travels(p)) return false;
				car = g.cars().stream().filter(v -> !v.isRemoved() && !v.kind.id().equals("barca") && v.getPassengers().isEmpty() && v.health() > .4 && v.distanceTo(p) < 20).min(Comparator.comparingDouble(v -> v.distanceTo(p))).orElse(null);
				if (car == null) return false;
				jam = now + 300;
			}
			if (now > jam) { car = null; noCar = now + 400; goal = null; return false; }
			if (p.distanceTo(car) < 3.4) { p.startRiding(car); car = null; jams = 0; jam = 0; path = List.of(); pathAt = 0; return true; }
			Vec3 keep = goal; goal = car.position(); walk(true); goal = keep; return true;
		}
		private void leave(Vehicle v) { v.botGas = v.botWheel = 0; v.botBrake = true; p.stopRiding(); noCar = now + 300; goal = null; path = List.of(); }
		private void ride(Vehicle v) {
			Game g = Game.current();
			if ((now + p.getId()) % 3 == 0) sense(g);
			boolean sees = target != null && now - seenAt <= 4;
			if (v.getControllingPassenger() != p) { // de copiloto: dispara, y se baja si el viaje ha terminado
				if (sees && g.canFight(p) && arm(g)) { boolean was = still; still = true; fight(g); still = was; }
				jam = v.pace() > .05 && v.getControllingPassenger() != null ? now : jam; if (now - jam > 60 && !(v.getControllingPassenger() != null && Game.current().rush(p))) leave(v); // en la huida esperan sentados a que arranque
				return;
			}
			if (v.health() < .3 || sees && p.distanceTo(target) < 34 && !g.rush(p) && now - hurtAt < 30) { if (v.pace() > .25) { v.botGas = -1; v.botBrake = true; } else leave(v); return; }
			if (goal == null || now - goalAt > 500) { goal = g.goal(p, this); goalAt = now; path = List.of(); }
			if (goal == null || p.position().multiply(1, 0, 1).distanceTo(goal.multiply(1, 0, 1)) < 9) { goal = g.goal(p, this); goalAt = now; path = List.of(); if (goal == null || p.position().distanceTo(goal) < 25 || !g.travels(p)) { v.botGas = 0; v.botBrake = true; if (v.pace() < .15) leave(v); return; } }
			if (path.isEmpty() || now - pathAt > 40) { path = Nav.of(p.level()).path(v.position(), goal); at = 0; pathAt = now; if (path.isEmpty()) { leave(v); return; } }
			while (at < path.size() - 1 && Math.hypot(path.get(at).getX() + .5 - v.getX(), path.get(at).getZ() + .5 - v.getZ()) < 4) at++;
			Vec3 to = Vec3.atBottomCenterOf(path.get(Math.min(path.size() - 1, at + 1))).subtract(v.position());
			float off = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-to.x, to.z)) - v.getYRot());
			if (now < jam) { v.botGas = -1; v.botWheel = off > 0 ? -1 : 1; v.botBrake = false; return; } // marcha atrás tras un choque
			v.botWheel = Mth.clamp(off / 22, -1, 1); v.botBrake = Math.abs(off) > 60 && v.pace() > .35; v.botGas = Math.abs(off) > 45 && v.pace() > .3 ? 0 : v.pace() > .62 ? .3f : 1;
			if (now % 20 == 0) { if (v.position().distanceTo(was) < .8) { jam = now + 22; path = List.of(); if (++jams > 4) leave(v); } else if (jams > 0 && v.position().distanceTo(was) > 4) jams--; was = v.position(); }
		}

		public void turnTo(Vec3 at, double speed) { Vec3 d = at.subtract(p.getEyePosition()); turn((float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))), speed); }
		private void turn(float yaw, float pitch, double speed) {
			float dy = Mth.wrapDegrees(yaw - p.getYRot()), dp = pitch - p.getXRot(), k = (float) Math.min(1, speed / Math.max(.01, Math.hypot(dy, dp)));
			p.setYRot(p.getYRot() + dy * k); p.setXRot(Mth.clamp(p.getXRot() + dp * k, -90, 90)); p.setYHeadRot(p.getYRot());
		}

		private void fight(Game g) {
			ItemStack held = p.getMainHandItem(); if (!(held.getItem() instanceof GunItem gun)) return; GunStats s = gun.stats;
			int k = skill(); double d = p.distanceTo(target);
			boolean head = (p.getId() + now / 60) % 100 < HEAD[k] * 100;
			// Adelanta la mira lo que tarda la bala; con menos nivel, a medias
			double fly = d / (s.speed() / 60.0); Vec3 move = target.position().subtract(target.xo, target.yo, target.zo).multiply(1, 0, 1);
			Vec3 aim = (head ? target.getEyePosition() : target.position().add(0, target.getBbHeight() * .62, 0)).add(move.scale(fly * (k == 0 ? .3 : k == 1 ? .7 : 1))).add(0, .0123 * fly * fly, 0);
			if (now >= errAt) { double settle = 1 + 2.2 * Math.exp(-(now - spotted) / 22.0), w = WOBBLE[k] * settle * (1 + move.length() * 2) * (d < 6 ? 1.6 : 1); errYaw = (float) (rnd.nextGaussian() * w); errPitch = (float) (rnd.nextGaussian() * w * .45); errAt = now + 6 + rnd.nextInt(9); }
			Vec3 to = aim.subtract(p.getEyePosition());
			float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z)) + errYaw, pitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))) + errPitch;
			turn(yaw, pitch, TURN[k]);
			double off = Math.hypot(Mth.wrapDegrees(yaw - p.getYRot()), pitch - p.getXRot());
			boolean reloading = GunItem.ammo(held) == 0;
			if (!reloading && now >= fireAt && now - spotted > REACT[k] && off < 4 && d < 110) {
				Combat.fire(p, new Net.Fire(p.getYRot(), p.getXRot(), d > 7));
				if (burst <= 0) burst = s.auto() ? 4 + rnd.nextInt(d < 12 ? 9 : 4) : 1 + rnd.nextInt(3);
				if (--burst <= 0) fireAt = now + PAUSE[k] + rnd.nextInt(6); else if (!s.auto()) fireAt = now + 3 + rnd.nextInt(4);
			}
			// Se mueve mientras dispara; con el cargador vacío o malherido busca dónde cubrirse
			if (g.rush(p) && goal != null) { walk(false); return; }
			if (still) return;
			boolean hit = now - hurtAt < 12 && burst <= 0 && rnd.nextInt(100) < new int[] {0, 5, 11, 16}[k] / (style(p) == Style.ASALTO ? 3 : 1);
			if ((reloading || p.getHealth() < 7 || hit) && k > 0 && now > coverAt) {
				coverAt = now + 60; Vec3 c = cover();
				if (c != null) { goal = c; goalAt = now; path = List.of(); pathAt = 0; hideUntil = now + 35 + rnd.nextInt(30); if (p.getHealth() < 9 && now > tossAt) lob(g, target.position(), "humo", "aturdidora"); }
			}
			if (now < hideUntil && goal != null) { walk(false); return; }
			double want = switch (s.cls()) { case "sg" -> 7; case "smg", "pistol" -> 13; case "sr" -> 45; case "dmr" -> 34; default -> 24; };
			if (d > want * 1.4) { go(target.position()); walk(false); return; }
			goal = null; path = List.of();
			if (now >= strafeAt) { strafe = rnd.nextInt(5) == 0 ? 0 : rnd.nextBoolean() ? 1 : -1; strafeAt = now + 12 + rnd.nextInt(24); if (k > 1 && rnd.nextInt(6) == 0 && p.onGround()) p.setJumping(true); }
			Vec3 side = new Vec3(-to.z, 0, to.x).normalize().scale(strafe), dir = side.add(new Vec3(to.x, 0, to.z).normalize().scale(d < want * .4 ? -.7 : 0));
			if (dir.lengthSqr() > .01 && Nav.of(p.level()).cell(p.position().add(dir.scale(.9))) instanceof BlockPos c && Math.abs(c.getY() - p.getY()) < 1.2) push(dir, .8f); else strafe = -strafe;
			p.setSprinting(false);
		}
		private Vec3 cover() {
			Vec3 eye = target.getEyePosition();
			return Nav.of(p.level()).around(p.position(), 9).stream().map(b -> Vec3.atBottomCenterOf(b)).filter(v -> !clear(eye, v.add(0, 1.5, 0))).min(Comparator.comparingDouble(v -> v.distanceToSqr(p.position()))).orElse(null);
		}

		// ---- andar ----
		private void push(Vec3 dir, float force) {
			Vec3 d = dir.multiply(1, 0, 1).normalize(); double a = Math.toRadians(p.getYRot());
			p.zza = (float) (d.z * Math.cos(a) - d.x * Math.sin(a)) * force; p.xxa = (float) (d.x * Math.cos(a) + d.z * Math.sin(a)) * force;
		}
		private void walk(boolean look) {
			Nav nav = Nav.of(p.level());
			if (path.isEmpty() && now >= pathAt || at >= path.size() && now >= pathAt || now - pathAt > 60) { path = nav.path(p.position(), goal); at = 0; pathAt = now + 8 + rnd.nextInt(8); if (path.isEmpty() && !p.isInWater()) { goal = null; return; } }
			while (at < path.size() && Math.hypot(path.get(at).getX() + .5 - p.getX(), path.get(at).getZ() + .5 - p.getZ()) < .45 && Math.abs(path.get(at).getY() - p.getY()) < 1.3) at++;
			Vec3 next = at < path.size() ? Vec3.atBottomCenterOf(path.get(at)) : goal, dir = next.subtract(p.position()).multiply(1, 0, 1);
			if (dir.lengthSqr() < .04) { if (at >= path.size()) goal = null; return; }
			if (look) { int far = Math.min(path.size() - 1, at + 3); Vec3 see = far >= 0 && at < path.size() ? Vec3.atBottomCenterOf(path.get(far)) : next; Vec3 v = see.subtract(p.position()); turn((float) Math.toDegrees(Math.atan2(-v.x, v.z)), (float) Mth.clamp(-Math.toDegrees(Math.atan2(v.y, Math.max(2, Math.hypot(v.x, v.z)))), -30, 30), 16); }
			push(dir, 1);
			p.setSprinting(look && p.zza > .7);
			double up = at < path.size() ? nav.floor(path.get(at)) - p.getY() : 0;
			if (p.isInWater() || p.onGround() && up > .6 && dir.length() < 1.3) p.setJumping(true);
			// Atascado: salta, y si no sirve busca otra ruta
			if (now % 15 == 0) { if (p.position().distanceTo(was) < .5) { if (++stuck > 1) { path = List.of(); pathAt = 0; } if (stuck > 4) { goal = null; stuck = 0; } p.setJumping(true); } else stuck = 0; was = p.position(); }
		}
	}
}
