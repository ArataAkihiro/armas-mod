package com.armas;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Caminos a pie sobre el mapa real. Las casillas vecinas se recuerdan, así buscar rutas para muchos bots sale barato. */
public final class Nav {
	private static final int LIMIT = 7000;
	private final ServerLevel level;
	private final Long2ObjectOpenHashMap<long[]> near = new Long2ObjectOpenHashMap<>();
	private static Nav last;

	private Nav(ServerLevel level) { this.level = level; }
	public static Nav of(ServerLevel l) { if (last == null || last.level != l) last = new Nav(l); return last; }
	/** El mapa ha cambiado: puertas, señuelos u otro escenario. */
	public static void forget() { last = null; }

	private double solid(BlockPos p) { if (level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return 0; var s = level.getBlockState(p).getCollisionShape(level, p); return s.isEmpty() ? 0 : s.max(Direction.Axis.Y); }
	public boolean stand(BlockPos p) { double u = solid(p.below()); return u > .4 && u <= 1 && solid(p) < .2 && solid(p.above()) == 0 && level.getFluidState(p).isEmpty(); }
	/** Altura del suelo de esa casilla. */
	public double floor(BlockPos p) { return p.getY() - 1 + solid(p.below()); }

	/** Casilla donde está de pie quien ocupa ese punto, o null. */
	public BlockPos cell(Vec3 at) {
		BlockPos c = BlockPos.containing(at.x, at.y + .05, at.z);
		for (int dy : new int[] {0, 1, -1, -2, -3}) if (stand(c.above(dy))) return c.above(dy);
		for (int dy : new int[] {0, 1, -1}) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (stand(c.offset(x, dy, z))) return c.offset(x, dy, z);
		return null;
	}

	private BlockPos step(BlockPos p, Direction d) {
		BlockPos n = p.relative(d);
		if (stand(n)) return n;
		if (solid(p.above(2)) == 0 && stand(n.above())) return n.above();
		if (solid(n) >= .2 || solid(n.above()) > 0) return null;
		for (int i = 1; i < 4; i++) { BlockPos q = n.below(i); if (stand(q)) return q; if (solid(q) >= .2) return null; }
		return null;
	}
	public long[] near(long key) {
		long[] got = near.get(key);
		if (got != null) return got;
		if (near.size() > 300000) near.clear();
		BlockPos p = BlockPos.of(key); List<Long> out = new ArrayList<>(8);
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos a = step(p, d); if (a != null) out.add(a.asLong());
			// En diagonal solo si las dos esquinas están libres
			Direction e = d.getClockWise(); BlockPos q = p.relative(d).relative(e);
			if (a != null && a.getY() == p.getY() && stand(p.relative(e)) && stand(q)) out.add(q.asLong());
		}
		got = out.stream().mapToLong(v -> v).toArray(); near.put(key, got);
		return got;
	}

	private record Node(long key, float f) {}
	private static float guess(long a, int x, int y, int z) {
		int dx = Math.abs(BlockPos.getX(a) - x), dz = Math.abs(BlockPos.getZ(a) - z);
		return Math.max(dx, dz) + .41f * Math.min(dx, dz) + .5f * Math.abs(BlockPos.getY(a) - y);
	}
	/** Ruta hasta el destino, o hasta lo más cerca que se pueda llegar. Vacía si ya está allí. */
	public List<BlockPos> path(Vec3 from, Vec3 to) {
		BlockPos a = cell(from), b = cell(to);
		if (a == null) return List.of();
		if (b == null) b = BlockPos.containing(to);
		int x = b.getX(), y = b.getY(), z = b.getZ(); long goal = b.asLong(), start = a.asLong(), best = start; float close = guess(start, x, y, z);
		var open = new PriorityQueue<Node>((q, w) -> Float.compare(q.f, w.f)); var g = new Long2FloatOpenHashMap(); var came = new Long2LongOpenHashMap(); var done = new LongOpenHashSet();
		g.defaultReturnValue(Float.MAX_VALUE); g.put(start, 0); open.add(new Node(start, close));
		for (int n = 0; n < LIMIT && !open.isEmpty();) {
			long c = open.poll().key;
			if (!done.add(c)) continue;
			n++;
			if (c == goal) { best = c; break; }
			float h = guess(c, x, y, z); if (h < close) { close = h; best = c; }
			for (long q : near(c)) {
				if (done.contains(q)) continue;
				boolean diagonal = BlockPos.getX(q) != BlockPos.getX(c) && BlockPos.getZ(q) != BlockPos.getZ(c);
				float cost = g.get(c) + (diagonal ? 1.41f : 1) + .4f * Math.abs(BlockPos.getY(q) - BlockPos.getY(c));
				if (cost >= g.get(q)) continue;
				g.put(q, cost); came.put(q, c); open.add(new Node(q, cost + 1.15f * guess(q, x, y, z)));
			}
		}
		List<BlockPos> out = new ArrayList<>();
		for (long c = best; c != start; c = came.get(c)) out.add(BlockPos.of(c));
		Collections.reverse(out);
		return out;
	}

	/** Casillas a las que se llega en pocos pasos. */
	public List<BlockPos> around(Vec3 from, int steps) {
		BlockPos a = cell(from); if (a == null) return List.of();
		var seen = new LongOpenHashSet(); List<Long> edge = List.of(a.asLong()); seen.add(a.asLong()); List<BlockPos> out = new ArrayList<>();
		for (int i = 0; i < steps && !edge.isEmpty(); i++) { List<Long> more = new ArrayList<>(); for (long c : edge) for (long q : near(c)) if (seen.add(q)) { more.add(q); out.add(BlockPos.of(q)); } edge = more; }
		return out;
	}
}
