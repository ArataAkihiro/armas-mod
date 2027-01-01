package com.armas.game;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.Net;
import com.armas.Vehicle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/** Battle royale: planeo, cajas de botín, zona que se cierra, suministros y zombies en los mejores sitios. */
public final class Royale extends Game {
	private enum State { LOBBY, COUNTDOWN, PLAY, END }
	private static final int[] SIZE = {460, 230, 130, 70, 32, 6}, WAIT = {90, 60, 45, 30, 20}, CLOSE = {60, 45, 35, 30, 30};
	private static final float[] BURN = {.5f, 1, 2, 3, 5}; // vida por segundo fuera de la zona, según la fase

	private final Island map;
	private final Map<BlockPos, Integer> crates = new HashMap<>();
	private final Set<UUID> playing = new HashSet<>(), gliding = new HashSet<>();
	private final Map<UUID, Integer> kills = new HashMap<>();
	private final Set<Island.Place> awake = new HashSet<>();
	private final List<Husk> husks = new ArrayList<>();
	private final List<BlockPos> drops = new ArrayList<>();
	private State state = State.LOBBY;
	private int timer, phase, started;
	private boolean closing, fromLobby;

	Royale(MinecraftServer server) {
		super(server, "royale");
		level.getGameRules().set(GameRules.KEEP_INVENTORY, false, server); // quien cae suelta su botín
		level.getGameRules().set(GameRules.ELYTRA_MOVEMENT_CHECK, false, server);
		map = map("royale", () -> new Island(level, rnd));
		drawMap(); // con el terreno recién hecho aún en memoria
		border(0, 0, SIZE[0]);
		hold(level, -Island.R, -Island.R, Island.R, Island.R, true); // los vehículos aparcados no se guardan: que no se descarguen
	}

	// ---- avión y vehículos ----
	private static final int FLIGHT = 340;
	private static final double AIR = 200;
	private Vehicle plane;
	private int air;
	private Vec3 routeA = Vec3.ZERO, routeB = Vec3.ZERO;
	private final Set<UUID> aboard = new HashSet<>();
	private final Map<UUID, Integer> jumped = new HashMap<>();
	private final List<Vehicle> rides = new ArrayList<>();
	public List<Vehicle> rides() { return rides; }
	public Vehicle plane() { return plane; }

