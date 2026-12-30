package com.armas.game;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/** Mapa de zombies "Complejo 9": salas de tamaños y formas al azar, distintas en cada partida, unidas por puertas que se compran. */
final class Complex {
	static final int Y = 64, R = 53;
	private static final int W = 2 * R + 1, LOW = -2, H = 30;
	/** pos: donde está el puesto; side: hacia dónde mira, siempre al interior de la sala. */
	record Station(String kind, String arg, int cost, BlockPos pos, Direction side) {}
	/** Rectángulo de una sala, contando sus paredes. */
	private record Rect(int x0, int z0, int x1, int z1) {
		int w() { return x1 - x0 - 1; } int d() { return z1 - z0 - 1; }
		boolean in(int x, int z) { return x > x0 && x < x1 && z > z0 && z < z1; }
	}
	static final class Room {
		final String id; final List<Rect> rects = new ArrayList<>(); String theme; boolean out; int dist = 99, ceil;
		final List<Vec3> graves = new ArrayList<>(), keys = new ArrayList<>();
		Room(int id) { this.id = "" + id; }
		boolean in(int x, int z) { return rects.stream().anyMatch(r -> r.in(x, z)); }
		Vec3 center() { Rect r = rects.getFirst(); return new Vec3((r.x0 + r.x1) / 2 + .5, Y, (r.z0 + r.z1) / 2 + .5); }
		String label() { return NAMES.getOrDefault(theme, "Inicio"); }
	}
	/** Pared común entre dos salas: línea fija en un eje y tramo libre en el otro. */
	private record Edge(Room a, Room b, boolean alongZ, int line, int from, int to) {}

	private static final String[] OUT = {"tumbas", "jardin", "plaza", "calle", "ruinas", "contenedores"}, IN = {"iglesia", "invernadero", "prision", "hospital", "laboratorio", "central", "almacen", "biblioteca", "comedor", "oficinas"};
	private static final Map<String, String> NAMES = Map.ofEntries(Map.entry("tumbas", "Cementerio"), Map.entry("jardin", "Jardín"), Map.entry("plaza", "Plaza"), Map.entry("calle", "Calle"), Map.entry("ruinas", "Ruinas"), Map.entry("contenedores", "Muelle de carga"),
		Map.entry("iglesia", "Iglesia"), Map.entry("invernadero", "Invernadero"), Map.entry("prision", "Prisión"), Map.entry("hospital", "Hospital"), Map.entry("laboratorio", "Laboratorio"), Map.entry("central", "Central"), Map.entry("almacen", "Almacén"), Map.entry("biblioteca", "Biblioteca"), Map.entry("comedor", "Comedor"), Map.entry("oficinas", "Oficinas"));
	private static final String[][] TIER = {{"mp5k"}, {"uzi", "s1897", "mini14", "ump45"}, {"akm", "m416", "s12k", "vector", "scarl", "sks", "tommy", "bizon"}, {"beryl", "slr", "dbs", "p90", "ace32", "groza", "mk14", "aug"}, {"m249", "awm", "mg3", "dp28"}};
	private static final int[] GUN_COST = {500, 750, 1300, 2000, 3000};
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	final Map<BlockPos, Station> stations = new HashMap<>();
	final Map<String, List<BlockPos>> doors = new HashMap<>();
	final Map<String, Room> rooms = new HashMap<>();
	Room start;
	private final ServerLevel level;
	private final RandomSource rnd;
	/** Lo que hay puesto en el mundo y lo que se está dibujando: al regenerar solo se cambian las diferencias. */
	private final BlockState[] world = new BlockState[W * W * H];
	private BlockState[] plan;

	Complex(ServerLevel level, RandomSource rnd) { this.level = level; this.rnd = rnd; Arrays.fill(world, AIR); }

