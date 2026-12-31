package com.armas.game;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Isla de 320x320 con nueve lugares, caminos y cajas de botín. Fuera solo hay mar y barrera. */
final class Island {
	static final int R = 160, SEA = 63, LOBBY = 220;
	/** tier: 0 normal, 1 bueno, 2 el mejor (con zombies). */
	record Place(String name, String kind, int x, int z, int tier) {}
	record Crate(BlockPos pos, int tier) {}

	static final List<Place> PLACES = List.of(new Place("Pueblo Norte", "pueblo", -5, -95, 0), new Place("Base militar", "base", 88, -78, 2), new Place("Granja", "granja", -92, -72, 0),
		new Place("Hospital", "hospital", -98, 12, 2), new Place("Ciudad", "ciudad", 0, 0, 1), new Place("Puerto", "puerto", 100, 18, 1), new Place("Aserradero", "aserradero", -75, 88, 0),
		new Place("Pueblo Sur", "pueblo", 15, 98, 0), new Place("Central", "central", 88, 90, 1));
	final List<Crate> crates = new ArrayList<>();
	private final Set<BlockPos> crateSet = new HashSet<>();
	private final int[][] height = new int[2 * R + 1][2 * R + 1];
	private final ServerLevel level;
	private final RandomSource rnd;

	Island(ServerLevel level, RandomSource rnd) {
		this.level = level; this.rnd = rnd;
		heights(); terrain();
		for (int i = 0; i < PLACES.size(); i++) { Place a = PLACES.get(i); if (a.kind.equals("ciudad")) continue; road(a.x, a.z, 0, 0); }
		for (Place p : PLACES) place(p);
		nature(); lobby(); refill(); parking();
	}

	int ground(int x, int z) { return height[Math.clamp(x + R, 0, 2 * R)][Math.clamp(z + R, 0, 2 * R)]; }
	void refill() { for (Crate c : crates) level.setBlock(c.pos, Blocks.BARREL.defaultBlockState(), 18); }

