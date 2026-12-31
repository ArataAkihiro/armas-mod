package com.armas.game;

import com.armas.Armas;
import com.armas.Bots;
import com.armas.Match;
import com.armas.Net;
import com.armas.Sounds;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Buscar y destruir, capturar la bandera y dominio: equipos con algo más que hacer que disparar. */
public final class Objective extends Ffa {
	private static final double RADIUS = 5;
	private static final int PLANT = 60, DEFUSE = 110, FUSE = 40 * 20;

	/** Una zona del suelo con su letra: punto de dominio, sitio de bomba o base. */
	public static final class Zone {
		public final String name; public final Vec3 at;
		/** -1 de nadie, 0 rojo, 1 azul. */
		public int owner = -1;
		int taker = -1; float progress;
		final Map<BlockPos, BlockState> ring = new HashMap<>();
		Zone(String name, Vec3 at) { this.name = name; this.at = at; }
		boolean in(ServerPlayer p) { return Math.hypot(p.getX() - at.x, p.getZ() - at.z) < RADIUS && Math.abs(p.getY() - at.y) < 3; }
	}
	private final String kind;
	private final List<Zone> zones = new ArrayList<>();

	// Banderas
	public static final class Flag { public final int side; public Vec3 home, at; public UUID carrier; int backAt = -1; Display.ItemDisplay cloth; Flag(int side) { this.side = side; } public boolean safe() { return carrier == null && backAt < 0; } }
	private final Flag[] flags = {new Flag(0), new Flag(1)};
	private int endAt;

	// Bomba
	private enum Phase { FREEZE, LIVE, PLANTED, OVER }
	private Phase phase = Phase.FREEZE;
	private int until, round, planted = -1, helped;
	private UUID bomber, worker;
	private Vec3 bombAt;
	private int work;
	private Display.ItemDisplay bomb;
	private final Set<UUID> out = new HashSet<>();
	private int sitePick;

	Objective(MinecraftServer server, String mode) { super(server, mode); kind = mode; setup(); }

	// Consultas para las pruebas
	public List<Zone> zones() { return zones; }
	public Flag flag(int side) { return flags[side]; }
	public String phase() { return phase.name(); }
	public int round() { return round; }
	public UUID bomber() { return bomber; }
	public int planted() { return planted; }
	public int attackers() { return attack(); }
	public void hurry() { until = server.getTickCount() + 1; }

