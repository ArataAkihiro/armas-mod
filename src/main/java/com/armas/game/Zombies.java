package com.armas.game;

import com.armas.Armas;
import com.armas.Combat;
import com.armas.GunItem;
import com.armas.game.Complex.Station;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Cooperativo por rondas: puntos, puertas, armas en la pared, ventajas y un jefe cada 10 rondas. */
public final class Zombies extends Game {
	/** Descanso entre rondas, en segundos. */
	public static final int BREAK = 20;
	private final Complex map;
	private final Map<UUID, Integer> points = new HashMap<>();
	private final Map<UUID, Set<String>> perks = new HashMap<>();
	private final Map<UUID, Integer> lastUse = new HashMap<>();
	private final Set<UUID> down = new HashSet<>();
	private final Set<String> open = new HashSet<>(), opened = new HashSet<>();
	/** Reparaciones pagadas por ronda, para que no se puedan fabricar puntos. */
	private final Map<UUID, Integer> repairs = new HashMap<>();
	private final List<Mob> alive = new ArrayList<>();
	private int round, toSpawn, nextRoundAt = -1, restartAt = -1;
	private boolean dogs;
	// Un jefe por ronda; ocupa el sitio de parte de la horda, así la dificultad se mantiene
	private com.armas.Boss.Kind boss; private int bossAt, replaced; private Bosses bosses;
	private Bosses bosses() { if (bosses == null) bosses = new Bosses(this, level, rnd); return bosses; }
	int now() { return server.getTickCount(); }
	List<Mob> horde() { return alive; }
	List<ServerPlayer> fighters() { return standing(); }
	/** Los golpes de los jefes crecen despacio con las rondas. */
	double sting() { return .85 + round * .035; }
	public com.armas.Boss.Kind bossKind() { return boss; }
	public com.armas.Boss boss() { return bosses().main(); }
	/** Para las pruebas: ese jefe, ahí mismo. */
	public boolean quiet;
	public com.armas.Boss.Kind next(int r) { return bosses().pick(r); }
	public void skipTo(int r) { for (Mob z : List.copyOf(alive)) z.discard(); alive.clear(); boss = null; toSpawn = 0; round = r; startRound(); }
	public com.armas.Boss call(com.armas.Boss.Kind k, Vec3 at) { return summon(k, at, 300, 6); }
	com.armas.Boss summon(com.armas.Boss.Kind k, Vec3 at, double hp, double damage) {
		var b = com.armas.Boss.of(level, k); b.snapTo(at.x, at.y, at.z, rnd.nextFloat() * 360, 0);
		attr(b, Attributes.MAX_HEALTH, Math.min(1000, hp)); attr(b, Attributes.MOVEMENT_SPEED, k.speed); attr(b, Attributes.ATTACK_DAMAGE, damage); attr(b, Attributes.FOLLOW_RANGE, 64); attr(b, Attributes.KNOCKBACK_RESISTANCE, 1); attr(b, Attributes.STEP_HEIGHT, 1.1);
		b.setHealth(b.getMaxHealth()); level.addFreshEntity(b); alive.add(b); bosses().add(b);
		return b;
	}
	/** Un zombie más de los que ya tocaban, donde diga el jefe. */
	Mob puppet(Vec3 at) { if (alive.size() > 34) return null; int was = toSpawn; spawnZombie(standing()); toSpawn = Math.max(0, was - 1); Mob z = alive.getLast(); z.teleportTo(at.x, at.y, at.z); return z; }
	private void bossTurn(List<ServerPlayer> players, int now) {
		if (boss != null && now >= bossAt && finale == 0) {
			var k = boss; boss = null; int each = 12 + round * 4; double hp = each * (replaced + 1.5) * k.life * (round % 5 == 0 ? 1.15 : 1);
			var b = summon(k, spawnPoint(players), hp, (4 + round * .25) * k.damage); if (round % 5 == 0) b.setGlowingTag(true);
			for (ServerPlayer o : people()) { title(o, "", k.title); level.playSound(null, o.blockPosition(), round % 5 == 0 ? SoundEvents.ENDER_DRAGON_GROWL : SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, .8f, .8f); }
		}
		bosses().tick(players, now);
		if (now % 4 == 0 && finale == 0) { var b = bosses().main(); for (ServerPlayer p : people()) send(p, new com.armas.Net.Boss(b == null ? "" : b.kind().title.toUpperCase(), b == null ? 0 : b.getHealth() / b.getMaxHealth())); }
	}

	Zombies(MinecraftServer server) {
		super(server, "zombies");
		time(18000);
		map = map("zombies", () -> new Complex(level, rnd));
		reset();
	}

	// Consultas para las pruebas
	public int round() { return round; }
	public int points(ServerPlayer p) { return points.getOrDefault(p.getUUID(), 0); }
	public List<Mob> alive() { return alive; }
	public Set<String> openCells() { return open; }
	public void addPoints(ServerPlayer p, int n) { if (n > 0 && server.getTickCount() < doubleUntil) n *= 2; points.merge(p.getUUID(), n, Integer::sum); board(); }

	private final List<ItemFrame> frames = new ArrayList<>();
	private void clearFrames() {
		frames.forEach(f -> f.discard()); frames.clear();
		List<ItemFrame> old = new ArrayList<>();
		level.getAllEntities().forEach(e -> { if (e instanceof ItemFrame f) old.add(f); });
		old.forEach(f -> f.discard());
	}
	@Override void stop() { finale = 0; showBoss(); clearFrames(); }