	private void takeOff(List<ServerPlayer> players) {
		// Una recta que pasa cerca del centro, distinta en cada partida
		double a = rnd.nextDouble() * Math.PI * 2, off = rnd.nextInt(91) - 45;
		Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a)), side = new Vec3(-dir.z, 0, dir.x).scale(off).add(0, AIR, 0);
		routeA = side.subtract(dir.scale(170)); routeB = side.add(dir.scale(170)); air = 0;
		float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
		aboard.clear(); jumped.clear();
		for (ServerPlayer p : players) if (com.armas.Bots.is(p)) plan(p);
		for (ServerPlayer p : players) { p.teleportTo(level, routeA.x, routeA.y, routeA.z, Set.of(), yaw, 15, true); p.getAttribute(Attributes.CAMERA_DISTANCE).setBaseValue(24); aboard.add(p.getUUID()); }
		plane = Vehicle.spawn(level, "avion", routeA.x, routeA.y, routeA.z, yaw);
		for (ServerPlayer p : players) { p.startRiding(plane, true, false); title(p, "Elige dónde saltar", "Pulsa espacio cuando quieras"); }
	}
	private void fly() {
		if (plane == null) return;
		air++;
		Vec3 at = routeA.lerp(routeB, Math.min(1, air / (double) FLIGHT));
		plane.setPos(at.x, at.y, at.z);
		for (ServerPlayer p : List.copyOf(all())) {
			if (!aboard.contains(p.getUUID())) continue;
			if (p.getVehicle() == plane) plane.positionRider(p);
			if (!p.isAlive()) aboard.remove(p.getUUID());
			else if (p.getVehicle() != plane || air > 25 && p.getLastClientInput().jump() || com.armas.Bots.is(p) && air >= jumpAt.getOrDefault(p.getUUID(), 60) || air >= FLIGHT || plane.isRemoved()) drop(p);
			else if (air % 20 == 0) p.sendOverlayMessage(Component.literal("El avión sale de la isla en " + (FLIGHT - air) / 20 + " s"));
		}
		if (air >= FLIGHT + 60 || plane.isRemoved()) land();
	}
	private void land() { if (plane != null) plane.discard(); plane = null; aboard.clear(); }
	private void drop(ServerPlayer p) {
		aboard.remove(p.getUUID()); p.stopRiding(); p.getAttribute(Attributes.CAMERA_DISTANCE).setBaseValue(4);
		p.teleportTo(level, plane.getX(), plane.getY() - 6, plane.getZ(), Set.of(), p.getYRot(), 25, true);
		p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
		p.startFallFlying(); jumped.put(p.getUUID(), server.getTickCount());
		title(p, "", "Apunta a donde quieras caer");
	}
	private void park() {
		rides.forEach(v -> v.discard()); rides.clear();
		for (Island.Ride r : map.rides) rides.add(Vehicle.spawn(level, r.kind(), r.x(), r.y(), r.z(), r.yaw()));
	}

	// ---- juntos contra los bots ----
	private boolean together() { return com.armas.Match.together && com.armas.Match.want("royale", people().size()) > 0; }
	private boolean friends(ServerPlayer a, ServerPlayer b) { return a != b && together() && !com.armas.Bots.is(a) && !com.armas.Bots.is(b); }
	@Override String teamName(ServerPlayer p) { return together() ? com.armas.Bots.is(p) ? "armas" : "armas_juntos" : "armas"; }
	@Override List<ServerPlayer> mates(ServerPlayer p) { return together() && !com.armas.Bots.is(p) ? people() : List.of(); }
	@Override List<Net.Pin> pins(ServerPlayer p) { return ko.keySet().stream().map(id -> server.getPlayerList().getPlayer(id)).filter(o -> o != null && o != p).map(o -> new Net.Pin(Net.PIN_HELP, -1, (float) o.getX(), (float) o.getY() + 1.4f, (float) o.getZ(), 0, "Reanimar a " + o.getScoreboardName())).toList(); }
	/** Derribados: {lo que les queda, lo que llevan reanimado}. */
	private final Map<UUID, int[]> ko = new HashMap<>();
	private final Set<UUID> dying = new HashSet<>();
	public boolean isDown(ServerPlayer p) { return ko.containsKey(p.getUUID()); }
	private List<ServerPlayer> standing() { return people().stream().filter(p -> p.isAlive() && playing.contains(p.getUUID()) && !ko.containsKey(p.getUUID())).toList(); }
	@Override boolean mayDie(ServerPlayer p) {
		if (state != State.PLAY || !playing.contains(p.getUUID()) || com.armas.Bots.is(p) || !together() || dying.contains(p.getUUID()) || standing().stream().noneMatch(o -> o != p)) return true;
		p.setHealth(1);
		if (ko.putIfAbsent(p.getUUID(), new int[] {700, 0}) == null) { p.stopRiding(); p.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.02); title(p, "Derribado", "Un compañero puede reanimarte"); for (ServerPlayer o : people()) if (o != p) o.sendSystemMessage(Component.literal(p.getScoreboardName() + " ha caído. Agáchate a su lado para reanimar.")); }
		return false;
	}
	private void up(ServerPlayer p) { ko.remove(p.getUUID()); p.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.1); }
	private void downed() {
		for (UUID id : List.copyOf(ko.keySet())) {
			ServerPlayer p = server.getPlayerList().getPlayer(id); int[] d = ko.get(id);
			if (p == null || !p.isAlive()) { ko.remove(id); continue; }
			ServerPlayer helper = standing().stream().filter(o -> o.isCrouching() && o.distanceTo(p) < 2.4).findFirst().orElse(null);
			if (helper != null) {
				if (++d[1] >= 80) { up(p); p.setHealth(8); title(p, "", "Te han reanimado"); level.playSound(null, p.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, .5f, 1.4f); continue; }
				if (d[1] % 5 == 0) for (ServerPlayer o : List.of(p, helper)) o.sendOverlayMessage(Component.literal("Reanimando " + d[1] * 100 / 80 + "%"));
			} else {
				d[1] = 0; if (d[0] % 20 == 0) p.sendOverlayMessage(Component.literal("Derribado · te quedan " + d[0] / 20 + " s"));
				if (server.getTickCount() % 8 == 0) for (ServerPlayer o : standing()) if (o.distanceTo(p) < 2.6) o.sendOverlayMessage(Component.literal("Agáchate para reanimar a " + p.getScoreboardName()));
				if (--d[0] <= 0 || standing().isEmpty()) { up(p); dying.add(id); try { p.kill(level); } finally { dying.remove(id); } }
			}
		}
	}

	// ---- bots ----
	private final Map<UUID, Vec3> landing = new HashMap<>();
	private final Map<UUID, Integer> jumpAt = new HashMap<>();
	@Override boolean fits() { return state != State.PLAY && state != State.END; }
	@Override public boolean hostile(ServerPlayer a, ServerPlayer b) { return state == State.PLAY && a != b && playing.contains(a.getUUID()) && playing.contains(b.getUUID()) && !gliding.contains(a.getUUID()) && !gliding.contains(b.getUUID()) && !ko.containsKey(b.getUUID()) && !friends(a, b); }
	@Override public List<? extends LivingEntity> foes(ServerPlayer b) { List<LivingEntity> l = new ArrayList<>(super.foes(b)); husks.stream().filter(h -> h.isAlive() && h.distanceTo(b) < 22).forEach(l::add); return l; }
	private boolean armed(ServerPlayer b) { for (int i = 0; i < 3; i++) if (b.getInventory().getItem(i).getItem() instanceof GunItem) return true; return false; }
	/** Cada uno elige un sitio y salta cuando el avión le pasa cerca. */
	private void plan(ServerPlayer b) {
		Vec3 to = Vec3.ZERO;
		for (int i = 0; i < 30; i++) { var q = Island.PLACES.get(rnd.nextInt(Island.PLACES.size())); if (q.tier() == 2 && rnd.nextInt(3) > 0) continue; int x = q.x() + rnd.nextInt(45) - 22, z = q.z() + rnd.nextInt(45) - 22; if (map.ground(x, z) > Island.SEA) { to = new Vec3(x, map.ground(x, z) + 1, z); break; } }
		Vec3 r = routeB.subtract(routeA).multiply(1, 0, 1); double t = Math.clamp(to.subtract(routeA).multiply(1, 0, 1).dot(r) / r.lengthSqr(), 0, 1);
		landing.put(b.getUUID(), to); jumpAt.put(b.getUUID(), (int) Math.clamp(t * FLIGHT - 15 + rnd.nextInt(20), 30, FLIGHT - 5));
	}
	@Override public boolean drives(ServerPlayer b, com.armas.Bots.Mind m) {
		if (!gliding.contains(b.getUUID())) return false;
		Vec3 to = landing.getOrDefault(b.getUUID(), Vec3.ZERO), d = to.subtract(b.position());
		b.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z))); b.setYHeadRot(b.getYRot()); b.setXRot((float) Math.clamp(Math.toDegrees(Math.atan2(-d.y, d.horizontalDistance())) - 4, 8, 75));
		m.jobAt = server.getTickCount();
		return true;
	}
	private boolean outside(ServerPlayer b) { var w = level.getWorldBorder(); double half = (closing || timer < 500 ? SIZE[Math.min(SIZE.length - 1, phase + 1)] : w.getSize()) / 2 - 3; return Math.max(Math.abs(b.getX() - w.getCenterX()), Math.abs(b.getZ() - w.getCenterZ())) > half; }
	/** Al principio cada uno va a lo suyo: a lo lejos no se buscan. */
	@Override public boolean spots(ServerPlayer b, LivingEntity e) { double d = b.distanceTo(e); return !(e instanceof ServerPlayer) || d < (phase == 0 && !closing ? 26 : 60) || b.hurtTime > 0; }
	@Override public boolean rush(ServerPlayer b) { return state == State.PLAY && level.getWorldBorder().getDistanceToBorder(b) < 1; }
	@Override public void think(ServerPlayer b, com.armas.Bots.Mind m) {
		int now = server.getTickCount();
		if (state != State.PLAY || !playing.contains(b.getUUID()) || gliding.contains(b.getUUID()) || (now + b.getId()) % 10 != 0) return;
		for (BlockPos c : List.copyOf(crates.keySet())) if (c.distToCenterSqr(b.position()) < 7) { use(b, c); break; }
		for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, b.getBoundingBox().inflate(3))) {
			ItemStack s = e.getItem(); int armor = Armas.armorLevel(s);
			if (s.getItem() instanceof GunItem ? !armed(b) || b.getInventory().getItem(1).isEmpty() && com.armas.Inv.fits(b, s) : armor > 0 && armor > Armas.armorLevel(b.getItemBySlot(b.getEquipmentSlotForItem(s)))) { com.armas.Inv.take(b, e.getId()); break; }
		}
		if (!armed(b) && now - m.jobAt > 220) com.armas.Inv.give(b, gun(new String[] {"ump45", "akm", "m416", "s1897", "mini14"}[rnd.nextInt(5)], 1)); // que nadie se quede sin jugar por no encontrar caja
	}
	/** Un punto lejano camino del centro, para las pruebas. */
	public Vec3 afar(ServerPlayer b) { var w = level.getWorldBorder(); return hop(b, new Vec3(w.getCenterX(), 0, w.getCenterZ()), 42); }
	@Override public List<Vehicle> cars() { return rides; }
	@Override public boolean travels(ServerPlayer b) { return armed(b) && (outside(b) || b.isPassenger() || rnd.nextInt(3) == 0); }
	@Override public Vec3 goal(ServerPlayer b, com.armas.Bots.Mind m) {
		if (b.isPassenger() && state == State.PLAY) { var q = level.getWorldBorder(); return hop(b, new Vec3(q.getCenterX(), 0, q.getCenterZ()), 60); }
		if (state != State.PLAY) return null;
		var w = level.getWorldBorder();
		if (outside(b)) return hop(b, new Vec3(w.getCenterX(), 0, w.getCenterZ()), 42);
		if (!armed(b) || rnd.nextInt(3) > 0) {
			var near = crates.keySet().stream().filter(c -> c.distToCenterSqr(b.position()) < 60 * 60 && Math.abs(c.getY() - b.getY()) < 9 && w.isWithinBounds(c)).sorted(java.util.Comparator.comparingDouble(c -> c.distToCenterSqr(b.position()))).limit(4).toList();
			if (!near.isEmpty()) return Vec3.atBottomCenterOf(near.get(rnd.nextInt(near.size())));
		}
		double r = Math.min(70, w.getSize() * .35); return hop(b, new Vec3(w.getCenterX() + (rnd.nextDouble() * 2 - 1) * r, 0, w.getCenterZ() + (rnd.nextDouble() * 2 - 1) * r), 34);
	}
	/** Un tramo hacia allí, sin meterse en el mar. */
	private Vec3 hop(ServerPlayer b, Vec3 to, double max) {
		Vec3 d = to.subtract(b.position()).multiply(1, 0, 1); double len = Math.min(max, d.length()); double a = Math.atan2(d.z, d.x);
		for (int i = 0; i < 14; i++) { double q = a + (rnd.nextDouble() - .5) * i * .35; int x = (int) Math.floor(b.getX() + Math.cos(q) * len), z = (int) Math.floor(b.getZ() + Math.sin(q) * len), g = map.ground(x, z); if (g > Island.SEA) return new Vec3(x + .5, g + 1, z + .5); }
		return new Vec3(to.x, map.ground((int) to.x, (int) to.z) + 1, to.z);
	}
	@Override java.util.function.Consumer<ServerPlayer> memory(ServerPlayer p) {
		if (state != State.PLAY || !playing.contains(p.getUUID())) return q -> {};
		boolean air = aboard.contains(p.getUUID()) || gliding.contains(p.getUUID()); int k = kills.getOrDefault(p.getUUID(), 0);
		return q -> { if (state != State.PLAY) return; playing.add(q.getUUID()); kills.put(q.getUUID(), k); q.setGameMode(GameType.ADVENTURE); if (air) { gliding.add(q.getUUID()); jumped.put(q.getUUID(), server.getTickCount()); } };
	}

	// Consultas para las pruebas
	public String state() { return state.name(); }
	public int phase() { return phase; }
	public boolean closing() { return closing; }
	public Set<BlockPos> crates() { return crates.keySet(); }
	public List<BlockPos> flights() { return map.flights; }
	public List<BlockPos> drops() { return drops; }
	public int zombies() { return (int) husks.stream().filter(h -> h.isAlive()).count(); }
	public void skip() { timer = 1; }

	private void border(double x, double z, double size) {
		var b = level.getWorldBorder();
		b.setCenter(x, z); b.setSize(size); b.setSafeZone(0); b.setDamagePerBlock(0); b.setWarningBlocks(6);
	}

	@Override void join(ServerPlayer p) {
		kills.put(p.getUUID(), 0);
		p.getInventory().clearContent();
		spawn(p);
		title(p, "Battle Royale", state == State.LOBBY ? "Prepárate para saltar" : "Entrarás en la siguiente");
	}

	/** Aquí solo curan las vendas y los botiquines. */
	@Override int regenDelay(ServerPlayer p) { return Integer.MAX_VALUE; }

	@Override void leave(ServerPlayer p) { ko.remove(p.getUUID()); kills.remove(p.getUUID()); if (playing.remove(p.getUUID())) checkEnd(); }

	@Override void spawn(ServerPlayer p) {
		p.setHealth(p.getMaxHealth());
		if (state == State.LOBBY || state == State.COUNTDOWN) {
			p.setGameMode(GameType.ADVENTURE);
			put(p, rnd.nextInt(9) - 4 + .5, Island.LOBBY, rnd.nextInt(6) + .5);
		} else {
			p.setGameMode(GameType.SPECTATOR);
			var mate = alive().stream().findFirst();
			put(p, mate.map(m -> m.getX()).orElse(0.0), mate.map(m -> m.getY() + 4).orElse(110.0), mate.map(m -> m.getZ()).orElse(0.0));
		}
	}

	private List<ServerPlayer> all() { return server.getPlayerList().getPlayers(); }
	private List<ServerPlayer> alive() { return all().stream().filter(p -> p.isAlive() && playing.contains(p.getUUID())).toList(); }
	private void tell(String s) { all().forEach(p -> p.sendSystemMessage(Component.literal(s))); }

	/** Elegido desde el menú: cuenta atrás directa y, al terminar, vuelta al lobby. */
	void begin() { fromLobby = true; state = State.COUNTDOWN; timer = 200; weather(); }
	/** Sin niebla cerrada: desde el avión no se vería la isla. */
	private void weather() { int s = Scene.pick(rnd); Scene.sky(this, s == Scene.FOG ? Scene.RAIN : s); }
	@Override public boolean canFight(ServerPlayer p) { return !aboard.contains(p.getUUID()) && !ko.containsKey(p.getUUID()); }
	@Override void stop() { land(); hold(level, -Island.R, -Island.R, Island.R, Island.R, false); for (BlockPos d : drops) level.setBlock(d, Blocks.AIR.defaultBlockState(), 3); }

	// ---- mapa ----
	@Override Net.MapImage drawMap() { return map("plano-royale", () -> MapDraw.draw(level, "La isla", -Island.R, -Island.R, 2 * Island.R + 1, 2 * Island.R + 1, 130, false)); }
	@Override List<Net.Mark> marks(ServerPlayer p) {
		List<Net.Mark> out = new ArrayList<>();
		for (Island.Place q : Island.PLACES) out.add(new Net.Mark(Net.PLACE, q.x(), q.z(), q.name()));
		for (BlockPos d : drops) out.add(new Net.Mark(Net.DROP, d.getX(), d.getZ(), "Suministros"));
		if (aboard.contains(p.getUUID())) out.add(new Net.Mark(Net.ROUTE, (float) routeA.x, (float) routeA.z, Math.round(routeB.x) + "," + Math.round(routeB.z)));
		for (Vehicle v : rides) if (!v.isRemoved() && v != p.getVehicle() && v.distanceTo(p) < 70) out.add(new Net.Mark(Net.RIDE, (float) v.getX(), (float) v.getZ(), v.kind.name()));
		var b = level.getWorldBorder();
		if (state == State.PLAY && phase < WAIT.length && (closing || phase > 0)) out.add(new Net.Mark(Net.ZONE, (float) b.getCenterX(), (float) b.getCenterZ(), "" + SIZE[phase + 1]));
		return out;
	}

	// ---- inicio ----
	private void start() {
		com.armas.Stats.clear(); state = State.PLAY; phase = 0; closing = false; timer = com.armas.Match.scale(WAIT[0] * 20); ko.clear();
		map.refill();
		crates.clear(); map.crates.forEach(c -> crates.put(c.pos(), c.tier()));
		playing.clear(); gliding.clear(); awake.clear();
		var players = List.copyOf(all());
		started = players.size();
		for (ServerPlayer p : players) {
			playing.add(p.getUUID()); gliding.add(p.getUUID()); kills.put(p.getUUID(), 0);
			p.getInventory().clearContent();
			extra(p);
			p.setGameMode(GameType.ADVENTURE);
			p.setHealth(p.getMaxHealth());
		}
		park(); takeOff(players);
	}

	/** Mientras planea no recibe daño; al tocar suelo o agua pierde el planeador. */
	private void glide(ServerPlayer p) {
		if (aboard.contains(p.getUUID())) return;
		if (server.getTickCount() - jumped.getOrDefault(p.getUUID(), 0) < 20) { if (!p.isFallFlying()) p.startFallFlying(); return; } // aún puede constar en el suelo de la sala
		if (p.onGround() || p.isInWater()) {
			gliding.remove(p.getUUID());
			p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
			p.fallDistance = 0;
			title(p, "", "Abre barriles: clic derecho");
		} else if (!p.isFallFlying()) p.startFallFlying();
	}

	@Override boolean allowDamage(ServerPlayer p, ServerPlayer attacker) { return state == State.PLAY && playing.contains(p.getUUID()) && !gliding.contains(p.getUUID()) && !ko.containsKey(p.getUUID()) && (attacker == null || !friends(p, attacker)); }

	// ---- botín ----
	private ItemStack item(String id, int n) { return new ItemStack(Armas.ITEMS.get(id), n); }

	private List<ItemStack> loot(int tier) {
		List<ItemStack> out = new ArrayList<>();
		String[] classes = tier == 3 ? new String[] {"sr", "lmg", "ar"} : tier == 2 ? new String[] {"ar", "ar", "dmr", "sr", "lmg", "smg"} : tier == 1 ? new String[] {"ar", "smg", "sg", "dmr", "ar"} : new String[] {"pistol", "smg", "sg", "ar", "smg"};
		Set<String> special = Set.of("awm", "lynx", "mg3", "groza", "m249", "mk14", "famas", "dbs");
		if (tier == 3 || rnd.nextInt(10) < 7) {
			String cls = classes[rnd.nextInt(classes.length)];
			var options = Armas.GUNS.stream().filter(g -> g.stats.cls().equals(cls) && special.contains(g.stats.id()) == (tier == 3)).toList();
			GunItem g = options.get(rnd.nextInt(options.size()));
			ItemStack s = gun(g.stats.id(), tier == 3 ? 10 : tier);
			s.set(Armas.AMMO, 0);
			out.add(s);
			out.add(item("ammo_" + g.stats.ammo(), Math.min(99, Math.max(20, g.stats.mag() * 2))));
		}
		String[] ammo = {"762", "556", "9", "45", "12"}, att = {"reddot", "holo", "x2", "x4", "x8", "silencer", "compensator", "flashhider", "vertical", "angled", "extmag", "quickmag", "tacstock"};
		if (rnd.nextInt(10) < 5) out.add(item("ammo_" + ammo[rnd.nextInt(5)], 40));
		if (rnd.nextInt(10) < 4 + tier) out.add(item(att[rnd.nextInt(att.length)], 1));
		if (rnd.nextInt(10) < 5) out.add(item("venda", 2 + rnd.nextInt(3)));
		if (rnd.nextInt(10) < 1 + tier) out.add(item("botiquin", 1));
		if (tier == 3 || rnd.nextInt(10) < 4) {
			int lvl = tier == 3 ? 2 : Math.min(2, rnd.nextInt(2 + (tier > 0 ? 1 : 0)));
			Item[][] armor = {{Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE}, {Items.IRON_HELMET, Items.IRON_CHESTPLATE}, {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE}};
			out.add(new ItemStack(armor[lvl][rnd.nextInt(2)]));
		}
		if (rnd.nextInt(10) < 3) out.add(item(new String[] {"granada", "humo", "aturdidora", "molotov"}[rnd.nextInt(4)], 1 + rnd.nextInt(2)));
		if (rnd.nextInt(20) == 0) out.add(item("sarten", 1));
		if (out.isEmpty()) out.add(item("venda", 3));
		return out;
	}

	@Override boolean use(ServerPlayer p, BlockPos pos) {
		if (p.isSpectator()) return false;
		if (state == State.LOBBY && pos.equals(Island.START)) { state = State.COUNTDOWN; timer = 200; tell("La partida empieza en 10 segundos"); return true; }
		Integer tier = state == State.PLAY ? crates.remove(pos) : null;
		if (tier == null) return level.getBlockState(pos).is(Blocks.BARREL);
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 1, 1);
		for (ItemStack s : loot(tier)) level.addFreshEntity(new ItemEntity(level, pos.getX() + .5, pos.getY() + .4, pos.getZ() + .5, s, rnd.nextFloat() * .16 - .08, .15, rnd.nextFloat() * .16 - .08));
		drops.remove(pos);
		return true;
	}

	private void airdrop() {
		var b = level.getWorldBorder();
		for (int i = 0; i < 40; i++) {
			double r = Math.min(b.getSize(), 260) * .35;
			int x = (int) (b.getCenterX() + (rnd.nextDouble() * 2 - 1) * r), z = (int) (b.getCenterZ() + (rnd.nextDouble() * 2 - 1) * r), g = map.ground(x, z);
			BlockPos p = new BlockPos(x, g + 1, z);
			if (g <= Island.SEA || !level.getBlockState(p).isAir() || !level.canSeeSky(p)) continue;
			level.setBlock(p, Blocks.BARREL.defaultBlockState(), 3);
			crates.put(p, 3); drops.add(p);
			var near = Island.PLACES.stream().min(java.util.Comparator.comparingDouble(q -> Math.hypot(q.x() - x, q.z() - z))).orElseThrow();
			tell("Suministros cerca de " + near.name() + ". Busca la columna de humo.");
			return;
		}
	}

	// ---- final ----
	@Override void death(LivingEntity victim, ServerPlayer killer) {
		if (!(victim instanceof ServerPlayer p) || !playing.remove(p.getUUID())) return;
		if (killer != null && killer != p) kills.merge(killer.getUUID(), 1, Integer::sum);
		tell(p.getScoreboardName() + " eliminado. Quedan " + alive().size());
		checkEnd();
	}

	private void checkEnd() {
		if (state != State.PLAY) return;
		var left = alive();
		boolean bots = com.armas.Bots.count() > 0, people = left.stream().anyMatch(p -> !com.armas.Bots.is(p)), won = together() && people && left.stream().noneMatch(p -> com.armas.Bots.is(p));
		if (left.size() > (started > 1 ? 1 : 0) && !won && (people || !bots)) return; // sin personas en pie no hay nada que ver
		if (bots && (won || !people)) {
			state = State.END; timer = 260; for (ServerPlayer p : List.copyOf(people())) if (ko.containsKey(p.getUUID())) up(p);
			String text = won && together() ? "¡Victoria!" : "Eliminados";
			people().forEach(p -> title(p, text, won ? "Sois los últimos en pie" : "Quedaban " + left.size())); summary(won ? "¡Victoria! Últimos en pie" : "Ganan los bots: quedaban " + left.size());
			return;
		}
		state = State.END; timer = 260;
		String text = left.isEmpty() ? "Fin de la partida" : "¡Gana " + left.getFirst().getScoreboardName() + "!";
		all().forEach(p -> title(p, text, "Volviendo al inicio"));
		summary(left.isEmpty() ? "Fin de la partida" : "Gana " + left.getFirst().getScoreboardName());
	}

	private void reset() {
		if (fromLobby) { timer = 200; change("lobby"); return; }
		land(); rides.forEach(v -> v.discard()); rides.clear();
		state = State.LOBBY; playing.clear(); gliding.clear();
		husks.forEach(h -> h.discard()); husks.clear();
		for (BlockPos d : drops) level.setBlock(d, Blocks.AIR.defaultBlockState(), 3);
		drops.clear();
		List<ItemEntity> items = new ArrayList<>();
		level.getAllEntities().forEach(e -> { if (e instanceof ItemEntity i) items.add(i); });
		items.forEach(i -> i.discard());
		border(0, 0, SIZE[0]);
		for (ServerPlayer p : List.copyOf(all())) { p.getInventory().clearContent(); if (p.isAlive()) spawn(p); }
	}

	private void zone() {
		var b = level.getWorldBorder();
		if (!closing) {
			if (phase == 0) { // el centro final se decide aquí; el borde inicial cubre toda la isla desde cualquier centro
				double cx = rnd.nextInt(121) - 60, cz = rnd.nextInt(121) - 60;
				b.setCenter(cx, cz);
			}
			closing = true; timer = CLOSE[phase] * 20;
			b.lerpSizeBetween(b.getSize(), SIZE[phase + 1], timer, level.getGameTime());
			tell("La zona se está cerrando");
			airdrop();
		} else {
			closing = false; phase++;
			timer = phase < WAIT.length ? com.armas.Match.scale(WAIT[phase] * 20) : Integer.MAX_VALUE;
		}
	}

	private void wake(List<ServerPlayer> players) {
		for (Island.Place q : Island.PLACES) if (q.tier() == 2 && !awake.contains(q) && players.stream().anyMatch(p -> !gliding.contains(p.getUUID()) && Math.hypot(p.getX() - q.x(), p.getZ() - q.z()) < 55)) {
			awake.add(q);
			for (int i = 0, n = 0; i < 200 && n < 14; i++) {
				BlockPos at = new BlockPos(q.x() + rnd.nextInt(49) - 24, Island.SEA + 6, q.z() + rnd.nextInt(49) - 24);
				if (!level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir() || level.getBlockState(at.below()).isAir()) continue;
				if (players.stream().anyMatch(p -> p.blockPosition().closerThan(at, 10))) continue;
				Husk h = EntityTypes.HUSK.create(level, EntitySpawnReason.EVENT);
				if (h == null) return;
				h.snapTo(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
				h.setBaby(false); h.setPersistenceRequired();
				h.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(28);
				level.addFreshEntity(h); husks.add(h); n++;
			}
		}
	}

	@Override void tick() {
		int now = server.getTickCount();
		timer--;
		if (state == State.COUNTDOWN) { if (timer <= 0) start(); else if (timer % 20 == 0 && timer <= 100) all().forEach(p -> title(p, "" + timer / 20, "")); }
		if (state == State.END && timer <= 0) reset();
		if (state == State.PLAY) {
			fly();
			downed(); var players = alive();
			for (ServerPlayer p : players) if (gliding.contains(p.getUUID())) glide(p);
			if (timer <= 0) zone();
			if (now % 40 == 0) wake(players);
			if (now % 4 == 0) for (BlockPos d : drops) level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, true, d.getX() + .5, d.getY() + 1.2, d.getZ() + .5, 0, 0, .12, 0, 1);
			if (now % 20 == 0) for (ServerPlayer p : players) guide(p);
			checkEnd();
		}
		for (ServerPlayer p : all()) if (p.isAlive() && !p.isSpectator() && p.getY() < 45) { if (state == State.PLAY) p.teleportTo(p.getX(), map.ground(p.getBlockX(), p.getBlockZ()) + 1, p.getZ()); else spawn(p); }
		if (now % 20 == 0) board();
	}

	/** Si estás fuera de la zona, te dice hacia dónde correr según a dónde miras. */
	private void guide(ServerPlayer p) {
		var b = level.getWorldBorder();
		double out = -b.getDistanceToBorder(p);
		if (out <= 0) return;
		if (!gliding.contains(p.getUUID())) p.hurtServer(level, level.damageSources().outOfBorder(), BURN[Math.min(phase, BURN.length - 1)]);
		double want = Math.toDegrees(Math.atan2(-(b.getCenterX() - p.getX()), b.getCenterZ() - p.getZ()));
		float turn = Mth.wrapDegrees((float) want - p.getYRot());
		String dir = Math.abs(turn) < 35 ? "sigue recto" : Math.abs(turn) > 145 ? "date la vuelta" : turn > 0 ? "a tu derecha" : "a tu izquierda";
		p.sendOverlayMessage(Component.literal("FUERA DE LA ZONA · " + Math.round(out) + " m · " + dir));
	}

	private void board() {
		List<String> lines = new ArrayList<>();
		if (state == State.LOBBY) { lines.add(all().size() + " jugadores"); lines.add("Pulsa el bloque verde"); }
		else if (state == State.COUNTDOWN) lines.add("Empieza en " + timer / 20);
		else {
			lines.add("Vivos: " + alive().size() + " de " + started);
			if (state == State.PLAY) lines.add(phase >= WAIT.length ? "Zona final" : (closing ? "Cerrando: " : "Zona en: ") + String.format("%d:%02d", timer / 1200, timer / 20 % 60));
			all().stream().filter(p -> kills.getOrDefault(p.getUUID(), 0) > 0).sorted(java.util.Comparator.comparingInt(p -> -kills.get(p.getUUID()))).limit(5).forEach(p -> lines.add(kills.get(p.getUUID()) + "  " + p.getScoreboardName()));
		}
		sendBoard("BATTLE ROYALE", lines);
	}
}