	// ---- vehículos ----
	record Ride(String kind, double x, double y, double z, float yaw) {}
	final List<Ride> rides = new ArrayList<>();
	private boolean clear(int x, int z) {
		int g = ground(x, z);
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (ground(x + dx, z + dz) != g || !level.getBlockState(new BlockPos(x + dx, g + 1, z + dz)).isAir() || !level.getBlockState(new BlockPos(x + dx, g + 2, z + dz)).isAir()) return false;
		for (int y = 3; y < 24; y++) if (!level.getBlockState(new BlockPos(x, g + y, z)).isAir()) return false; // ni dentro de un edificio ni bajo un árbol
		return g > SEA;
	}
	/** Sitio para arrancar: los primeros metros hacia (dx, dz) sin paredes ni cortes en el terreno. */
	private boolean ahead(int x, int z, double dx, double dz) {
		int last = ground(x, z);
		for (int i = 1; i <= 9; i++) for (int s = -1; s <= 1; s++) {
			int ax = (int) Math.round(x + dx * i - dz * s), az = (int) Math.round(z + dz * i + dx * s), g = ground(ax, az);
			if (Math.abs(g - last) > 1 || !level.getBlockState(new BlockPos(ax, g + 1, az)).isAir() || !level.getBlockState(new BlockPos(ax, g + 2, az)).isAir()) return false;
			if (s == 1) last = g;
		}
		return true;
	}
	/** Un coche a la salida de cada lugar, una moto a mitad de camino y barcas en la costa, con la proa hacia el mar. */
	private void parking() {
		for (Place p : PLACES) {
			if (p.kind.equals("ciudad")) continue;
			int n = (int) Math.hypot(p.x, p.z), from = 38;
			for (String kind : new String[] {"coche", "moto"}) for (int i = from; i < n - 32; i++) {
				double bend = Math.sin(i * Math.PI / n) * 9;
				int x = (int) (p.x - p.x * i / (double) n + bend), z = (int) (p.z - p.z * i / (double) n - bend);
				if (!clear(x, z) || !ahead(x, z, -p.x / (double) n, -p.z / (double) n)) continue;
				rides.add(new Ride(kind, x + .5, ground(x, z) + 1, z + .5, (float) Math.toDegrees(Math.atan2(p.x, -p.z)))); from = i + 12; break;
			}
		}
		for (int k = 0; k < 6; k++) for (int r = 125; r < R - 4; r++) {
			double a = k * Math.PI / 3 + .4; int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r);
			if (ground(x, z) > SEA - 3 || ground((int) (Math.cos(a) * (r + 2)), (int) (Math.sin(a) * (r + 2))) > SEA - 3 || !level.getBlockState(new BlockPos(x, SEA + 2, z)).isAir()) continue;
			rides.add(new Ride("barca", x + .5, SEA + .6, z + .5, (float) Math.toDegrees(Math.atan2(-Math.cos(a), Math.sin(a))))); break;
		}
	}

	// ---- terreno ----
	private void heights() {
		double a = rnd.nextDouble() * 6, b = rnd.nextDouble() * 6;
		for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
			double ang = Math.atan2(z, x), d = Math.hypot(x, z) / (148 + 5 * Math.sin(ang * 3 + a) + 4 * Math.sin(ang * 7 + b));
			double hill = 5 + 4 * Math.sin(x * .031 + a) * Math.cos(z * .027 + b) + 2 * Math.sin(x * .07 + z * .05);
			double h = d >= 1 ? -3 : Math.min(1, (1 - d) * 5) * (hill + 2);
			for (Place p : PLACES) { double q = Math.hypot(x - p.x, z - p.z); if (q < 46) { double w = Math.clamp((46 - q) / 18, 0, 1); h = h * (1 - w) + 5 * w; } }
			height[x + R][z + R] = SEA + (int) Math.round(h);
		}
	}

	private void put(int x, int y, int z, BlockState s) { level.setBlock(new BlockPos(x, y, z), s, 18); }
	private void put(int x, int y, int z, Block b) { put(x, y, z, b.defaultBlockState()); }
	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) { for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) put(x, y, z, b); }
	private static Block color(DyeColor c) { return Blocks.CONCRETE.pick(c); }

	private void terrain() {
		for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
			int h = ground(x, z), min = h;
			for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) min = Math.min(min, ground(x + o[0], z + o[1]));
			Block top = h <= SEA + 1 ? Blocks.SAND : h - min > 1 ? Blocks.STONE : Blocks.GRASS_BLOCK;
			for (int y = min - 1; y < h; y++) put(x, y, z, Blocks.STONE);
			put(x, h, z, top);
			for (int y = h + 1; y <= SEA; y++) put(x, y, z, Blocks.WATER);
			if (Math.abs(x) == R || Math.abs(z) == R) for (int y = SEA; y < SEA + 40; y++) put(x, y, z, Blocks.BARRIER);
		}
	}

	private void road(int x0, int z0, int x1, int z1) {
		int n = (int) Math.hypot(x1 - x0, z1 - z0);
		for (int i = 0; i <= n; i++) {
			double bend = Math.sin(i * Math.PI / n) * 9;
			int cx = (int) (x0 + (x1 - x0) * i / (double) n + bend), cz = (int) (z0 + (z1 - z0) * i / (double) n - bend);
			for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (dx * dx + dz * dz <= 5 && ground(cx + dx, cz + dz) > SEA) put(cx + dx, ground(cx + dx, cz + dz), cz + dz, rnd.nextInt(5) == 0 ? Blocks.COARSE_DIRT : Blocks.GRAVEL);
		}
	}

	private void crate(int x, int y, int z, int tier) { BlockPos p = new BlockPos(x, y, z); if (crateSet.add(p)) crates.add(new Crate(p, tier)); }

	/** Aplana una parcela y la deja lista para construir. Devuelve la altura del suelo. */
	private int lot(int x0, int z0, int x1, int z1, Block floor) {
		int g = SEA + 5;
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
			for (int y = Math.min(ground(x, z), g) - 1; y < g; y++) put(x, y, z, Blocks.STONE);
			for (int y = g + 1; y <= Math.max(g + 1, ground(x, z)); y++) put(x, y, z, Blocks.AIR);
			put(x, g, z, floor);
			height[Math.clamp(x + R, 0, 2 * R)][Math.clamp(z + R, 0, 2 * R)] = g;
		}
		return g;
	}

	/** Edificio transitable: plantas de 4 bloques, puertas en ambos lados, ventanas abiertas y escalera interior. */
	private void house(int x0, int z0, int w, int d, int floors, Block wall, Block floor, int tier) {
		int x1 = x0 + w - 1, z1 = z0 + d - 1, g = lot(x0 - 1, z0 - 1, x1 + 1, z1 + 1, Blocks.SMOOTH_STONE) + 1;
		for (int f = 0; f < floors; f++) {
			int y = g + 4 * f;
			for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
				boolean ex = x == x0 || x == x1, ez = z == z0 || z == z1;
				put(x, y + 3, z, ex || ez ? wall : floor);
				if (!ex && !ez) continue;
				int k = ex ? z - z0 : x - x0, len = ex ? d : w;
				boolean corner = ex && ez, window = !corner && k % 4 >= 2 && k < len - 2;
				for (int h = 0; h < 3; h++) put(x, y + h, z, corner ? Blocks.STRIPPED_SPRUCE_LOG : window && h == 1 ? Blocks.AIR : wall);
			}
			if (f == 0) { int m = x0 + w / 2; fill(m, y, z0, m + 1, y + 2, z0, Blocks.AIR); fill(m, y, z1, m + 1, y + 2, z1, Blocks.AIR); }
			if (f > 0) stairs(x0, y - 4, z0 + 2, f - 1);
			crate(x1 - 1, y, z1 - 1, tier);
			if (w * d > 90 || rnd.nextInt(3) == 0) crate(x1 - 1, y, z0 + 1, tier);
			put(x0 + w / 2, y + 3, z0 + d / 2, Blocks.SEA_LANTERN);
		}
		// Azotea con pretil, accesible
		stairs(x0, g + 4 * (floors - 1), z0 + 2, floors - 1);
		int top = g + 4 * floors;
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (x == x0 || x == x1 || z == z0 || z == z1) put(x, top, z, wall);
	}

	/** Primer escalón de cada tramo, para comprobar que se puede subir por todos. */
	final java.util.List<BlockPos> flights = new java.util.ArrayList<>();

	/** Tramo de dos de ancho. Los de plantas seguidas van uno al lado del otro: si se apilan, el de arriba tapa la salida del de abajo. */
	private void stairs(int x0, int y, int z, int f) {
		int x = x0 + 1 + f % 2 * 2;
		flights.add(new BlockPos(x, y, z));
		for (int i = 0; i < 4; i++) for (int dx = 0; dx < 2; dx++) {
			for (int h = y; h < y + i; h++) put(x + dx, h, z + i, Blocks.SPRUCE_PLANKS);
			if (i < 3) put(x + dx, y + 3, z + i, Blocks.AIR);
			put(x + dx, y + i, z + i, Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		}
	}

	private void container(int x, int z, DyeColor c, boolean alongX, int tier) {
		int w = alongX ? 8 : 4, d = alongX ? 4 : 8, g = lot(x, z, x + w - 1, z + d - 1, Blocks.SMOOTH_STONE) + 1;
		fill(x, g, z, x + w - 1, g + 3, z + d - 1, color(c));
		if (alongX) fill(x, g, z + 1, x + 7, g + 2, z + 2, Blocks.AIR); else fill(x + 1, g, z, x + 2, g + 2, z + 7, Blocks.AIR);
		if (tier >= 0) crate(x + (alongX ? 4 : 1), g, z + (alongX ? 1 : 4), tier);
	}

	private void place(Place p) {
		int x = p.x, z = p.z, t = p.tier, g = SEA + 6;
		DyeColor[] c = {DyeColor.WHITE, DyeColor.YELLOW, DyeColor.LIGHT_BLUE, DyeColor.ORANGE, DyeColor.PINK, DyeColor.LIME};
		switch (p.kind) {
			case "pueblo" -> { for (int i = 0; i < 6; i++) house(x - 28 + (i % 3) * 20, z - 18 + (i / 3) * 24, 10 + rnd.nextInt(3), 10, 1 + rnd.nextInt(2), color(c[i]), Blocks.OAK_PLANKS, t); }
			case "ciudad" -> { lot(x - 30, z - 30, x + 30, z + 30, color(DyeColor.GRAY)); for (int i = 0; i < 9; i++) if (i != 4) house(x - 27 + (i % 3) * 21, z - 27 + (i / 3) * 21, 13, 13, 2 + (i * 7) % 4, i % 2 == 0 ? Blocks.BRICKS : color(DyeColor.LIGHT_GRAY), Blocks.SMOOTH_STONE, t);
				fill(x - 3, g, z - 3, x + 3, g, z + 3, Blocks.POLISHED_ANDESITE); fill(x, g + 1, z, x, g + 7, z, Blocks.GOLD_BLOCK); }
			case "base" -> { lot(x - 30, z - 30, x + 30, z + 30, Blocks.SMOOTH_STONE);
				for (int i = -30; i <= 30; i++) if (Math.abs(i) > 4) { fill(x + i, g, z - 30, x + i, g + 2, z - 30, Blocks.IRON_BARS); fill(x + i, g, z + 30, x + i, g + 2, z + 30, Blocks.IRON_BARS); fill(x - 30, g, z + i, x - 30, g + 2, z + i, Blocks.IRON_BARS); fill(x + 30, g, z + i, x + 30, g + 2, z + i, Blocks.IRON_BARS); }
				house(x - 24, z - 24, 18, 14, 2, color(DyeColor.GREEN), Blocks.SMOOTH_STONE, t); house(x + 6, z - 24, 18, 14, 2, color(DyeColor.GREEN), Blocks.SMOOTH_STONE, t); house(x - 24, z + 8, 16, 16, 1, color(DyeColor.GRAY), Blocks.SMOOTH_STONE, t); house(x + 16, z + 14, 8, 9, 5, Blocks.STONE_BRICKS, Blocks.SMOOTH_STONE, t);
				for (int i = 0; i < 4; i++) container(x - 4 + (i % 2) * 7, z + 2 + (i / 2) * 11, i % 2 == 0 ? DyeColor.GREEN : DyeColor.BROWN, false, t); }
			case "hospital" -> { house(x - 16, z - 14, 32, 22, 3, color(DyeColor.WHITE), Blocks.SMOOTH_QUARTZ, t); int r = g + 12; fill(x - 2, r - 1, z - 8, x + 2, r - 1, z - 8, color(DyeColor.RED)); fill(x, r - 1, z - 10, x, r - 1, z - 6, color(DyeColor.RED));
				for (int y = 0; y < 3; y++) { int f = g + 4 * y; fill(x - 6, f, z - 6, x - 6, f + 2, z + 2, color(DyeColor.LIGHT_GRAY)); fill(x + 5, f, z - 6, x + 5, f + 2, z + 2, color(DyeColor.LIGHT_GRAY)); crate(x + 2, f, z - 5, t); crate(x - 8, f, z + 5, t); }
				house(x + 20, z + 12, 10, 10, 1, color(DyeColor.LIGHT_BLUE), Blocks.SMOOTH_STONE, t); }
			case "puerto" -> { for (int i = 0; i < 12; i++) container(x - 26 + (i % 4) * 12, z - 24 + (i / 4) * 12, new DyeColor[] {DyeColor.RED, DyeColor.BLUE, DyeColor.ORANGE, DyeColor.GREEN, DyeColor.CYAN}[i % 5], i % 3 == 0, i % 2 == 0 ? t : 0); house(x - 24, z + 14, 24, 14, 1, color(DyeColor.LIGHT_GRAY), Blocks.SMOOTH_STONE, t); house(x + 10, z + 14, 9, 9, 3, Blocks.BRICKS, Blocks.OAK_PLANKS, t);
				fill(x + 24, SEA + 2, z - 3, Math.min(R - 6, x + 52), SEA + 2, z + 3, Blocks.SPRUCE_PLANKS); }
			case "granja" -> { house(x - 22, z - 12, 14, 18, 2, color(DyeColor.RED), Blocks.OAK_PLANKS, t); house(x + 8, z - 10, 11, 10, 2, color(DyeColor.WHITE), Blocks.OAK_PLANKS, t);
				lot(x - 4, z + 10, x + 26, z + 28, Blocks.COARSE_DIRT); for (int i = 0; i < 8; i++) fill(x - 2 + i * 4, g, z + 12, x - 2 + i * 4, g, z + 26, Blocks.HAY_BLOCK); crate(x + 1, g, z + 18, t); }
			case "aserradero" -> { house(x - 18, z - 10, 20, 12, 1, Blocks.SPRUCE_PLANKS, Blocks.OAK_PLANKS, t); house(x + 10, z - 12, 10, 10, 2, Blocks.STRIPPED_OAK_LOG, Blocks.OAK_PLANKS, t); house(x - 8, z + 12, 9, 9, 1, Blocks.SPRUCE_PLANKS, Blocks.OAK_PLANKS, t);
				for (int i = 0; i < 4; i++) { int lz = z + 8 + i * 5; lot(x + 8, lz, x + 16, lz + 2, Blocks.COARSE_DIRT); fill(x + 8, g, lz, x + 16, g + 1, lz + 2, Blocks.OAK_LOG); } }
			default -> { house(x - 20, z - 16, 24, 18, 2, color(DyeColor.LIGHT_GRAY), Blocks.SMOOTH_STONE, t); for (int i = 0; i < 2; i++) { int cx = x + 14, cz = z - 10 + i * 20; lot(cx - 7, cz - 7, cx + 7, cz + 7, Blocks.SMOOTH_STONE);
				for (int y = 0; y < 16; y++) { double r = 6.5 - 2 * Math.sin(y * Math.PI / 16); for (int a = 0; a < 72; a++) put(cx + (int) Math.round(Math.cos(a * Math.PI / 36) * r), g + y, cz + (int) Math.round(Math.sin(a * Math.PI / 36) * r), color(DyeColor.WHITE)); }
				fill(cx - 7, g, cz - 1, cx - 4, g + 2, cz + 1, Blocks.AIR); crate(cx, g, cz, t); } house(x - 16, z + 10, 12, 10, 1, Blocks.BRICKS, Blocks.SMOOTH_STONE, t); }
		}
	}

	private void nature() {
		BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
		for (int i = 0; i < 520; i++) {
			int x = rnd.nextInt(2 * R - 20) - R + 10, z = rnd.nextInt(2 * R - 20) - R + 10, g = ground(x, z);
			if (!level.getBlockState(new BlockPos(x, g, z)).is(Blocks.GRASS_BLOCK) || !level.getBlockState(new BlockPos(x, g + 1, z)).isAir()) continue;
			if (PLACES.stream().anyMatch(p -> Math.abs(p.x - x) < 34 && Math.abs(p.z - z) < 34)) continue;
			if (i % 5 == 0) { fill(x, g + 1, z, x + 1, g + 1 + rnd.nextInt(2), z + 1, Blocks.MOSSY_COBBLESTONE); continue; }
			int h = 4 + rnd.nextInt(3);
			for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int y = h - 1; y <= h + 2; y++) if (dx * dx + dz * dz + (y - h) * (y - h) <= 6) put(x + dx, g + y, z + dz, leaves);
			fill(x, g + 1, z, x, g + h, z, Blocks.OAK_LOG);
		}
	}

	private void lobby() {
		fill(-9, LOBBY - 1, -9, 9, LOBBY - 1, 9, Blocks.STAINED_GLASS.pick(DyeColor.LIGHT_BLUE));
		for (int i = -9; i <= 9; i++) for (int[] e : new int[][] {{i, -9}, {i, 9}, {-9, i}, {9, i}}) fill(e[0], LOBBY, e[1], e[0], LOBBY + 4, e[1], Blocks.BARRIER);
		fill(-1, LOBBY - 1, -7, 1, LOBBY - 1, -5, Blocks.GOLD_BLOCK); put(0, LOBBY, -6, color(DyeColor.LIME));
	}
	static final BlockPos START = new BlockPos(0, LOBBY, -6);
}