	public Vec3 start() { return map.start.center(); }
	/** Puesto más cercano al inicio de ese tipo: posición y dirección a la que mira. */
	public double[] find(String kind, String arg) {
		return map.stations.values().stream().filter(s -> s.kind().equals(kind) && (arg.isEmpty() || s.arg().equals(arg))).min(java.util.Comparator.comparingDouble(s -> s.pos().distToCenterSqr(start())))
			.map(s -> new double[] {s.pos().getX() + .5, s.pos().getY(), s.pos().getZ() + .5, s.side().getStepX(), s.side().getStepZ()}).orElseThrow();
	}
	/** Una puerta de la sala inicial: centro y sentido hacia dentro. */
	public double[] startDoor() {
		String id = map.start.id;
		String key = map.doors.keySet().stream().filter(k -> List.of(k.split("\\|")).contains(id)).sorted().findFirst().orElseThrow();
		var l = map.doors.get(key); BlockPos c = l.get(4);
		boolean alongZ = l.getFirst().getX() == l.getLast().getX();
		int in = key.startsWith(id + "|") ? -1 : 1;
		return new double[] {c.getX() + .5, Complex.Y, c.getZ() + .5, alongZ ? in : 0, alongZ ? 0 : in};
	}
	/** Abre todo, para recorrer el mapa entero. */
	public void openAll() { for (String k : map.doors.keySet()) if (opened.add(k)) { map.open(k); for (String c : k.split("\\|")) open.add(c); } }
	public Map<String, Vec3> roomViews() { Map<String, Vec3> m = new java.util.TreeMap<>(); map.rooms.values().forEach(q -> { if (q != map.start) m.putIfAbsent(q.theme, q.graves.stream().max(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(start()))).orElseThrow()); }); return m; }
	public void reroll() { reset(); }
	public String layout() { return map.rooms.size() + " salas, " + map.doors.size() + " puertas: " + map.rooms.values().stream().map(q -> q.theme + "@" + Math.round(q.center().x) + "," + Math.round(q.center().z)).sorted().toList(); }
	public List<Vec3> centers() { return map.rooms.values().stream().flatMap(q -> java.util.stream.Stream.concat(q.graves.stream(), q.keys.stream())).toList(); }

	@Override com.armas.Net.MapImage drawMap() { return MapDraw.draw(level, "Complejo 9", -Complex.R, -Complex.R, 2 * Complex.R + 1, 2 * Complex.R + 1, Complex.Y + 1, true); }
	@Override List<ServerPlayer> mates(ServerPlayer p) { return server.getPlayerList().getPlayers(); }
	@Override List<com.armas.Net.Mark> marks(ServerPlayer p) {
		List<com.armas.Net.Mark> out = new ArrayList<>();
		for (String id : open) { var q = map.rooms.get(id); out.add(new com.armas.Net.Mark(com.armas.Net.PLACE, (float) q.center().x, (float) q.center().z, q.label())); }
		Set<Station> seen = new HashSet<>();
		map.stations.values().forEach(s -> {
			if (!seen.add(s) || s.kind().equals("barricada")) return;
			boolean door = s.kind().equals("puerta");
			if (door ? opened.contains(s.arg()) || java.util.Arrays.stream(s.arg().split("\\|")).noneMatch(open::contains) : open.stream().noneMatch(id -> map.rooms.get(id).in(s.pos().getX(), s.pos().getZ()))) return;
			out.add(new com.armas.Net.Mark(door ? com.armas.Net.DOOR : com.armas.Net.SHOP, s.pos().getX() + .5f, s.pos().getZ() + .5f, door ? "" + s.cost() : label(p, s).replace("Ventaja: ", "").replace(" para tu arma", "").replace(": arma al azar", "")));
		});
		if (toSpawn == 0 && alive.size() <= 4) alive.forEach(z -> out.add(new com.armas.Net.Mark(com.armas.Net.ENEMY, (float) z.getX(), (float) z.getZ(), "")));
		return out;
	}

	private void reset() {
		alive.forEach(z -> z.discard()); alive.clear();
		clearFrames();
		map.generate(); // cada partida, un complejo distinto
		map.stations.forEach((pos, s) -> {
			if (!s.kind().equals("arma") || !pos.equals(s.pos())) return;
			ItemFrame f = new ItemFrame(level, pos, s.side());
			f.setItem(Armas.loaded((GunItem) Armas.ITEMS.get(s.arg())), false);
			level.addFreshEntity(f); frames.add(f);
		});
		redraw();
		open.clear(); opened.clear(); open.add(map.start.id);
		drops.forEach(d -> d.e.discard()); drops.clear(); spits.clear(); instaUntil = doubleUntil = 0; Combat.bonus = 1;
		power = false; parts = 0; rescueAt = -1; ko.clear(); finale = 0; titan = null; com.armas.Nav.forget();
		perks.clear(); down.clear();
		round = 0; toSpawn = 0; restartAt = -1; boss = null; bosses().clear();
		nextRoundAt = server.getTickCount() + 200;
	}

	@Override void join(ServerPlayer p) {
		points.putIfAbsent(p.getUUID(), 500);
		p.getInventory().clearContent();
		if (round > 1 && !fighting().isEmpty()) { down.add(p.getUUID()); } // quien llega tarde entra en la siguiente ronda
		spawn(p);
		title(p, "Complejo 9", "Sobrevivid. Clic derecho para comprar");
		board();
	}

	@Override boolean showNames() { return true; }

	@Override void leave(ServerPlayer p) { down.remove(p.getUUID()); ko.remove(p.getUUID()); }

	@Override void spawn(ServerPlayer p) {
		boolean out = down.contains(p.getUUID());
		p.setGameMode(out ? GameType.SPECTATOR : GameType.ADVENTURE);
		var mates = fighting();
		Vec3 at = out && !mates.isEmpty() ? mates.getFirst().position().add(0, 1, 0) : start().add(rnd.nextInt(4) - 1.5, 0, rnd.nextInt(4) - 1.5);
		put(p, at.x, at.y, at.z);
		applyPerks(p);
		p.setHealth(p.getMaxHealth());
		if (!out && guns(p) == 0) { extra(p); grenades(p); p.getInventory().getItem(6).setCount(2); give(p, "p1911"); }
	}

	private List<ServerPlayer> fighting() { return server.getPlayerList().getPlayers().stream().filter(p -> p.isAlive() && !p.isSpectator() && !down.contains(p.getUUID())).toList(); }

	private int guns(ServerPlayer p) { int n = 0; for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).getItem() instanceof GunItem) n++; return n; }

	/** Dos principales y una pistola: si no queda sitio, sustituye a la que llevas en la mano. */
	private void give(ServerPlayer p, String id) { ItemStack s = gun(id, 0); com.armas.Inv.give(p, s); ammo(p, s); }

	private void ammo(ServerPlayer p, ItemStack stack) {
		GunItem gun = (GunItem) stack.getItem();
		var item = Armas.ITEMS.get("ammo_" + gun.stats.ammo());
		int want = Math.min(400, gun.stats.mag() * 8);
		for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).is(item)) want -= p.getInventory().getItem(i).getCount();
		for (; want > 0; want -= 99) for (int i = 9; i < 36; i++) if (p.getInventory().getItem(i).isEmpty()) { p.getInventory().setItem(i, new ItemStack(item, Math.min(99, want))); break; }
	}

	// ---- compras ----
	private boolean owns(ServerPlayer p, String id) { for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).is(Armas.ITEMS.get(id))) return true; return false; }
	private int cost(ServerPlayer p, Station s) { return s.kind().equals("arma") && owns(p, s.arg()) ? s.cost() / 2 : s.kind().equals("mejora") ? s.cost() * (1 + p.getMainHandItem().getOrDefault(Armas.POWER, 0)) : s.cost(); }

	private static final Set<String> NEEDS_POWER = Set.of("mejora", "vida", "velocidad", "medico");
	private String label(ServerPlayer p, Station s) {
		if (!power && NEEDS_POWER.contains(s.kind())) return "Sin energía (" + switch (s.kind()) { case "mejora" -> "mejorar arma"; case "vida" -> "más vida"; case "velocidad" -> "correr más"; default -> "curación rápida"; } + ")";
		return switch (s.kind()) {
			case "energia" -> power ? "Energía encendida" : "Encender la energía"; case "pieza" -> "Coger pieza de radio"; case "radio" -> "Radio: " + goal();
			case "puerta" -> "Abrir puerta"; case "barricada" -> "Reparar barricada"; case "caja" -> "Caja misteriosa: arma al azar"; case "mejora" -> "Mejorar arma (+75% de daño)"; case "accesorios" -> "Accesorios al azar para tu arma"; case "municion" -> "Munición para tus armas";
			case "vida" -> "Ventaja: 10 corazones más"; case "velocidad" -> "Ventaja: correr más"; case "medico" -> "Ventaja: curación rápida";
			default -> (owns(p, s.arg()) ? "Munición de " : "") + Armas.ITEMS.get(s.arg()).getName(new ItemStack(Armas.ITEMS.get(s.arg()))).getString();
		};
	}

	@Override boolean use(ServerPlayer p, BlockPos pos) {
		Station s = map.stations.get(pos);
		if (s == null || p.isSpectator() || restartAt >= 0) return false;
		int now = server.getTickCount();
		if (now - lastUse.getOrDefault(p.getUUID(), -99) < 12) return true;
		lastUse.put(p.getUUID(), now);
		if (s.kind().equals("barricada")) {
			if (!opened.contains(s.arg())) return true;
			int n = map.board(s.arg(), true, b -> level.getEntitiesOfClass(LivingEntity.class, new AABB(b)).isEmpty());
			if (n > 0) { com.armas.Nav.forget(); int paid = repairs.merge(p.getUUID(), 1, Integer::sum); if (paid <= 8) addPoints(p, 10); say(p, "Barricada reparada", SoundEvents.WOOD_PLACE); }
			return true;
		}
		if (objective(p, s)) return true;
		if (!power && NEEDS_POWER.contains(s.kind())) { say(p, "Sin energía: hay que encenderla", SoundEvents.VILLAGER_NO); return true; }
		int cost = cost(p, s);
		ItemStack held = p.getMainHandItem();
		if (points(p) < cost) { say(p, "Te faltan " + (cost - points(p)) + " puntos", SoundEvents.VILLAGER_NO); return true; }
		switch (s.kind()) {
			case "puerta" -> { if (opened.contains(s.arg())) return false; opened.add(s.arg()); map.open(s.arg()); com.armas.Nav.forget(); for (String c : s.arg().split("\\|")) open.add(c); }
			case "arma" -> { if (owns(p, s.arg())) { for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).is(Armas.ITEMS.get(s.arg()))) ammo(p, p.getInventory().getItem(i)); } else give(p, s.arg()); }
			case "caja" -> { var options = Armas.GUNS.stream().map(g -> g.stats.id()).filter(id -> !owns(p, id)).toList(); give(p, options.get(rnd.nextInt(options.size()))); }
			case "municion" -> { for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).getItem() instanceof GunItem) ammo(p, p.getInventory().getItem(i)); }
			case "mejora" -> { if (!(held.getItem() instanceof GunItem) || held.getOrDefault(Armas.POWER, 0) >= 3) { say(p, "Esta arma no se puede mejorar más", SoundEvents.VILLAGER_NO); return true; } held.set(Armas.POWER, held.getOrDefault(Armas.POWER, 0) + 1); }
			case "accesorios" -> { if (!(held.getItem() instanceof GunItem g)) return true; ItemStack model = gun(g.stats.id(), 9); for (char c : g.stats.slots().toCharArray()) GunItem.setAttachment(held, c, GunItem.attachment(model, c)); held.set(Armas.AMMO, Math.min(GunItem.ammo(held), g.magSize(held))); }
			default -> { if (!perks.computeIfAbsent(p.getUUID(), k -> new HashSet<>()).add(s.kind())) { say(p, "Ya tienes esta ventaja", SoundEvents.VILLAGER_NO); return true; } applyPerks(p); }
		}
		addPoints(p, -cost);
		say(p, "Comprado: " + label(p, s), SoundEvents.EXPERIENCE_ORB_PICKUP);
		return true;
	}

	private void say(ServerPlayer p, String text, SoundEvent sound) {
		p.sendOverlayMessage(Component.literal(text));
		level.playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, .6f, 1);
	}

	private boolean perk(ServerPlayer p, String k) { return perks.getOrDefault(p.getUUID(), Set.of()).contains(k); }
	private void applyPerks(ServerPlayer p) { attr(p, Attributes.MAX_HEALTH, perk(p, "vida") ? 40 : 20); attr(p, Attributes.MOVEMENT_SPEED, perk(p, "velocidad") ? .122 : .1); }
	@Override int regenDelay(ServerPlayer p) { return perk(p, "medico") ? 40 : 100; }
	private static void attr(LivingEntity e, Holder<Attribute> a, double v) { var i = e.getAttribute(a); if (i != null) i.setBaseValue(v); }

	// ---- combate ----
	@Override boolean allowDamage(ServerPlayer p, ServerPlayer attacker) { return attacker == null && restartAt < 0 && !ko.containsKey(p.getUUID()); }
	@Override void damaged(LivingEntity victim, ServerPlayer attacker) { if (attacker != null && victim instanceof Mob) addPoints(attacker, 10); }

	@Override void death(LivingEntity victim, ServerPlayer killer) {
		if (victim instanceof Mob z && alive.remove(z)) {
			bosses().dead(z); if (z instanceof com.armas.Boss b && b.kind().ordinal() < com.armas.Boss.Kind.TITAN.ordinal()) { var team = fighting(); for (ServerPlayer p : team) addPoints(p, 60 * replaced / team.size() + 100); if (round % 5 == 0) drop("municion", z.position()); }
			if (is(z, "Explosivo")) com.armas.Grenades.blast(level, z.position().add(0, 1, 0), 4, 14, z, "");
			if (killer != null && finale == 0 && server.getTickCount() - lastDrop > 400 && rnd.nextInt(18) == 0) { lastDrop = server.getTickCount(); drop(new String[] {"municion", "instantanea", "dobles", "bomba"}[rnd.nextInt(4)], z.position()); }
			if (killer != null) addPoints(killer, Combat.lastHead ? 100 : 60); else board(); }
		if (victim instanceof ServerPlayer p && restartAt < 0) {
			down.add(p.getUUID());
			for (ServerPlayer o : server.getPlayerList().getPlayers()) o.sendSystemMessage(Component.literal(p.getScoreboardName() + " ha caído. Volverá si superáis la ronda."));
			if (fighting().isEmpty()) {
				for (ServerPlayer o : server.getPlayerList().getPlayers()) title(o, "Fin de la partida", "Habéis llegado a la ronda " + round);
				over("Ronda " + round);
			}
		}
	}

	// ---- derribados ----
	private static final class Down { int left = 700, help; }
	private final Map<UUID, Down> ko = new HashMap<>();
	private final Set<UUID> dying = new HashSet<>();
	private List<ServerPlayer> standing() { return fighting().stream().filter(p -> !ko.containsKey(p.getUUID())).toList(); }
	public boolean isDown(ServerPlayer p) { return ko.containsKey(p.getUUID()); }
	@Override public boolean canFight(ServerPlayer p) { return !ko.containsKey(p.getUUID()); }

	@Override boolean mayDie(ServerPlayer p) {
		if (restartAt >= 0 || dying.contains(p.getUUID()) || down.contains(p.getUUID()) || standing().stream().noneMatch(o -> o != p)) return true;
		p.setHealth(1);
		if (ko.putIfAbsent(p.getUUID(), new Down()) == null) {
			attr(p, Attributes.MOVEMENT_SPEED, .02); p.setGlowingTag(true);
			title(p, "Derribado", "Un compañero puede reanimarte");
			for (ServerPlayer o : server.getPlayerList().getPlayers()) if (o != p) o.sendSystemMessage(Component.literal(p.getScoreboardName() + " ha caído. Agáchate a su lado para reanimar."));
		}
		return false;
	}
	private void up(ServerPlayer p, float health) { ko.remove(p.getUUID()); p.setGlowingTag(false); applyPerks(p); p.setHealth(health); }
	private void downed() {
		for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
			Down d = ko.get(p.getUUID());
			if (d == null) continue;
			ServerPlayer helper = standing().stream().filter(o -> o.isCrouching() && o.distanceTo(p) < 2.4).findFirst().orElse(null);
			if (helper != null) {
				if (++d.help >= 70) { up(p, p.getMaxHealth() / 2); title(p, "", "Te han reanimado"); level.playSound(null, p.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, .5f, 1.4f); addPoints(helper, 100); continue; }
				if (d.help % 5 == 0) { String bar = "Reanimando " + d.help * 100 / 70 + "%"; helper.sendOverlayMessage(Component.literal(bar)); p.sendOverlayMessage(Component.literal(bar)); }
			} else {
				d.help = 0;
				if (server.getTickCount() % 8 == 0) for (ServerPlayer o : standing()) if (o.distanceTo(p) < 2.6) o.sendOverlayMessage(Component.literal("Agáchate para reanimar a " + p.getScoreboardName()));
				if (d.left % 20 == 0) p.sendOverlayMessage(Component.literal("Derribado · te quedan " + d.left / 20 + " s"));
				if (--d.left <= 0 || standing().isEmpty()) bleed(p);
			}
		}
	}
	private void bleed(ServerPlayer p) { ko.remove(p.getUUID()); p.setGlowingTag(false); dying.add(p.getUUID()); try { p.kill(level); } finally { dying.remove(p.getUUID()); } }

	// ---- potenciadores ----
	private record Drop(net.minecraft.world.entity.item.ItemEntity e, String kind, int until) {}
	private final List<Drop> drops = new ArrayList<>();
	private int instaUntil, doubleUntil, lastDrop;
	public int boosts() { return drops.size(); }
	public void drop(String kind, Vec3 at) {
		var item = switch (kind) { case "municion" -> Armas.ITEMS.get("ammo_762"); case "instantanea" -> net.minecraft.world.item.Items.SKELETON_SKULL; case "dobles" -> net.minecraft.world.item.Items.GOLD_INGOT; default -> net.minecraft.world.item.Items.NETHER_STAR; };
		ItemStack s = new ItemStack(item);
		s.set(Armas.LIVE, true);
		var e = new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y + .4, at.z, s, 0, .1, 0);
		e.setNeverPickUp(); e.setGlowingTag(true); e.setCustomName(Component.literal(boost(kind))); e.setCustomNameVisible(true);
		level.addFreshEntity(e);
		drops.add(new Drop(e, kind, server.getTickCount() + 500));
	}
	private static String boost(String k) { return switch (k) { case "municion" -> "Munición máxima"; case "instantanea" -> "Baja instantánea"; case "dobles" -> "Puntos dobles"; default -> "Bomba"; }; }
	private void boosts(List<ServerPlayer> players, int now) {
		for (Drop d : List.copyOf(drops)) {
			boolean got = players.stream().anyMatch(p -> p.distanceTo(d.e) < 1.7);
			if (!got && now < d.until && d.e.isAlive()) continue;
			drops.remove(d); d.e.discard();
			if (!got) continue;
			for (ServerPlayer p : server.getPlayerList().getPlayers()) { title(p, "", boost(d.kind)); level.playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, .8f, 1.5f); }
			switch (d.kind) {
				case "municion" -> { for (ServerPlayer p : players) { for (int i = 0; i < 3; i++) if (p.getInventory().getItem(i).getItem() instanceof GunItem g) { ammo(p, p.getInventory().getItem(i)); p.getInventory().getItem(i).set(Armas.AMMO, g.magSize(p.getInventory().getItem(i))); } grenades(p); } }
				case "instantanea" -> { instaUntil = now + 500; Combat.bonus = 60; }
				case "dobles" -> doubleUntil = now + 500;
				default -> { for (Mob z : List.copyOf(alive)) if (z.getMaxHealth() < 600 && z != titan) z.kill(level); for (ServerPlayer p : players) addPoints(p, 300); }
			}
		}
		if (instaUntil > 0 && now >= instaUntil) { instaUntil = 0; Combat.bonus = 1; }
	}
	private static void grenades(ServerPlayer p) { ItemStack g = p.getInventory().getItem(6); if (g.isEmpty() || g.is(Armas.ITEMS.get("granada"))) p.getInventory().setItem(6, new ItemStack(Armas.ITEMS.get("granada"), 3)); }

	// ---- objetivo: energía, tres piezas y rescate ----
	private boolean power;
	private int parts, rescueAt = -1;
	public String goal() {
		if (restartAt >= 0) return "Partida terminada";
		if (finale == 1) return "Acabad con el Titán";
		if (finale == 2) return "¡A la salida! " + Math.max(0, (exitAt - server.getTickCount()) / 20) + " s";
		if (rescueAt >= 0) return "Resistid: " + Math.max(0, (rescueAt - server.getTickCount()) / 20) + " s";
		return !power ? "Encended la energía" : parts < 3 ? "Piezas de radio: " + parts + " de 3" : "Usad la radio del inicio";
	}
	private boolean objective(ServerPlayer p, Station s) {
		switch (s.kind()) {
			case "energia" -> { if (power) return true; power = true; news("Energía encendida: ya funcionan las ventajas y las mejoras"); }
			case "pieza" -> { parts++; map.take(s); news("Pieza de radio: " + parts + " de 3"); }
			case "radio" -> {
				if (rescueAt >= 0 || finale > 0) return true;
				if (!power || parts < 3) { say(p, "Falta: " + (power ? "" : "energía") + (!power && parts < 3 ? " y " : "") + (parts < 3 ? 3 - parts + " piezas" : ""), SoundEvents.VILLAGER_NO); return true; }
				rescueAt = server.getTickCount() + 90 * 20; news("¡Rescate en camino! Aguantad 90 segundos");
			}
			default -> { return false; }
		}
		addPoints(p, 200); board();
		return true;
	}
	private void news(String s) { for (ServerPlayer o : server.getPlayerList().getPlayers()) { title(o, "", s); level.playSound(null, o.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, .8f, 1); } }
	private void win() {
		for (ServerPlayer o : server.getPlayerList().getPlayers()) title(o, "¡Rescatados!", "Habéis escapado en la ronda " + round);
		rescueAt = -1; over("Rescatados en la ronda " + round);
	}
	/** Para las pruebas. */
	public void soon() { rescueAt = server.getTickCount() + 20; }

	// ---- final: el Titán y la huida ----
	private int finale, exitAt, waveAt, slamAt = -1, lostAt; // finale: 1 Titán, 2 huida
	private Mob titan; private Vec3 exit = Vec3.ZERO; private float titanWas = 1; private Vec3 slam = Vec3.ZERO;
	public Mob titan() { return titan; }
	public Vec3 exit() { return exit; }
	public int finale() { return finale; }
	private void showBoss() { float k = titan == null || !titan.isAlive() ? 0 : titan.getHealth() / titan.getMaxHealth(); for (ServerPlayer p : people()) send(p, new com.armas.Net.Boss(finale == 1 && k > 0 ? "TITÁN" : "", k)); }
	private void wakeTitan(List<ServerPlayer> players) {
		finale = 1; rescueAt = -1; instaUntil = 0; Combat.bonus = 1; titanWas = 1; slamAt = -1; waveAt = server.getTickCount() + 120;
		boss = null; titan = summon(com.armas.Boss.Kind.TITAN, spawnPoint(players), 500, 11);
		attr(titan, Attributes.MAX_HEALTH, Math.min(1000, 450 + 200 * players.size() + 15 * round)); attr(titan, Attributes.MOVEMENT_SPEED, .25); attr(titan, Attributes.ATTACK_DAMAGE, 11); attr(titan, Attributes.KNOCKBACK_RESISTANCE, 1);
		titan.setHealth(titan.getMaxHealth()); if (players.size() > 3) titan.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, -1, Math.min(2, players.size() / 4), false, false));
		titan.setCustomName(Component.literal("Titán")); titan.setCustomNameVisible(true); titan.setGlowingTag(true);
		for (ServerPlayer o : people()) title(o, "El Titán", "Derribadlo para poder salir"); for (ServerPlayer o : people()) level.playSound(null, o.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 1, .7f);
	}
	private void titan(List<ServerPlayer> players, int now) {
		if (titan == null || !titan.isAlive() || titan.isRemoved()) { escape(players); return; }
		if (now % 4 == 0) showBoss();
		ServerPlayer near = players.stream().min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(titan))).orElseThrow();
		// Golpe al suelo: avisa un segundo antes con un círculo
		if (slamAt < 0 && near.distanceTo(titan) < 5.5 && now % 90 == 0) { slamAt = now + 20; slam = titan.position(); ((com.armas.Boss) titan).act(com.armas.Boss.WARN); level.playSound(null, titan.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2, .8f); }
		if (slamAt >= 0) {
			titan.getNavigation().stop();
			if (now % 3 == 0) for (int i = 0; i < 36; i++) level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, slam.x + Math.cos(i * Math.PI / 18) * 5, slam.y + .1, slam.z + Math.sin(i * Math.PI / 18) * 5, 1, 0, 0, 0, 0);
			if (now >= slamAt) { slamAt = -1; ((com.armas.Boss) titan).act(com.armas.Boss.CALM); level.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION, slam.x, slam.y + .5, slam.z, 14, 2.5, .2, 2.5, 0); level.playSound(null, slam.x, slam.y, slam.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2, .7f); for (ServerPlayer p : players) if (p.position().distanceTo(slam) < 5) p.hurtServer(level, level.damageSources().mobAttack(titan), 11); }
		}
		// Piedras a quien se queda lejos
		if (now % 70 == 0 && near.distanceTo(titan) > 7) { var far = players.stream().filter(p -> titan.hasLineOfSight(p) && p.distanceTo(titan) < 32).toList(); if (!far.isEmpty()) { ServerPlayer p = far.get(rnd.nextInt(far.size())); spits.add(new Spit(titan.getEyePosition(), p.position(), now, titan, 9)); level.playSound(null, titan.blockPosition(), SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 1.2f, .6f); } }
		// A dos tercios y a uno llama a los suyos
		float k = titan.getHealth() / titan.getMaxHealth();
		if (titanWas > .66f && k <= .66f || titanWas > .33f && k <= .33f) { for (int i = 0; i < 5 + players.size(); i++) spawnZombie(players); news("El Titán llama a la horda"); drop("municion", near.position().add(1, 0, 1)); }
		titanWas = k;
		// Si pierde de vista a todos, reaparece cerca
		if (players.stream().anyMatch(titan::hasLineOfSight)) lostAt = now; else if (now - lostAt > 160) { lostAt = now; Vec3 v = spawnPoint(players); titan.teleportTo(v.x, v.y, v.z); level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, v.x, v.y + 1, v.z, 60, 1, 1.5, 1, .02); }
	}
	private void escape(List<ServerPlayer> players) {
		finale = 2; titan = null; showBoss();
		Vec3 mid = players.getFirst().position(); var nav = com.armas.Nav.of(level);
		var far = open.stream().map(id -> map.rooms.get(id)).max(java.util.Comparator.comparingDouble(q -> q.center().distanceToSqr(mid))).orElse(map.start);
		var cell = nav.cell(far.center()); exit = cell != null ? Vec3.atBottomCenterOf(cell) : far.graves.isEmpty() ? start() : far.graves.getFirst();
		exitAt = server.getTickCount() + com.armas.Match.scale(20 * (40 + (int) (exit.distanceTo(mid) * .7)));
		for (ServerPlayer o : people()) title(o, "¡A la salida!", "Esto se derrumba");
	}
	private boolean out(ServerPlayer p) { return p.position().distanceTo(exit) < 3.8; }
	private void flee(List<ServerPlayer> players, int now) {
		if (now % 3 == 0) { level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, exit.x, exit.y + 1.2, exit.z, 6, 1.6, 1, 1.6, 0); for (int i = 0; i < 24; i++) level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, exit.x + Math.cos(i * Math.PI / 12) * 3.6, exit.y + .1, exit.z + Math.sin(i * Math.PI / 12) * 3.6, 1, 0, 0, 0, 0); }
		if (now % 45 == 0) for (ServerPlayer p : players) { level.playSound(null, p.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.AMBIENT, .5f, .5f); level.sendParticles(net.minecraft.core.particles.ParticleTypes.ASH, p.getX(), p.getY() + 3, p.getZ(), 60, 5, 1, 5, 0); }
		var human = players.stream().filter(p -> !com.armas.Bots.is(p)).toList();
		if (!human.isEmpty() && human.stream().allMatch(this::out) && ko.keySet().stream().allMatch(id -> server.getPlayerList().getPlayer(id) instanceof ServerPlayer o && com.armas.Bots.is(o))) { win(); return; }
		if (now < exitAt) return;
		if (human.stream().anyMatch(this::out)) { win(); return; }
		for (ServerPlayer o : people()) title(o, "Derrumbe", "Os habéis quedado a las puertas");
		over("Atrapados en la ronda " + round);
	}
	private void over(String text) { boss = null; bosses().clear(); finale = 0; exitAt = 0; showBoss(); summary(text); alive.forEach(z -> z.discard()); alive.clear(); for (UUID id : List.copyOf(ko.keySet())) { ServerPlayer p = server.getPlayerList().getPlayer(id); if (p != null) up(p, 10); } restartAt = server.getTickCount() + 260; }
	@Override List<com.armas.Net.Pin> pins(ServerPlayer p) {
		List<com.armas.Net.Pin> out = new ArrayList<>();
		if (finale == 2) out.add(new com.armas.Net.Pin(com.armas.Net.PIN_FLAG, -1, (float) exit.x, (float) exit.y + 1.8f, (float) exit.z, 0, "SALIDA"));
		for (UUID id : ko.keySet()) { ServerPlayer o = server.getPlayerList().getPlayer(id); if (o != null && o != p) out.add(new com.armas.Net.Pin(com.armas.Net.PIN_HELP, -1, (float) o.getX(), (float) o.getY() + 1.4f, (float) o.getZ(), 0, "Reanimar a " + o.getScoreboardName())); }
		return out;
	}
	@Override java.util.function.Consumer<ServerPlayer> memory(ServerPlayer p) { // puntos y ventajas ya se guardan por jugador
		boolean fine = !down.contains(p.getUUID());
		return q -> { if (fine && down.remove(q.getUUID())) spawn(q); };
	}

	// ---- bots de apoyo, solo si el anfitrión los pide ----
	@Override public List<? extends LivingEntity> foes(ServerPlayer b) { return alive.stream().filter(z -> z.isAlive()).toList(); }
	@Override public boolean rush(ServerPlayer b) { return ko.keySet().stream().anyMatch(id -> !id.equals(b.getUUID())) || finale == 2; }
	@Override public Vec3 goal(ServerPlayer b, com.armas.Bots.Mind m) {
		if (finale == 2) return exit;
		var hurt = ko.keySet().stream().map(id -> server.getPlayerList().getPlayer(id)).filter(o -> o != null && o != b).min(java.util.Comparator.comparingDouble(o -> o.distanceToSqr(b))); if (hurt.isPresent()) return hurt.get().position();
		var lead = standing().stream().filter(o -> !com.armas.Bots.is(o)).min(java.util.Comparator.comparingDouble(o -> o.distanceToSqr(b))); Vec3 at = lead.map(o -> o.position()).orElse(start());
		var around = com.armas.Nav.of(level).around(at, 6); return around.isEmpty() ? at : Vec3.atBottomCenterOf(around.get(rnd.nextInt(around.size())));
	}
	@Override public boolean wait(ServerPlayer b, com.armas.Bots.Mind m) { return rush(b) || rnd.nextInt(60) > 0; }
	@Override public void think(ServerPlayer b, com.armas.Bots.Mind m) {
		boolean help = ko.keySet().stream().map(id -> server.getPlayerList().getPlayer(id)).anyMatch(o -> o != null && o != b && o.distanceTo(b) < 2.2); b.setShiftKeyDown(help);
		if (ko.containsKey(b.getUUID())) m.goal = null;
		if (m.job != round) { m.job = round; String[] tier = round < 4 ? new String[] {"ump45", "mini14", "akm"} : round < 9 ? new String[] {"m416", "beryl", "dp28"} : new String[] {"m249", "groza", "mg3"}; if (round % 4 == 1 && round > 1 || guns(b) < 2) { b.getInventory().setItem(0, gun(tier[rnd.nextInt(3)], 4)); b.getInventory().getItem(0).set(Armas.POWER, Math.min(3, round / 5)); } }
	}

	// ---- escupidores y explosivos ----
	private record Spit(Vec3 from, Vec3 to, int at, Mob by, float hurt) {}
	private final List<Spit> spits = new ArrayList<>();
	private static boolean is(Mob z, String name) { return z.getCustomName() != null && z.getCustomName().getString().equals(name); }
	private void specials(List<ServerPlayer> players, int now) {
		for (Mob z : List.copyOf(alive)) {
			if (is(z, "Explosivo") && players.stream().anyMatch(p -> p.distanceTo(z) < 1.9)) { z.kill(level); continue; }
			if (!is(z, "Escupidor") || (now + z.getId()) % 55 != 0) continue;
			ServerPlayer p = players.stream().filter(o -> o.distanceTo(z) < 18 && z.hasLineOfSight(o)).min(java.util.Comparator.comparingDouble(o -> o.distanceTo(z))).orElse(null);
			if (p == null) continue;
			spits.add(new Spit(z.getEyePosition(), p.position(), now, z, 0));
			level.playSound(null, z.blockPosition(), SoundEvents.LLAMA_SPIT, SoundSource.HOSTILE, 1.5f, .7f);
		}
		for (Spit q : List.copyOf(spits)) {
			double k = (now - q.at) / 18.0;
			Vec3 v = q.from.lerp(q.to, Math.min(1, k)).add(0, Math.sin(Math.min(1, k) * Math.PI) * 1.6, 0);
			level.sendParticles(q.hurt > 0 ? new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState()) : net.minecraft.core.particles.ParticleTypes.ITEM_SLIME, v.x, v.y, v.z, 5, .1, .1, .1, 0);
			if (k < 1) continue;
			spits.remove(q);
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.SNEEZE, v.x, v.y + .2, v.z, 24, .8, .2, .8, .02);
			for (ServerPlayer p : players) if (p.position().distanceTo(q.to) < (q.hurt > 0 ? 2.4 : 1.8)) p.hurtServer(level, level.damageSources().mobAttack(q.by), q.hurt > 0 ? q.hurt : 4 + round * .2f);
		}
	}

	private void startRound() {
		round++;
		repairs.clear();
		int players = Math.max(1, fighting().size());
		toSpawn = 5 + round * 3 + (players - 1) * (2 + round);
		boolean big = round % 5 == 0; dogs = round % 10 == 5;
		boss = bosses().pick(round); bossAt = server.getTickCount() + (big ? 60 : 140); replaced = Math.max(2, big ? toSpawn / 2 : toSpawn / 4); toSpawn -= replaced;
		for (ServerPlayer p : fighting()) { ItemStack g = p.getInventory().getItem(6); if (g.isEmpty()) p.getInventory().setItem(6, new ItemStack(Armas.ITEMS.get("granada"), 1)); else if (g.is(Armas.ITEMS.get("granada")) && g.getCount() < 3) g.grow(1); }
		nextRoundAt = -1;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) title(p, "Ronda " + round, (big ? "Jefe: " : "Con ") + boss.title);
		board();
	}

	private Vec3 spawnPoint(List<ServerPlayer> players) {
		List<Vec3> all = new ArrayList<>(), good = new ArrayList<>();
		for (String c : open) for (Vec3 v : map.graves(c)) {
			double d = players.stream().mapToDouble(p -> p.position().distanceTo(v)).min().orElse(99);
			if (d > 5) all.add(v);
			if (d > 9 && d < 38) good.add(v);
		}
		var from = good.isEmpty() ? all : good;
		return from.isEmpty() ? start() : from.get(rnd.nextInt(from.size()));
	}

	private String only = "";
	/** Para las pruebas: saca un enemigo concreto en un sitio concreto. */
	public Mob spawn(String kind, Vec3 at) { only = kind; try { spawnZombie(standing()); } finally { only = ""; } Mob z = alive.getLast(); z.teleportTo(at.x, at.y, at.z); return z; }
	private void spawnZombie(List<ServerPlayer> players) {
		int kind = only.isEmpty() ? rnd.nextInt(20) : 10;
		boolean dog = dogs, spitter = !dog && round >= 4 && kind >= 18, bomb = !dog && round >= 6 && kind >= 16 && kind < 18;
		if (!only.isEmpty()) { dog = only.equals("perro"); spitter = only.equals("escupidor"); bomb = only.equals("explosivo"); }
		Mob z = (dog ? EntityTypes.WOLF : spitter ? EntityTypes.DROWNED : bomb ? EntityTypes.HUSK : EntityTypes.ZOMBIE).create(level, EntitySpawnReason.EVENT);
		if (z == null) return;
		Vec3 at = spawnPoint(players);
		z.snapTo(at.x, at.y, at.z, rnd.nextFloat() * 360, 0);
		if (z instanceof Zombie q) q.setBaby(false);
		z.setPersistenceRequired();
		double hp = 12 + round * 4, speed = Math.min(.33, .2 + round * .006 + rnd.nextFloat() * .04), damage = 4 + round * .25, scale = 1;
		if (dog) { hp = 8 + round * 2; speed = .36; damage = 3 + round * .2; }
		else if (spitter) { speed = .16; z.setCustomName(Component.literal("Escupidor")); }
		else if (bomb) { speed = .27; scale = 1.1; z.setCustomName(Component.literal("Explosivo")); }
		else if (round >= 5 && kind <= 1) { hp *= 4; scale = 1.3; speed = .2; damage *= 1.5; z.setCustomName(Component.literal("Bruto")); }
		else if (round >= 3 && kind <= 5) { hp *= .6; speed = .35; scale = .92; z.setCustomName(Component.literal("Corredor")); }
		attr(z, Attributes.MAX_HEALTH, Math.min(1000, hp)); attr(z, Attributes.MOVEMENT_SPEED, speed); attr(z, Attributes.ATTACK_DAMAGE, damage);
		attr(z, Attributes.SCALE, scale); attr(z, Attributes.FOLLOW_RANGE, 64); if (scale > 1) attr(z, Attributes.KNOCKBACK_RESISTANCE, 1);
		z.setHealth(z.getMaxHealth());
		level.addFreshEntity(z);
		alive.add(z);
		toSpawn--;
	}

	@Override void tick() {
		int now = server.getTickCount();
		var all = server.getPlayerList().getPlayers();
		if (restartAt >= 0) {
			if (now < restartAt) return;
			reset();
			for (ServerPlayer p : all) { points.put(p.getUUID(), 500); p.getInventory().clearContent(); p.setGlowingTag(false); if (p.isAlive()) spawn(p); }
			board();
			return;
		}
		downed();
		var players = standing();
		if (players.isEmpty()) return;
		boosts(players, now); specials(players, now); bossTurn(players, now);
		if (rescueAt >= 0) { if (now >= rescueAt) { wakeTitan(players); return; } if (toSpawn < 6) toSpawn = 12; if (now % 20 == 0) board(); }
		if (finale == 1) { nextRoundAt = -1; titan(players, now); if (alive.size() < 5 && now >= waveAt) toSpawn = Math.max(toSpawn, 3); if (now % 20 == 0) board(); }
		else if (finale == 2) { nextRoundAt = -1; if (toSpawn < 6) toSpawn = 12; if (now % 20 == 0) board(); flee(players, now); if (finale == 0) return; }
		if (nextRoundAt >= 0 && now >= nextRoundAt) startRound();
		if (nextRoundAt >= 0 && now % 20 == 0) board(); // cuenta atrás
		alive.removeIf(z -> z.isRemoved() || !z.isAlive());
		if (quiet) { toSpawn = 0; boss = null; nextRoundAt = now + 200; }
		if (toSpawn > 0 && alive.size() < (finale == 1 ? 9 : 28) && now % Math.max(6, 24 - round) == 0) spawnZombie(players);
		if (finale == 0 && round > 0 && nextRoundAt < 0 && toSpawn == 0 && boss == null && alive.isEmpty()) {
			nextRoundAt = now + BREAK * 20;
			var back = new HashSet<>(down);
			down.clear();
			for (ServerPlayer p : all) if (ko.containsKey(p.getUUID())) up(p, p.getMaxHealth() / 2);
			for (ServerPlayer p : all) { if (back.contains(p.getUUID()) && p.isAlive()) spawn(p); title(p, "Ronda superada", "Siguiente en " + BREAK + " segundos"); }
		}
		if (now % 20 == 0) for (Mob z : alive) {
			ServerPlayer near = players.stream().min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(z))).orElseThrow();
			z.setTarget(near);
			if (near.distanceTo(z) > 45 || z.getY() < Complex.Y - 3) { Vec3 v = spawnPoint(players); z.teleportTo(v.x, v.y, v.z); }
		}
		// Los zombies arrancan las tablas que tienen delante
		if (now % 30 == 0) for (String key : opened) {
			var boards = map.boards(key).stream().filter(b -> !level.getBlockState(b).isAir()).toList();
			if (boards.isEmpty() || alive.stream().noneMatch(z -> boards.stream().anyMatch(b -> b.distToCenterSqr(z.position()) < 5))) continue;
			map.board(key, false, b -> true); com.armas.Nav.forget();
			level.playSound(null, boards.getFirst(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 1, 1);
		}
		if (now % 8 == 0) for (ServerPlayer p : players) {
			Station best = null; double d = 3.2 * 3.2;
			for (var e : map.stations.entrySet()) {
				double q = e.getKey().distToCenterSqr(p.getX(), p.getEyeY(), p.getZ());
				if (q < d && !(e.getValue().kind().equals("puerta") && opened.contains(e.getValue().arg())) && !(e.getValue().kind().equals("barricada") && !opened.contains(e.getValue().arg()))) { d = q; best = e.getValue(); }
			}
			if (best != null && now - lastUse.getOrDefault(p.getUUID(), -99) > 30) p.sendOverlayMessage(Component.literal("Clic derecho: " + label(p, best) + (cost(p, best) > 0 ? "  [" + cost(p, best) + "]" : "")));
		}
		for (ServerPlayer p : players) if (p.getY() < Complex.Y - 6) p.teleportTo(start().x, Complex.Y, start().z);
	}

	private List<String> lines() {
		List<String> out = new ArrayList<>(List.of(goal()));
		int now = server.getTickCount();
		if (now < instaUntil) out.add("Baja instantánea: " + (instaUntil - now) / 20 + " s");
		if (now < doubleUntil) out.add("Puntos dobles: " + (doubleUntil - now) / 20 + " s");
		server.getPlayerList().getPlayers().stream().limit(8).forEach(p -> out.add(points(p) + "  " + p.getScoreboardName() + (down.contains(p.getUUID()) ? " (caído)" : ko.containsKey(p.getUUID()) ? " (KO)" : "")));
		return out;
	}

	private void board() {
		int left = (nextRoundAt - server.getTickCount() + 19) / 20;
		sendBoard(nextRoundAt >= 0 ? "RONDA " + (round + 1) + " EN " + Math.max(0, left) + " s" : "ZOMBIES · RONDA " + round, lines());
	}
}