	// ---- lienzo ----
	private static int at(int x, int y, int z) { return Math.abs(x) > R || Math.abs(z) > R || y < LOW || y >= LOW + H ? -1 : ((x + R) * W + z + R) * H + y - LOW; }
	private void set(int x, int y, int z, BlockState s) { int i = at(x, y, z); if (i >= 0) plan[i] = s; }
	private void set(int x, int y, int z, Block b) { set(x, y, z, b.defaultBlockState()); }
	private BlockState get(int x, int y, int z) { int i = at(x, y, z); return i < 0 ? Blocks.BEDROCK.defaultBlockState() : plan[i]; }
	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) { BlockState s = b.defaultBlockState(); for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) for (int y = y0; y <= y1; y++) for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) set(x, y, z, s); }
	private static Block color(DyeColor c) { return Blocks.CONCRETE.pick(c); }
	private static Block wool(DyeColor c) { return Blocks.WOOL.pick(c); }
	private int between(int a, int b) { return b <= a ? a : a + rnd.nextInt(b - a + 1); }
	private <T> T pick(List<T> l) { return l.get(rnd.nextInt(l.size())); }

	/** Cambio durante la partida: mundo y memoria a la vez. */
	private void put(BlockPos p, Block b) { int i = at(p.getX(), p.getY() - Y, p.getZ()); if (i >= 0) world[i] = b.defaultBlockState(); level.setBlock(p, b.defaultBlockState(), 3); }

	// ---- generación ----
	void generate() {
		stations.clear(); doors.clear(); rooms.clear();
		plan = new BlockState[world.length]; Arrays.fill(plan, AIR);
		List<Rect> cut = new ArrayList<>();
		split(new Rect(-R, -R, R, R), cut);
		List<Room> all = new ArrayList<>();
		for (Rect r : cut) { Room q = new Room(all.size()); q.rects.add(r); all.add(q); }
		List<Edge> links = edges(all);
		// Algunas salas se juntan de dos en dos y dejan de ser rectángulos
		Collections.shuffle(links, new java.util.Random(rnd.nextLong()));
		List<Edge> open = new ArrayList<>();
		Set<Room> used = new HashSet<>();
		for (Edge e : links) if (open.size() < 6 && e.to - e.from >= 7 && used.add(e.a)) { if (!used.add(e.b)) { used.remove(e.a); continue; } open.add(e); e.a.rects.addAll(e.b.rects); all.remove(e.b); }
		start = all.stream().min(Comparator.comparingDouble(q -> q.center().horizontalDistanceSqr())).orElseThrow();
		all.forEach(q -> rooms.put(q.id, q));

		// Puertas: primero las que hacen falta para llegar a todo, y luego atajos
		links = edges(all); Collections.shuffle(links, new java.util.Random(rnd.nextLong()));
		List<Edge> chosen = new ArrayList<>();
		Set<Room> reached = new HashSet<>(Set.of(start));
		for (boolean more = true; more; ) { more = false; for (Edge e : links) if (reached.contains(e.a) != reached.contains(e.b)) { chosen.add(e); reached.add(e.a); reached.add(e.b); more = true; } }
		for (Edge e : links) if (!chosen.contains(e) && chosen.stream().noneMatch(c -> c.a == e.a && c.b == e.b || c.a == e.b && c.b == e.a) && rnd.nextInt(100) < 45) chosen.add(e);
		start.dist = 0;
		var queue = new ArrayDeque<>(List.of(start));
		while (!queue.isEmpty()) { Room q = queue.poll(); for (Edge e : chosen) { Room o = e.a == q ? e.b : e.b == q ? e.a : null; if (o != null && o.dist > q.dist + 1) { o.dist = q.dist + 1; queue.add(o); } } }

		// Temas sin repetir hasta agotarlos
		List<String> in = new ArrayList<>(), out = new ArrayList<>();
		for (Room q : all) {
			q.out = q != start && rnd.nextInt(100) < 38;
			List<String> bag = q.out ? out : in;
			if (bag.isEmpty()) { bag.addAll(List.of(q.out ? OUT : IN)); Collections.shuffle(bag, new java.util.Random(rnd.nextLong())); }
			q.theme = q == start ? "inicio" : bag.removeLast();
			q.ceil = q.theme.equals("iglesia") || q.theme.equals("central") ? 8 : 5 + rnd.nextInt(3);
		}
		for (Room q : all) for (Rect r : q.rects) floor(q, r);
		for (boolean o : new boolean[] {true, false}) for (Room q : all) if (q.out == o) for (Rect r : q.rects) walls(q, r);
		for (Edge e : open) for (int i = e.from; i <= e.to; i++) { // quita la pared entre salas unidas
			int x = e.alongZ ? e.line : i, z = e.alongZ ? i : e.line;
			for (int y = 0; y < e.a.ceil; y++) set(x, y, z, AIR);
			set(x, -1, z, get(e.a.rects.getFirst().x0 + 2, -1, e.a.rects.getFirst().z0 + 2)); set(x, -2, z, Blocks.BEDROCK);
			for (int y = e.a.ceil; y < 10; y++) set(x, y, z, !e.a.out && y == e.a.ceil ? Blocks.SMOOTH_STONE.defaultBlockState() : AIR);
		}
		for (int i = -R; i <= R; i++) for (int[] p : new int[][] {{i, -R}, {i, R}, {-R, i}, {R, i}}) for (int y = -2; y < LOW + H; y++)
			set(p[0], y, p[1], y < 0 ? Blocks.BEDROCK : y > 9 ? Blocks.BARRIER : y == 9 || y == 4 ? Blocks.POLISHED_ANDESITE : rnd.nextInt(6) == 0 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS);
		for (Room q : all) for (Rect r : q.rects) { decorate(q, r); lights(q, r); }
		for (Edge e : chosen) door(e);
		puestos(all);
		for (Room q : all) { graves(q); verify(q); }
		commit();
	}

	private void split(Rect r, List<Rect> out) {
		int w = r.x1 - r.x0, d = r.z1 - r.z0, big = Math.max(w, d);
		if (big < 28 || big < 36 && Math.min(w, d) < 28 && rnd.nextInt(100) < 45) { out.add(r); return; }
		boolean x = w > d * 1.25 || d <= w * 1.25 && rnd.nextBoolean();
		if ((x ? w : d) < 28) x = !x;
		int c = (x ? r.x0 : r.z0) + between(13, (x ? w : d) - 13);
		split(x ? new Rect(r.x0, r.z0, c, r.z1) : new Rect(r.x0, r.z0, r.x1, c), out);
		split(x ? new Rect(c, r.z0, r.x1, r.z1) : new Rect(r.x0, c, r.x1, r.z1), out);
	}

	private static List<Edge> edges(List<Room> all) {
		List<Edge> out = new ArrayList<>();
		for (Room a : all) for (Room b : all) if (a != b) for (Rect p : a.rects) for (Rect q : b.rects) {
			int z0 = Math.max(p.z0, q.z0) + 1, z1 = Math.min(p.z1, q.z1) - 1, x0 = Math.max(p.x0, q.x0) + 1, x1 = Math.min(p.x1, q.x1) - 1;
			if (p.x1 == q.x0 && z1 - z0 >= 6) out.add(new Edge(a, b, true, p.x1, z0, z1));
			if (p.z1 == q.z0 && x1 - x0 >= 6) out.add(new Edge(a, b, false, p.z1, x0, x1));
		}
		return out;
	}

	private void floor(Room q, Rect r) {
		Block f = switch (q.theme) { case "tumbas", "jardin" -> Blocks.GRASS_BLOCK; case "calle" -> color(DyeColor.GRAY); case "plaza" -> Blocks.STONE_BRICKS; case "ruinas" -> Blocks.COARSE_DIRT; case "contenedores" -> color(DyeColor.LIGHT_GRAY); case "hospital", "laboratorio" -> Blocks.SMOOTH_QUARTZ;
			case "iglesia", "biblioteca" -> Blocks.SPRUCE_PLANKS; case "oficinas" -> wool(DyeColor.GRAY); case "invernadero" -> Blocks.PODZOL; case "comedor" -> Blocks.BRICKS; default -> Blocks.SMOOTH_STONE; };
		fill(r.x0, -2, r.z0, r.x1, -2, r.z1, Blocks.BEDROCK);
		fill(r.x0, -1, r.z0, r.x1, -1, r.z1, f);
		if (q.out) for (int i = 0; i < r.w() * r.d() / 14; i++) set(between(r.x0 + 1, r.x1 - 1), -1, between(r.z0 + 1, r.z1 - 1), q.theme.equals("calle") || q.theme.equals("contenedores") ? Blocks.GRAVEL : q.theme.equals("plaza") ? Blocks.CRACKED_STONE_BRICKS : Blocks.PODZOL);
		else fill(r.x0 + 1, q.ceil, r.z0 + 1, r.x1 - 1, q.ceil, r.z1 - 1, q.theme.equals("invernadero") ? Blocks.STAINED_GLASS.pick(DyeColor.GREEN) : Blocks.SMOOTH_STONE);
	}

	private void walls(Room q, Rect r) {
		Block[] mix = switch (q.theme) { case "hospital", "laboratorio" -> new Block[] {color(DyeColor.WHITE), color(DyeColor.WHITE), color(DyeColor.LIGHT_GRAY)}; case "oficinas", "comedor" -> new Block[] {Blocks.BRICKS}; case "central", "prision", "contenedores" -> new Block[] {Blocks.DEEPSLATE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS};
			case "ruinas", "tumbas", "jardin" -> new Block[] {Blocks.MOSSY_STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS}; default -> new Block[] {Blocks.STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS}; };
		for (int x = r.x0; x <= r.x1; x++) for (int z = r.z0; z <= r.z1; z++) {
			if (r.in(x, z)) continue;
			int h = q.out ? 5 + (Math.floorMod(x * 7 + z * 13, 5) == 0 ? 1 : 0) : q.ceil;
			for (int y = -1; y <= h; y++) set(x, y, z, y == 0 && !q.out ? Blocks.POLISHED_ANDESITE : mix[rnd.nextInt(mix.length)]);
			if (Math.floorMod(x + z, 6) == 3 && rnd.nextInt(3) == 0) { set(x, 2, z, Blocks.IRON_BARS); set(x, 3, z, Blocks.IRON_BARS); } // ventanucos
		}
	}

	private void lights(Room q, Rect r) {
		if (!q.out) { for (int x = r.x0 + 4; x < r.x1 - 1; x += 7) for (int z = r.z0 + 4; z < r.z1 - 1; z += 7) if (rnd.nextInt(6) > 0) set(x, q.ceil, z, Blocks.SEA_LANTERN); return; }
		for (int x = r.x0 + 4; x < r.x1 - 1; x += 9) for (int z = r.z0 + 4; z < r.z1 - 1; z += 9) { int a = x + between(-1, 1), b = z + between(-1, 1); fill(a, 0, b, a, 3, b, Blocks.DARK_OAK_FENCE); set(a, 4, b, Blocks.SEA_LANTERN); }
	}

	/** Muebles en coordenadas de sala: u a lo largo y v a lo ancho, para que cada tema valga en cualquier tamaño y orientación. */
	private void decorate(Room q, Rect r) {
		boolean x = r.w() >= r.d();
		int L = Math.max(r.w(), r.d()), A = Math.min(r.w(), r.d());
		interface Box { void put(int u0, int y0, int v0, int u1, int y1, int v1, Block b); }
		Box f = (u0, y0, v0, u1, y1, v1, b) -> { for (int u = Math.max(0, u0); u <= Math.min(L - 1, u1); u++) for (int v = Math.max(0, v0); v <= Math.min(A - 1, v1); v++) for (int y = y0; y <= y1; y++) set(r.x0 + 1 + (x ? u : v), y, r.z0 + 1 + (x ? v : u), b); };
		int mid = A / 2;
		switch (q.theme) {
			case "tumbas" -> { for (int u = 2; u < L - 1; u += 3) for (int v = 2; v < A - 1; v += 4) if (rnd.nextInt(4) > 0) { int a = u + rnd.nextInt(2); f.put(a, 0, v, a, rnd.nextInt(2), v, Blocks.MOSSY_COBBLESTONE); f.put(a, -1, v + 1, a, -1, v + 1, Blocks.PODZOL); }
				for (int i = 0; i < 3; i++) { int u = between(3, L - 4), v = between(3, A - 4); f.put(u, 0, v, u, 4, v, Blocks.DARK_OAK_LOG); f.put(u, 4, v, u + 2, 4, v, Blocks.DARK_OAK_LOG); } }
			case "iglesia" -> { for (int u = 5; u < L - 3; u += 3) { f.put(u, 0, 1, u, 0, mid - 2, Blocks.OAK_PLANKS); f.put(u, 0, mid + 2, u, 0, A - 2, Blocks.OAK_PLANKS); } f.put(1, 0, mid - 2, 2, 0, mid + 2, Blocks.SMOOTH_QUARTZ); f.put(1, 1, mid, 1, 5, mid, Blocks.GOLD_BLOCK); f.put(1, 4, mid - 1, 1, 4, mid + 1, Blocks.GOLD_BLOCK); f.put(3, -1, mid, L - 1, -1, mid, wool(DyeColor.RED)); }
			case "jardin" -> { BlockState leaf = Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
				for (int i = 0; i < L * A / 70; i++) { int a = r.x0 + between(3, r.w() - 2), b = r.z0 + between(3, r.d() - 2); for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int y = 4; y <= 6; y++) if (dx * dx + dz * dz + (y - 4) * (y - 4) < 6 && r.in(a + dx, b + dz)) set(a + dx, y, b + dz, leaf); fill(a, 0, b, a, 4, b, Blocks.OAK_LOG); }
				for (int i = 0; i < 4; i++) { int u = between(2, L - 7), v = between(2, A - 3), n = between(2, 5); for (int k = 0; k < n; k++) set(r.x0 + 1 + (x ? u + k : v), 0, r.z0 + 1 + (x ? v : u + k), leaf); } }
			case "plaza" -> { int c = L / 2, s = Math.min(4, A / 4); f.put(c - s, 0, mid - s, c + s, 0, mid + s, Blocks.POLISHED_ANDESITE); if (s > 1) f.put(c - s + 1, 0, mid - s + 1, c + s - 1, 0, mid + s - 1, Blocks.STAINED_GLASS.pick(DyeColor.BLUE)); f.put(c, 0, mid, c, 3, mid, Blocks.POLISHED_ANDESITE); f.put(c, 4, mid, c, 4, mid, Blocks.SEA_LANTERN);
				for (int i = 0; i < 5; i++) { int u = between(2, L - 5), v = rnd.nextBoolean() ? 2 : A - 3; f.put(u, 0, v, u + 2, 0, v, Blocks.SPRUCE_PLANKS); } }
			case "calle" -> { for (int u = 1; u < L - 2; u += 5) f.put(u, -1, mid, u + 2, -1, mid, color(DyeColor.YELLOW)); f.put(0, -1, 0, L, -1, 1, Blocks.SMOOTH_STONE); f.put(0, -1, A - 2, L, -1, A - 1, Blocks.SMOOTH_STONE);
				for (int i = 0; i < Math.max(2, L / 9); i++) { int u = between(2, L - 7), v = rnd.nextBoolean() ? 3 : Math.max(3, A - 6); Block c = color(pick(List.of(DyeColor.RED, DyeColor.BLUE, DyeColor.GREEN, DyeColor.WHITE, DyeColor.ORANGE))); f.put(u, 0, v, u + 4, 0, v + 2, c); f.put(u + 1, 1, v, u + 3, 1, v + 2, Blocks.STAINED_GLASS.pick(DyeColor.GRAY)); }
				for (int i = 0; i < 3; i++) { int u = between(2, L - 3); f.put(u, 0, mid - 1, u, 0, mid + 1, Blocks.POLISHED_ANDESITE); } }
			case "ruinas" -> { for (int i = 0; i < L * A / 45; i++) { int u = between(2, L - 6), v = between(2, A - 6), n = between(2, 5), h = rnd.nextInt(3); boolean o = rnd.nextBoolean(); for (int k = 0; k < n; k++) f.put(o ? u + k : u, 0, o ? v : v + k, o ? u + k : u, Math.max(0, h - rnd.nextInt(2)), o ? v : v + k, rnd.nextBoolean() ? Blocks.MOSSY_STONE_BRICKS : Blocks.CRACKED_STONE_BRICKS); } }
			case "contenedores" -> { for (int u = 2; u + 7 < L; u += 9 + rnd.nextInt(3)) for (int v = 2; v + 2 < A - 1; v += 5 + rnd.nextInt(2)) if (rnd.nextInt(4) > 0) { Block c = color(pick(List.of(DyeColor.RED, DyeColor.BLUE, DyeColor.ORANGE, DyeColor.CYAN, DyeColor.GREEN))); f.put(u, 0, v, u + 6, 2, v + 2, c); if (rnd.nextBoolean()) f.put(u, 0, v + 1, u + 6, 1, v + 1, Blocks.AIR); } }
			case "invernadero" -> { for (int v = 2; v < A - 1; v += 4) for (int u = 2; u < L - 2; u++) if (u % 8 != 0) { f.put(u, 0, v, u, 0, v, Blocks.MOSS_BLOCK); if (rnd.nextInt(3) == 0) f.put(u, 1, v, u, 1, v, Blocks.FERN); } }
			case "prision" -> { for (int v : A > 13 ? new int[] {0, A - 4} : new int[] {0}) { int front = v == 0 ? 3 : v; for (int u = 0; u < L; u++) if (u % 5 != 2 && u % 5 != 3) f.put(u, 0, front, u, 3, front, Blocks.IRON_BARS); for (int u = 0; u < L; u += 5) { f.put(u, 0, v, u, 3, v + 3, Blocks.IRON_BARS); f.put(u + 1, 0, v == 0 ? 0 : A - 1, u + 2, 0, v == 0 ? 0 : A - 1, wool(DyeColor.GRAY)); } } }
			case "hospital" -> { for (int v : new int[] {1, A - 4}) for (int u = 2; u < L - 2; u += 4) if (rnd.nextInt(5) > 0) { f.put(u, 0, v, u, 0, v + 2, wool(DyeColor.WHITE)); f.put(u + 1, 0, v, u + 1, 2, v, wool(DyeColor.LIGHT_BLUE)); } f.put(L / 2 - 2, 0, mid, L / 2 + 1, 1, mid, color(DyeColor.WHITE)); }
			case "laboratorio" -> { for (int u = 3; u < L - 4; u += 6) { f.put(u, 0, 3, u + 3, 0, 4, color(DyeColor.LIGHT_GRAY)); int v = A - 4; f.put(u, 0, v, u, 0, v, Blocks.IRON_BLOCK); f.put(u, 1, v, u, 3, v, Blocks.STAINED_GLASS.pick(rnd.nextInt(3) == 0 ? DyeColor.PURPLE : DyeColor.LIME)); f.put(u, 4, v, u, 4, v, Blocks.IRON_BLOCK); } }
			case "central" -> { for (int u = 3; u < L - 5; u += 8) { f.put(u, 0, mid - 2, u + 3, 3, mid + 1, color(DyeColor.GRAY)); f.put(u, 2, mid - 2, u + 3, 2, mid + 1, color(DyeColor.YELLOW)); f.put(u + 1, 4, mid - 1, u + 1, 7, mid - 1, Blocks.IRON_BLOCK); } }
			case "almacen" -> { for (int i = 0; i < L * A / 28; i++) { int u = between(1, L - 3), v = between(1, A - 3); f.put(u, 0, v, u + 1, rnd.nextInt(3), v + 1, rnd.nextBoolean() ? Blocks.SPRUCE_PLANKS : Blocks.OAK_PLANKS); } }
			case "biblioteca" -> { for (int u = 2; u < L - 1; u += 3 + rnd.nextInt(2)) { int gap = between(2, A - 4); for (int v = 1; v < A - 1; v++) if (v < gap || v > gap + 1) f.put(u, 0, v, u, 2 + rnd.nextInt(2), v, Blocks.BOOKSHELF); } }
			case "comedor" -> { for (int u = 2; u < L - 3; u += 5) for (int v = 3; v < A - 3; v += 4) if (rnd.nextInt(5) > 0) f.put(u, 0, v, u + 2, 0, v, Blocks.OAK_PLANKS); f.put(3, 0, A - 3, L - 4, 0, A - 3, Blocks.SMOOTH_QUARTZ); }
			case "oficinas" -> { for (int u = 0; u < L; u += 5) for (int v = 0; v < A; v += 5) { if (rnd.nextInt(3) > 0) f.put(u, 0, v, u, 1, v + 3, color(DyeColor.LIGHT_BLUE)); if (rnd.nextInt(3) > 0) f.put(u, 0, v, u + 3, 1, v, color(DyeColor.LIGHT_BLUE)); if (rnd.nextBoolean()) f.put(u + 2, 0, v + 2, u + 3, 0, v + 2, Blocks.BIRCH_PLANKS); } }
			default -> { for (int i = 0; i < 4; i++) { int u = between(1, L - 3), v = between(1, A - 3); f.put(u, 0, v, u + 1, rnd.nextInt(2), v + 1, rnd.nextBoolean() ? Blocks.BARREL : Blocks.SPRUCE_PLANKS); } }
		}
		// Las naves grandes llevan columnas o un tabique con pasos anchos
		if (!q.out && q != start && L > 19) {
			int c = L / 2 + between(-2, 2);
			if (rnd.nextBoolean() && A > 11) for (int v = 0; v < A; v++) { if (v % 8 < 4) f.put(c, 0, v, c, q.ceil - 1, v, Blocks.STONE_BRICKS); }
			else for (int u = 5; u < L - 3; u += 6) for (int v : new int[] {mid - 3, mid + 3}) f.put(u, 0, v, u, q.ceil - 1, v, Blocks.POLISHED_ANDESITE);
		}
	}

	private void clear(int x0, int z0, int x1, int z1, Room only) { for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (only == null || only.in(x, z)) for (int y = 0; y < 4; y++) set(x, y, z, AIR); }

	private void door(Edge e) {
		int c = between(e.from + 2, e.to - 3);
		List<BlockPos> blocks = new ArrayList<>();
		for (int i = c; i <= c + 2; i++) for (int y = 0; y <= 2; y++) blocks.add(e.alongZ ? new BlockPos(e.line, Y + y, i) : new BlockPos(i, Y + y, e.line));
		for (Room q : List.of(e.a, e.b)) {
			if (e.alongZ) clear(e.line - 3, c - 1, e.line + 3, c + 3, q); else clear(c - 1, e.line - 3, c + 3, e.line + 3, q);
			int s = q == e.a ? -1 : 1;
			q.keys.add(e.alongZ ? new Vec3(e.line + s + .5, Y, c + 1.5) : new Vec3(c + 1.5, Y, e.line + s + .5));
		}
		String key = e.a.id + "|" + e.b.id;
		doors.put(key, blocks);
		for (BlockPos p : blocks) { set(p.getX(), p.getY() - Y, p.getZ(), Blocks.SPRUCE_PLANKS); stations.put(p, new Station("puerta", key, Math.min(2000, 500 + 250 * Math.max(e.a.dist, e.b.dist)), blocks.get(4), Direction.UP)); }
		for (int y = 0; y <= 3; y++) for (int i = c - 1; i <= c + 3; i++) if (y == 3 || i < c || i > c + 2) set(e.alongZ ? e.line : i, y, e.alongZ ? i : e.line, Blocks.STRIPPED_DARK_OAK_LOG);
		BlockPos panel = e.alongZ ? new BlockPos(e.line, Y + 1, c - 1) : new BlockPos(c - 1, Y + 1, e.line);
		stations.put(panel, new Station("barricada", key, 0, panel, Direction.UP));
		set(panel.getX(), 1, panel.getZ(), Blocks.OAK_LOG);
	}

	/** Sitio libre junto a una pared, lejos de puertas y de otros puestos. */
	private Station place(Room q, String kind, String arg, int cost) {
		for (int i = 0; i < 300; i++) {
			Rect r = pick(q.rects);
			Direction side = pick(List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST));
			int x = side == Direction.EAST ? r.x0 + 1 : side == Direction.WEST ? r.x1 - 1 : between(r.x0 + 3, r.x1 - 3), z = side == Direction.SOUTH ? r.z0 + 1 : side == Direction.NORTH ? r.z1 - 1 : between(r.z0 + 3, r.z1 - 3);
			if (get(x - side.getStepX(), 1, z - side.getStepZ()).isAir() || get(x - side.getStepX(), 1, z - side.getStepZ()).is(Blocks.IRON_BARS)) continue;
			Vec3 v = new Vec3(x + .5, Y, z + .5);
			if (q.keys.stream().anyMatch(k -> k.distanceTo(v) < 5)) continue;
			clear(x - 2, z - 2, x + 2, z + 2, q);
			BlockPos p = new BlockPos(x, Y + (kind.equals("arma") ? 1 : 0), z);
			Station s = new Station(kind, arg, cost, p, side);
			stations.put(p, s);
			if (kind.equals("arma")) { stations.put(p.relative(side.getOpposite()), s); set(x - side.getStepX(), 3, z - side.getStepZ(), Blocks.SEA_LANTERN); }
			else set(x - side.getStepX(), 2, z - side.getStepZ(), Blocks.SEA_LANTERN);
			q.keys.add(v.add(side.getStepX(), 0, side.getStepZ()));
			return s;
		}
		return null;
	}

	private void puestos(List<Room> all) {
		Vec3 c = start.center();
		clear((int) c.x - 3, (int) Math.floor(c.z) - 3, (int) c.x + 3, (int) Math.floor(c.z) + 3, start);
		start.keys.add(c);
		for (Room q : all) { int t = Math.min(4, q.dist); place(q, "arma", TIER[t][rnd.nextInt(TIER[t].length)], GUN_COST[t]); }
		List<Room> free = new ArrayList<>(all); free.remove(start);
		Collections.shuffle(free, new java.util.Random(rnd.nextLong()));
		free.sort(Comparator.comparingInt(q -> -q.dist)); // las mejoras, en lo más hondo
		int[] far = {0, 1};
		for (int i : far) if (i < free.size()) block(free.get(i), "mejora", 3000, Blocks.ENCHANTING_TABLE);
		List<Room> rest = new ArrayList<>(free.subList(Math.min(2, free.size()), free.size()));
		Collections.shuffle(rest, new java.util.Random(rnd.nextLong()));
		if (free.size() > 2) block(free.get(2), "energia", 0, Blocks.REDSTONE_BLOCK);
		for (int i = 0; i < 3; i++) block(rest.get((rest.size() - 1 - i * 2 + rest.size()) % rest.size()), "pieza", 0, Blocks.IRON_BLOCK);
		block(start, "radio", 0, Blocks.JUKEBOX);
		String[] kinds = {"caja", "municion", "accesorios", "vida", "velocidad", "medico", "caja", "municion", "accesorios", "vida", "municion", "caja", "velocidad", "medico"};
		for (int i = 0; i < kinds.length && !rest.isEmpty(); i++) {
			Room q = rest.get(i % rest.size());
			switch (kinds[i]) { case "caja" -> block(q, "caja", 950, Blocks.CHEST); case "municion" -> block(q, "municion", 500, Blocks.BARREL); case "accesorios" -> block(q, "accesorios", 600, Blocks.CRAFTING_TABLE);
				case "vida" -> block(q, "vida", 2500, color(DyeColor.RED)); case "velocidad" -> block(q, "velocidad", 2000, color(DyeColor.YELLOW)); default -> block(q, "medico", 2000, color(DyeColor.LIME)); }
		}
	}
	private void block(Room q, String kind, int cost, Block b) { Station s = place(q, kind, "", cost); if (s != null) set(s.pos.getX(), 0, s.pos.getZ(), b); }

	/** Puntos por los que salen los zombies. */
	private void graves(Room q) {
		int want = Math.max(4, q.rects.stream().mapToInt(r -> r.w() * r.d()).sum() / 70);
		for (int i = 0; i < 400 && q.graves.size() < want; i++) {
			Rect r = pick(q.rects);
			int x = between(r.x0 + 2, r.x1 - 2), z = between(r.z0 + 2, r.z1 - 2);
			Vec3 v = new Vec3(x + .5, Y, z + .5);
			int apart = i < 250 ? 5 : 3;
			if (q.graves.stream().anyMatch(g -> g.distanceTo(v) < apart) || q.keys.stream().anyMatch(k -> k.distanceTo(v) < 3.2)) continue;
			clear(x - 1, z - 1, x + 1, z + 1, q);
			set(x, -1, z, q.out ? Blocks.PODZOL : Blocks.COARSE_DIRT);
			q.graves.add(v);
		}
	}

	/** Comprueba que dentro de la sala se llega andando a todo; si algún mueble lo impide, fuera muebles. */
	private void verify(Room q) {
		Set<Long> seen = new HashSet<>();
		var todo = new ArrayDeque<int[]>();
		List<Vec3> goals = new ArrayList<>(q.keys); goals.addAll(q.graves);
		todo.add(new int[] {(int) Math.floor(goals.getFirst().x), (int) Math.floor(goals.getFirst().z)});
		while (!todo.isEmpty()) {
			int[] p = todo.poll();
			if (!q.in(p[0], p[1]) && !shared(q, p[0], p[1]) || !get(p[0], 0, p[1]).isAir() || !get(p[0], 1, p[1]).isAir() || !seen.add(BlockPos.asLong(p[0], 0, p[1]))) continue;
			for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) todo.add(new int[] {p[0] + o[0], p[1] + o[1]});
		}
		if (goals.stream().allMatch(g -> seen.contains(BlockPos.asLong((int) Math.floor(g.x), 0, (int) Math.floor(g.z))))) return;
		for (Rect r : q.rects) for (int x = r.x0 + 1; x < r.x1; x++) for (int z = r.z0 + 1; z < r.z1; z++) if (!stations.containsKey(new BlockPos(x, Y, z))) for (int y = 0; y < (q.out ? 8 : q.ceil); y++) set(x, y, z, AIR);
		lights(q, q.rects.getFirst());
		for (Vec3 g : goals) { int x = (int) Math.floor(g.x), z = (int) Math.floor(g.z); for (int y = 0; y < 3; y++) set(x, y, z, AIR); }
	}
	private static boolean shared(Room q, int x, int z) { return q.rects.size() > 1 && q.rects.stream().filter(r -> x >= r.x0 && x <= r.x1 && z >= r.z0 && z <= r.z1).count() > 1; }

	private void commit() {
		var p = new BlockPos.MutableBlockPos();
		for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) for (int y = LOW; y < LOW + H; y++) {
			int i = at(x, y, z);
			if (plan[i] == world[i]) continue;
			world[i] = plan[i];
			level.setBlock(p.set(x, Y + y, z), plan[i], Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		// Rejas y vallas se conectan cuando ya está todo puesto
		for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) for (int y = 0; y < 5; y++) {
			BlockState s = plan[at(x, y, z)];
			if (s.is(Blocks.IRON_BARS) || s.is(Blocks.DARK_OAK_FENCE)) level.setBlock(p.set(x, Y + y, z), Block.updateFromNeighbourShapes(s, level, p), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		plan = null;
	}

	// ---- durante la partida ----
	List<Vec3> graves(String room) { return rooms.get(room).graves; }
	/** Pieza recogida: desaparece del mapa. */
	void take(Station s) { stations.remove(s.pos); put(s.pos, Blocks.AIR); }
	void open(String key) { doors.get(key).forEach(p -> put(p, Blocks.AIR)); }

	/** Tablas de una puerta abierta: las dos filas de abajo; por encima se puede disparar. */
	List<BlockPos> boards(String key) { return doors.get(key).stream().filter(p -> p.getY() < Y + 2).sorted(Comparator.comparingInt(BlockPos::getY)).toList(); }

	/** Pone o quita hasta dos tablas. Devuelve cuántas ha cambiado. */
	int board(String key, boolean put, Predicate<BlockPos> free) {
		int n = 0;
		var list = new ArrayList<>(boards(key));
		if (!put) Collections.reverse(list);
		for (BlockPos p : list) if (n < 2 && level.getBlockState(p).isAir() == put && (!put || free.test(p))) { put(p, put ? Blocks.OAK_PLANKS : Blocks.AIR); n++; }
		return n;
	}
}
