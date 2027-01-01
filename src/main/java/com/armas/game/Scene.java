package com.armas.game;

import com.armas.Armas;
import com.armas.Bots;
import com.armas.Grenades;
import com.armas.Match;
import com.armas.Nav;
import com.armas.Net;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/** Lo que está vivo en un mapa: el tiempo que hace, cristales que se rompen, puertas y barriles que explotan. */
public final class Scene {
	public static final int DAY = 0, NIGHT = 1, RAIN = 2, FOG = 3, STORM = 4;
	/** El tiempo que hace ahora mismo. */
	private static int sky;
	public static int sky() { return sky; }
	static void sky(Game g, int s) { sky = s; g.time(s == NIGHT ? 13250 : s == STORM ? 13050 : 6000); for (ServerPlayer p : g.server.getPlayerList().getPlayers()) Game.send(p, new Net.Sky(s)); }
	static int pick(RandomSource r) { return Match.sky >= 0 ? Match.sky : new int[] {DAY, DAY, DAY, NIGHT, NIGHT, RAIN, FOG, STORM}[r.nextInt(8)]; }
	/** Hasta dónde ve un bot, según el tiempo y si el otro lleva la linterna encendida. */
	public static double sight(double range, boolean lit) { return switch (sky) { case NIGHT, STORM -> range * (lit ? .95 : .55); case FOG -> Math.min(range, 34); case RAIN -> range * .85; default -> range; }; }

	private static final int AGAIN = 75 * 20;
	private final ServerLevel level; private final Field field; private final RandomSource rnd;
	/** Sin nada que se rompa: en el prop hunt darían pistas falsas. */
	private final boolean calm;
	/** Lo cambiado, con lo que había antes y cuándo vuelve. */
	private record Was(BlockState state, int at) {}
	private final Map<BlockPos, Was> changed = new HashMap<>();
	private final Set<BlockPos> drums = new java.util.HashSet<>();
	private final Map<BlockPos, Integer> dents = new HashMap<>(), opened = new HashMap<>();
	private record Fuse(BlockPos at, int when, ServerPlayer by) {}
	private final List<Fuse> fuses = new ArrayList<>();

	Scene(ServerLevel level, Field field, RandomSource rnd, boolean barrels) { this.level = level; this.field = field; this.rnd = rnd; calm = !barrels; if (barrels) fill(); }
	private int now() { return level.getServer().getTickCount(); }

	// Consultas para las pruebas
	public Set<BlockPos> drums() { return drums; }
	public int broken() { return changed.size(); }
	public void soon() { changed.replaceAll((p, w) -> new Was(w.state, 0)); }