	private int goalScore() { return switch (kind) { case "sd" -> Math.max(2, Match.scale(4)); case "flag" -> Math.max(1, Match.scale(3)); default -> Match.scale(150); }; }
	private List<ServerPlayer> all() { return server.getPlayerList().getPlayers(); }
	private static BlockPos under(Vec3 v) { return BlockPos.containing(v.x, v.y - .5, v.z); }
	private void tell(String s, int side) { for (ServerPlayer p : all()) if (side < 0 || side(p) == side) title(p, "", s); }
	private void noise(Vec3 at, SoundEvent s, float volume, float pitch) { level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch); }
	private void ring(SoundEvent s, float pitch) { for (ServerPlayer p : all()) level.playSound(null, p.blockPosition(), s, SoundSource.PLAYERS, .6f, pitch); }
	static String color(int side) { return side == 0 ? "rojo" : "azul"; }

	/** El sitio más despejado cerca de ahí al que se llega andando. */
	private Vec3 near(double x, double z) {
		return arena.spawns.stream().min(Comparator.comparingDouble(v -> Math.hypot(v.x - arena.cx - x, v.z - z) - .35 * arena.spawns.stream().filter(o -> o.distanceToSqr(v) < 20).count())).orElseThrow();
	}
	/** El mismo punto visto desde el otro equipo. */
	private Vec3 mirror(Vec3 v) { return near(arena.cx - v.x, -v.z); }
	/** Lado del mapa (-1 o 1 en z) de cada equipo. */
	private int end(int side) { return (side == 0) != swapped ? -1 : 1; }
	private int attack() { return (round - 1) / 3 % 2; }

	@Override void mapReady() { if (zones != null) setup(); }
	private void setup() {
		clean();
		switch (kind) {
			case "dom" -> { Vec3 a = near(-arena.halfX * .35, -arena.halfZ * .45); zones.add(new Zone("A", a)); zones.add(new Zone("B", near(0, 0))); zones.add(new Zone("C", mirror(a))); }
			case "flag" -> { Vec3 a = near(0, -arena.halfZ * .78), b = mirror(a); for (Flag f : flags) { f.home = f.at = end(f.side) < 0 ? a : b; f.carrier = null; f.backAt = -1; f.cloth = null; Zone z = new Zone(f.side == 0 ? "Base roja" : "Base azul", f.home); z.owner = f.side; zones.add(z); } endAt = server.getTickCount() + Match.scale(600) * 20; }
			default -> { round = 0; newRound(); }
		}
		zones.forEach(this::paint);
	}
	/** Deja el suelo como estaba y retira banderas y bomba. */
	private void clean() {
		zones.forEach(z -> z.ring.forEach((p, s) -> level.setBlock(p, s, 2))); zones.clear();
		for (Flag f : flags) { if (f.cloth != null) f.cloth.discard(); f.cloth = null; f.carrier = null; }
		if (bomb != null) bomb.discard(); bomb = null; bomber = null; planted = -1; out.clear();
	}
	@Override void stop() { clean(); super.stop(); }

	/** Círculo en el suelo con el color de quien manda. */
	private void paint(Zone z) {
		if (z.ring.isEmpty()) for (int x = -6; x <= 6; x++) for (int q = -6; q <= 6; q++) {
			double d = Math.hypot(x, q); BlockPos p = under(z.at).offset(x, 0, q);
			if (d < RADIUS - .6 || d > RADIUS + .4 || !level.getBlockState(p).isCollisionShapeFullBlock(level, p) || !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) continue;
			z.ring.put(p, level.getBlockState(p));
		}
		var c = Field.color(z.owner == 0 ? DyeColor.RED : z.owner == 1 ? DyeColor.BLUE : DyeColor.WHITE).defaultBlockState();
		z.ring.keySet().forEach(p -> level.setBlock(p, c, 2));
	}
	private Display.ItemDisplay show(ItemStack s, Vec3 at, float size) {
		Display.ItemDisplay d = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.EVENT);
		d.setItemStack(s); d.setTransformation(new com.mojang.math.Transformation(null, null, new org.joml.Vector3f(size), null)); d.setPosRotInterpolationDuration(2); d.setGlowingTag(true);
		d.snapTo(at.x, at.y, at.z, 0, 0); level.addFreshEntity(d);
		return d;
	}

	// ---- quién puede qué ----
	@Override void spawn(ServerPlayer p) {
		if (kind.equals("sd") && out.contains(p.getUUID()) && !cams.containsKey(p.getUUID())) { watch(p); return; }
		super.spawn(p);
		if (kind.equals("sd") && !p.isSpectator() && phase == Phase.FREEZE) p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
	}
	private void watch(ServerPlayer p) {
		p.getInventory().clearContent(); p.setGameMode(GameType.SPECTATOR);
		var mates = all().stream().filter(o -> o != p && side(o) == side(p) && o.isAlive() && !o.isSpectator()).toList();
		if (mates.isEmpty()) { p.setCamera(p); put(p, arena.cx, Field.Y + 16, 0); } else { ServerPlayer m = mates.get(rnd.nextInt(mates.size())); put(p, m.getX(), m.getY(), m.getZ()); p.setCamera(m); title(p, "", "Viendo a " + m.getScoreboardName()); }
	}
	@Override void join(ServerPlayer p) { if (kind.equals("sd") && phase != null && phase != Phase.FREEZE) out.add(p.getUUID()); super.join(p); if (kind.equals("sd") && phase == Phase.FREEZE && bomber == null) giveBomb(); }
	@Override void leave(ServerPlayer p) { lose(p); out.remove(p.getUUID()); super.leave(p); }
	@Override public boolean canFight(ServerPlayer p) { return !kind.equals("sd") || phase != Phase.FREEZE; }
	@Override boolean allowDamage(ServerPlayer p, ServerPlayer by) { return super.allowDamage(p, by) && !(kind.equals("sd") && (phase == Phase.FREEZE || phase == Phase.OVER)); }

	/** Suelta lo que lleve encima. */
	private void lose(ServerPlayer p) {
		for (Flag f : flags) if (p.getUUID().equals(f.carrier)) { f.carrier = null; f.at = p.position(); f.backAt = server.getTickCount() + 400; if (f.cloth != null) f.cloth.snapTo(f.at.x, f.at.y + 1, f.at.z, 0, 0); tell("La bandera " + color(f.side).replace("rojo", "roja") + " ha caído", -1); }
		if (p.getUUID().equals(bomber)) { bomber = null; bombAt = p.position(); if (bomb != null) bomb.discard(); bomb = show(new ItemStack(Items.TNT), bombAt.add(0, .3, 0), .6f); tell("La bomba ha caído al suelo", attack()); }
	}
	@Override void death(LivingEntity victim, ServerPlayer killer) {
		if (victim instanceof ServerPlayer p) { lose(p); if (kind.equals("sd") && phase != Phase.FREEZE) out.add(p.getUUID()); }
		super.death(victim, killer);
		if (kind.equals("sd")) eliminated();
	}

	// ---- dominio ----
	private void domination(int now) {
		for (Zone z : zones) {
			int[] n = new int[2];
			for (ServerPlayer p : all()) if (p.isAlive() && !p.isSpectator() && z.in(p)) n[side(p)]++;
			int by = n[0] > n[1] ? 0 : n[1] > n[0] ? 1 : -1;
			if (n[0] > 0 && n[1] > 0) continue; // disputada
			if (by < 0) { z.progress = Math.max(0, z.progress - .01f); continue; }
			if (by == z.owner) { z.progress = 0; continue; }
			if (z.taker != by) { z.taker = by; z.progress = 0; }
			z.progress += .009f * Math.min(3, n[by]);
			if (z.progress < 1) continue;
			z.progress = 0; z.owner = z.owner < 0 ? by : -1; paint(z);
			if (z.owner >= 0) { tell("Zona " + z.name + " para el equipo " + color(by), -1); for (ServerPlayer p : all()) if (z.in(p) && side(p) == by) kills.merge(p.getUUID(), 1, Integer::sum); }
			noise(z.at, z.owner < 0 ? SoundEvents.BEACON_DEACTIVATE : SoundEvents.BEACON_ACTIVATE, 2, 1.3f);
		}
		if (now % 40 == 0) for (Zone z : zones) if (z.owner >= 0) score[z.owner]++;
		for (int i = 0; i < 2; i++) if (score[i] >= goalScore()) { finish("el equipo " + color(i)); return; }
	}

	// ---- bandera ----
	private void flags(int now) {
		for (Flag f : flags) {
			if (f.cloth == null || f.cloth.isRemoved()) f.cloth = show(new ItemStack(Items.BANNER.pick(f.side == 0 ? DyeColor.RED : DyeColor.BLUE)), f.at.add(0, 1, 0), 1.6f);
			if (f.carrier != null) {
				ServerPlayer c = server.getPlayerList().getPlayer(f.carrier);
				if (c == null || !c.isAlive()) { f.carrier = null; f.backAt = now + 400; continue; }
				f.at = c.position(); f.cloth.snapTo(c.getX(), c.getY() + 2.7, c.getZ(), c.getYRot(), 0);
				Flag own = flags[1 - f.side];
				if (c.position().distanceTo(own.home) < 3.5) {
					if (!own.safe()) { if (now % 20 == 0) c.sendOverlayMessage(Component.literal("Recuperad antes vuestra bandera")); continue; }
					score[side(c)]++; kills.merge(c.getUUID(), 3, Integer::sum); back(f);
					tell(c.getScoreboardName() + " ha capturado la bandera", -1); ring(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.2f); board();
					if (score[side(c)] >= goalScore()) finish("el equipo " + color(side(c)));
				}
				continue;
			}
			if (f.backAt >= 0 && now >= f.backAt) { back(f); tell("La bandera " + (f.side == 0 ? "roja" : "azul") + " ha vuelto a su base", -1); }
			for (ServerPlayer p : all()) {
				if (!p.isAlive() || p.isSpectator() || p.position().distanceTo(f.at) > 2) continue;
				if (side(p) == f.side) { if (f.backAt >= 0) { back(f); kills.merge(p.getUUID(), 1, Integer::sum); tell(p.getScoreboardName() + " ha recuperado la bandera", -1); ring(SoundEvents.BEACON_POWER_SELECT, 1); } }
				else { f.carrier = p.getUUID(); f.backAt = -1; tell(p.getScoreboardName() + " lleva la bandera " + (f.side == 0 ? "roja" : "azul"), -1); ring(SoundEvents.RAID_HORN.value(), 1.4f); break; }
			}
		}
		if (now >= endAt && score[0] != score[1]) finish("el equipo " + color(score[0] > score[1] ? 0 : 1));
	}
	private void back(Flag f) { f.carrier = null; f.backAt = -1; f.at = f.home; f.cloth.snapTo(f.at.x, f.at.y + 1, f.at.z, 0, 0); }

	// ---- buscar y destruir ----
	private void newRound() {
		round++; phase = Phase.FREEZE; until = server.getTickCount() + 100; planted = -1; worker = null; work = 0; bomber = null; out.clear(); cams.clear();
		if (bomb != null) bomb.discard(); bomb = null;
		zones.forEach(z -> z.ring.forEach((p, s) -> level.setBlock(p, s, 2))); zones.clear();
		int d = end(1 - attack());
		zones.add(new Zone("A", near(-arena.halfX * .5, d * arena.halfZ * .42))); zones.add(new Zone("B", near(arena.halfX * .5, d * arena.halfZ * .42))); zones.forEach(this::paint);
		sitePick = rnd.nextInt(2);
		for (ServerPlayer p : all()) if (side.containsKey(p.getUUID())) {
			p.setCamera(p); p.setGameMode(GameType.ADVENTURE); if (p.isAlive()) spawn(p);
			title(p, "Ronda " + round, side(p) == attack() ? "Atacas: colocad la bomba en A o B" : "Defiendes: que no exploten A ni B");
		}
		giveBomb(); board();
	}
	private void giveBomb() {
		var team = all().stream().filter(p -> side(p) == attack()).toList(); if (team.isEmpty()) return;
		ServerPlayer p = team.get(rnd.nextInt(team.size())); bomber = p.getUUID(); title(p, "Llevas la bomba", "Mantén F dentro de A o B para colocarla");
	}
	private long up(int team) { return all().stream().filter(p -> side(p) == team && p.isAlive() && !p.isSpectator() && !out.contains(p.getUUID())).count(); }
	private void eliminated() {
		if (phase != Phase.LIVE && phase != Phase.PLANTED) return;
		if (up(1 - attack()) == 0) won(attack(), "Defensores eliminados"); else if (phase == Phase.LIVE && up(attack()) == 0) won(1 - attack(), "Atacantes eliminados");
	}
	private void won(int team, String why) {
		if (phase == Phase.OVER) return;
		phase = Phase.OVER; until = server.getTickCount() + 110; score[team]++;
		tell(why + " · ronda para el equipo " + color(team), -1); ring(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.4f); board();
		if (score[team] >= goalScore()) finish("el equipo " + color(team));
	}
	private void bomb(int now) {
		switch (phase) {
			case FREEZE -> {
				if ((until - now) % 20 == 0 && until > now) for (ServerPlayer p : all()) p.sendOverlayMessage(Component.literal("Empieza en " + (until - now) / 20));
				if (now < until) return;
				phase = Phase.LIVE; until = now + Match.scale(120) * 20; if (bomber == null) giveBomb();
				for (ServerPlayer p : all()) p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(.1);
			}
			case LIVE -> {
				if (now >= until) { won(1 - attack(), "Se acabó el tiempo"); return; }
				if (bomber == null && bombAt != null) for (ServerPlayer p : all()) if (side(p) == attack() && p.isAlive() && !p.isSpectator() && p.position().distanceTo(bombAt) < 1.8) { bomber = p.getUUID(); if (bomb != null) bomb.discard(); bomb = null; title(p, "Llevas la bomba", "Mantén F dentro de A o B"); break; }
				ServerPlayer p = bomber == null ? null : server.getPlayerList().getPlayer(bomber); Zone z = p == null ? null : zones.stream().filter(q -> q.in(p)).findFirst().orElse(null);
				if (z == null) { work = 0; return; }
				if (!acting(p)) { work = 0; if (now % 20 == 0) p.sendOverlayMessage(Component.literal("Mantén F para colocar la bomba")); return; }
				if (work++ % 5 == 0) { p.sendOverlayMessage(Component.literal("Colocando: " + work * 100 / PLANT + "%")); noise(p.position(), SoundEvents.UI_BUTTON_CLICK.value(), .4f, 1.6f); }
				if (work < PLANT) return;
				phase = Phase.PLANTED; planted = zones.indexOf(z); until = now + FUSE; work = 0; bomber = null; bombAt = p.position();
				bomb = show(new ItemStack(Items.TNT), bombAt.add(0, .3, 0), .6f); kills.merge(p.getUUID(), 2, Integer::sum);
				tell("Bomba colocada en " + z.name, -1); ring(SoundEvents.BEACON_POWER_SELECT, .7f);
			}
			case PLANTED -> {
				int left = until - now;
				if (left <= 0) { com.armas.Grenades.blast(level, bombAt.add(0, .5, 0), 13, 60, null, "granada"); if (bomb != null) bomb.discard(); bomb = null; won(attack(), "La bomba ha explotado"); return; }
				if (left % (left > 200 ? 20 : left > 60 ? 10 : 5) == 0) noise(bombAt, SoundEvents.NOTE_BLOCK_PLING.value(), 2, 1.9f);
				ServerPlayer d = all().stream().filter(p -> side(p) != attack() && p.isAlive() && !p.isSpectator() && p.position().distanceTo(bombAt) < 2.2).min(Comparator.comparingInt(p -> acting(p) ? 0 : 1)).orElse(null);
				if (d == null || !acting(d)) { work = 0; if (d != null && now % 20 == 0) d.sendOverlayMessage(Component.literal("Mantén F para desactivar la bomba")); return; }
				if (work++ % 5 == 0) d.sendOverlayMessage(Component.literal("Desactivando: " + work * 100 / DEFUSE + "%"));
				if (work >= DEFUSE) { kills.merge(d.getUUID(), 2, Integer::sum); if (bomb != null) bomb.discard(); bomb = null; won(1 - attack(), "Bomba desactivada"); }
			}
			case OVER -> { if (now >= until && restartAt < 0) newRound(); }
		}
		if (now % 20 == 0) for (ServerPlayer p : all()) if (p.isSpectator() && out.contains(p.getUUID()) && !cams.containsKey(p.getUUID()) && !(p.getCamera() instanceof ServerPlayer c && c != p && c.isAlive() && !c.isSpectator()) && up(side(p)) > 0) watch(p);
	}

	@Override void tick() {
		super.tick();
		if (restartAt >= 0) return;
		int now = server.getTickCount();
		switch (kind) { case "dom" -> domination(now); case "flag" -> flags(now); default -> bomb(now); }
		if (now % 10 == 0) for (ServerPlayer p : all()) status(p, now);
	}
	private void status(ServerPlayer p, int now) {
		int secs = kind.equals("flag") ? Math.max(0, endAt - now) / 20 : kind.equals("sd") && phase != Phase.OVER ? Math.max(0, until - now) / 20 : -1;
		String text = switch (kind) { case "dom" -> "Dominio · hasta " + goalScore(); case "flag" -> "Banderas · hasta " + goalScore(); default -> phase == Phase.PLANTED ? "BOMBA EN " + zones.get(planted).name : side(p) == attack() ? "Atacas · vivos " + up(side(p)) + " contra " + up(1 - side(p)) : "Defiendes · vivos " + up(side(p)) + " contra " + up(1 - side(p)); };
		send(p, new Net.Status(score[0], score[1], secs, side(p), text));
	}
	@Override List<Net.Pin> pins(ServerPlayer p) {
		List<Net.Pin> l = new ArrayList<>();
		switch (kind) {
			case "dom" -> zones.forEach(z -> l.add(new Net.Pin(Net.PIN_ZONE, z.owner, (float) z.at.x, (float) z.at.y + 2.5f, (float) z.at.z, z.taker == 1 ? -z.progress : z.progress, z.name)));
			case "flag" -> { for (Flag f : flags) if (!p.getUUID().equals(f.carrier)) l.add(new Net.Pin(Net.PIN_FLAG, f.side, (float) f.at.x, (float) f.at.y + 3, (float) f.at.z, 0, f.safe() ? "" : f.carrier != null ? side(p) == f.side ? "¡Robada!" : "Escóltala" : "En el suelo")); if (p.getUUID().equals(flags[1 - side(p)].carrier)) { Vec3 h = flags[side(p)].home; l.add(new Net.Pin(Net.PIN_ZONE, side(p), (float) h.x, (float) h.y + 3, (float) h.z, 0, "Tu base")); } }
			default -> {
				for (int i = 0; i < zones.size(); i++) if (planted < 0 || planted == i) { Zone z = zones.get(i); l.add(new Net.Pin(Net.PIN_ZONE, planted == i ? 0 : -1, (float) z.at.x, (float) z.at.y + 2.5f, (float) z.at.z, 0, z.name)); }
				if (side(p) == attack() && bomber == null && planted < 0 && bombAt != null && phase == Phase.LIVE) l.add(new Net.Pin(Net.PIN_BOMB, -1, (float) bombAt.x, (float) bombAt.y + 1, (float) bombAt.z, 0, "Bomba"));
			}
		}
		return l;
	}

	// ---- bots ----
	@Override public boolean rush(ServerPlayer b) { return kind.equals("sd") && phase == Phase.LIVE && b.getUUID().equals(bomber) || kind.equals("flag") && b.getUUID().equals(flags[1 - side(b)].carrier) || kind.equals("sd") && phase == Phase.PLANTED && side(b) != attack(); }
	@Override public boolean wait(ServerPlayer b, Bots.Mind m) { return switch (kind) { case "dom" -> zones.stream().anyMatch(z -> z.in(b) && z.owner != side(b)); case "sd" -> true; default -> rnd.nextInt(200) > 0; }; }
	@Override public void think(ServerPlayer b, Bots.Mind m) {
		super.think(b, m);
		if (!kind.equals("sd")) return;
		boolean work = phase == Phase.LIVE && b.getUUID().equals(bomber) && zones.stream().anyMatch(z -> z.in(b)) || phase == Phase.PLANTED && side(b) != attack() && b.position().distanceTo(bombAt) < 2;
		act(b, work); m.still = work || phase == Phase.FREEZE;
		if (phase == Phase.PLANTED && side(b) != attack() && !work) m.go(bombAt);
		// La bomba en el suelo: va a por ella el atacante que esté más cerca
		if (phase == Phase.LIVE && bomber == null && bombAt != null && side(b) == attack() && all().stream().filter(o -> Bots.is(o) && side(o) == attack() && o.isAlive() && !o.isSpectator()).min(Comparator.comparingDouble(o -> o.distanceToSqr(bombAt))).orElse(null) == b) m.go(bombAt);
	}
	private Vec3 inside(Zone z) { for (int i = 0; i < 30; i++) { Vec3 v = arena.spawns.get(rnd.nextInt(arena.spawns.size())); if (Math.hypot(v.x - z.at.x, v.z - z.at.z) < RADIUS - 1) return v; } return z.at; }
	@Override public Vec3 goal(ServerPlayer b, Bots.Mind m) {
		int s = side(b);
		switch (kind) {
			case "dom" -> { return inside(zones.stream().min(Comparator.comparingDouble(z -> z.at.distanceTo(b.position()) + (z.owner == s ? 55 : 0) + rnd.nextInt(35))).orElseThrow()); }
			case "flag" -> {
				Flag own = flags[s], foe = flags[1 - s];
				if (b.getUUID().equals(foe.carrier)) return own.home;
				if (!own.safe() && rnd.nextInt(3) > 0) return own.at;
				if (b.getId() % 3 == 0 && rnd.nextInt(4) > 0) return arena.spawns.stream().filter(v -> v.distanceTo(own.home) < 14).skip(rnd.nextInt(6)).findFirst().orElse(own.home);
				return foe.at;
			}
			default -> {
				if (phase == Phase.PLANTED) return side(b) == attack() ? arena.spawns.stream().filter(v -> v.distanceTo(bombAt) < 14 && v.distanceTo(bombAt) > 4).skip(rnd.nextInt(8)).findFirst().orElse(bombAt) : bombAt;
				if (s == attack()) return bomber == null && bombAt != null && rnd.nextBoolean() ? bombAt : inside(zones.get(sitePick));
				Zone z = zones.get(b.getId() % 2); return arena.spawns.stream().filter(v -> v.distanceTo(z.at) < 13).skip(rnd.nextInt(12)).findFirst().orElse(z.at);
			}
		}
	}
}