	private boolean free(BlockPos p) { return level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getBlockState(p.below()).isCollisionShapeFullBlock(level, p.below()); }
	/** Contra una pared y con sitio de sobra para pasar por delante. */
	private boolean corner(BlockPos p) {
		if (!free(p)) return false;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (!level.getBlockState(p.relative(d)).isCollisionShapeFullBlock(level, p.relative(d))) continue;
			boolean ok = true; for (int i = 1; i < 4 && ok; i++) for (int k = -2; k <= 2 && ok; k++) ok = free(p.relative(d.getOpposite(), i).relative(d.getClockWise(), k));
			if (ok && free(p.relative(d.getClockWise())) && free(p.relative(d.getCounterClockWise()))) return true;
		}
		return false;
	}
	private void fill() {
		for (int i = 0; i < 1500 && drums.size() < 14; i++) {
			BlockPos s = BlockPos.containing(field.spawns.get(rnd.nextInt(field.spawns.size()))), p = s.relative(Direction.Plane.HORIZONTAL.getRandomDirection(rnd)), q = new BlockPos(2 * field.cx - p.getX(), p.getY(), -p.getZ());
			if (drums.stream().anyMatch(d -> d.distSqr(p) < 150 || d.distSqr(q) < 150) || !corner(p) || field.mirrored && (p.distSqr(q) < 150 || !corner(q))) continue;
			for (BlockPos d : field.mirrored ? new BlockPos[] {p, q} : new BlockPos[] {p}) { drums.add(d); level.setBlock(d, Armas.DRUM.defaultBlockState(), 2); }
		}
		Nav.forget();
	}

	private void change(BlockPos p, BlockState to) { changed.putIfAbsent(p.immutable(), new Was(level.getBlockState(p), now() + AGAIN)); level.setBlock(p, to, 2); }
	private static boolean glass(BlockState s) { return s.getSoundType() == SoundType.GLASS && !s.is(Blocks.SEA_LANTERN) && !s.is(Blocks.GLOWSTONE); }
	private void shatter(BlockPos p) {
		BlockState s = level.getBlockState(p); change(p, Blocks.AIR.defaultBlockState());
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), p.getX() + .5, p.getY() + .5, p.getZ() + .5, 22, .3, .3, .3, .05);
		level.playSound(null, p, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.6f, .9f + rnd.nextFloat() * .3f);
	}
	/** Una bala da en ese bloque. Devuelve true si lo atraviesa. */
	public boolean hit(BlockPos p, ServerPlayer by) {
		if (calm) return false;
		BlockState s = level.getBlockState(p);
		if (s.is(Armas.DRUM)) { light(p, by, 9); return false; }
		if (s.getBlock() instanceof DoorBlock) { BlockPos b = foot(p, s); if (dents.merge(b, 1, Integer::sum) >= 9) smash(b); return false; }
		if (!glass(s) || p.getY() < Field.Y) return false;
		shatter(p); return true;
	}
	private void light(BlockPos p, ServerPlayer by, int ticks) {
		if (fuses.stream().anyMatch(f -> f.at.equals(p))) return;
		fuses.add(new Fuse(p.immutable(), now() + ticks, by)); level.playSound(null, p, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.5f, 1.6f);
	}
	/** Una explosión rompe cristales y puertas, y prende otros barriles. */
	public void blast(Vec3 at, double radius, ServerPlayer by) {
		if (calm) return;
		int r = (int) Math.ceil(Math.min(7, radius)); BlockPos c = BlockPos.containing(at); int n = 0;
		for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
			double d = Vec3.atCenterOf(p).distanceTo(at); if (d > r) continue;
			BlockState s = level.getBlockState(p); if (s.isAir()) continue;
			if (s.is(Armas.DRUM)) light(p, by, 5 + rnd.nextInt(6));
			else if (s.getBlock() instanceof DoorBlock && d < r * .7) smash(foot(p, s));
			else if (glass(s) && p.getY() >= Field.Y && n++ < 40) shatter(p.immutable());
		}
	}

	// ---- puertas ----
	private static BlockPos foot(BlockPos p, BlockState s) { return s.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? p.below() : p.immutable(); }
	private void smash(BlockPos b) {
		BlockState s = level.getBlockState(b); if (!(s.getBlock() instanceof DoorBlock)) return;
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), b.getX() + .5, b.getY() + 1, b.getZ() + .5, 40, .3, .6, .3, .05); level.playSound(null, b, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, .7f, 1.2f);
		if (s.getValue(DoorBlock.OPEN)) { level.setBlock(b, s.setValue(DoorBlock.OPEN, false), 2); level.setBlock(b.above(), level.getBlockState(b.above()).setValue(DoorBlock.OPEN, false), 2); }
		change(b.above(), Blocks.AIR.defaultBlockState()); change(b, Blocks.AIR.defaultBlockState()); opened.remove(b); dents.remove(b);
	}
	private void swing(BlockPos b, boolean open) {
		boolean any = false;
		for (BlockPos q : new BlockPos[] {b, b.north(), b.south(), b.east(), b.west()}) { // las dos hojas a la vez
			BlockState s = level.getBlockState(q); if (!(s.getBlock() instanceof DoorBlock) || s.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER || s.getValue(DoorBlock.OPEN) == open) continue;
			level.setBlock(q, s.setValue(DoorBlock.OPEN, open), 2); level.setBlock(q.above(), level.getBlockState(q.above()).setValue(DoorBlock.OPEN, open), 2); any = true;
			if (open) opened.put(q.immutable(), now() + 160); else opened.remove(q);
		}
		if (any) level.playSound(null, b, open ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 1, .9f);
	}
	/** La puerta que tiene delante, o null. */
	private BlockPos ahead(ServerPlayer p) {
		Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize(); BlockPos best = null; double far = 2.6;
		for (BlockPos q : field.doors) { Vec3 v = Vec3.atBottomCenterOf(q).subtract(p.position()); double d = v.multiply(1, 0, 1).length(); if (Math.abs(v.y) < 1.5 && d < far && (d < .9 || look.dot(v.multiply(1, 0, 1).normalize()) > .3) && level.getBlockState(q).getBlock() instanceof DoorBlock) { far = d; best = q; } }
		return best;
	}
	public void use(ServerPlayer p) { BlockPos b = ahead(p); if (b != null) swing(b, !level.getBlockState(b).getValue(DoorBlock.OPEN)); }

	void tick() {
		int t = now();
		for (Fuse f : List.copyOf(fuses)) {
			if (t % 2 == 0) level.sendParticles(ParticleTypes.FLAME, f.at.getX() + .5, f.at.getY() + 1.05, f.at.getZ() + .5, 4, .15, .1, .15, .02);
			if (t < f.when) continue;
			fuses.remove(f); if (!level.getBlockState(f.at).is(Armas.DRUM)) continue;
			change(f.at, Blocks.AIR.defaultBlockState()); Vec3 at = Vec3.atCenterOf(f.at);
			level.sendParticles(ParticleTypes.FLAME, at.x, at.y + .5, at.z, 60, 1.2, .8, 1.2, .08); Grenades.blast(level, at, 5.5, 24, f.by, "granada");
		}
		if (t % 3 == 0 && !field.doors.isEmpty()) {
			for (ServerPlayer b : Bots.all()) if (b.isAlive() && !b.isSpectator()) for (BlockPos q : field.doors) if (Math.abs(q.getY() - b.getY()) < 1.5 && Math.hypot(q.getX() + .5 - b.getX(), q.getZ() + .5 - b.getZ()) < 1.9) { BlockState s = level.getBlockState(q); if (s.getBlock() instanceof DoorBlock && !s.getValue(DoorBlock.OPEN)) swing(q, true); }
			for (var e : List.copyOf(opened.entrySet())) if (t > e.getValue()) { if (busy(e.getKey(), 2)) opened.put(e.getKey(), t + 40); else swing(e.getKey(), false); }
		}
		// Pasado un rato, y sin nadie cerca, todo vuelve a su sitio
		if (t % 20 == 0) for (var e : List.copyOf(changed.entrySet())) if (t > e.getValue().at && !busy(e.getKey(), 9)) { changed.remove(e.getKey()); level.setBlock(e.getKey(), e.getValue().state, 2); }
	}
	private boolean busy(BlockPos p, double r) { return level.players().stream().anyMatch(o -> !o.isSpectator() && o.position().distanceTo(Vec3.atBottomCenterOf(p)) < r); }

	/** Deja el mapa como estaba. */
	void close() {
		fuses.clear(); changed.forEach((p, w) -> level.setBlock(p, w.state, 2)); changed.clear();
		for (BlockPos b : List.copyOf(opened.keySet())) swing(b, false);
		drums.forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), 2)); drums.clear(); Nav.forget();
	}
}
