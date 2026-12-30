package com.armas.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Mapa de zombies "Complejo 9": 5x5 zonas de 21 bloques unidas por puertas que se compran. */
final class Complex {
	static final int Y = 64, N = 5, S = 21, O = -52;
	record Station(String kind, String arg, int cost, BlockPos pos) {}

	final Map<BlockPos, Station> stations = new HashMap<>();
	final Map<String, List<BlockPos>> doors = new HashMap<>();
	private static final String[][] THEME = {
		{"tumbas", "iglesia", "jardin", "invernadero", "tumbas"}, {"prision", "hospital", "plaza", "laboratorio", "central"}, {"almacen", "calle", "inicio", "calle", "almacen"},
		{"biblioteca", "comedor", "plaza", "hospital", "prision"}, {"jardin", "central", "laboratorio", "iglesia", "almacen"}};
	private static final String[][] TIER = {{"mp5k"}, {"uzi", "s1897", "mini14", "ump45"}, {"akm", "m416", "s12k", "vector", "scarl", "sks", "tommy", "bizon"}, {"beryl", "slr", "dbs", "p90", "ace32", "groza", "mk14", "aug"}, {"m249", "awm", "mg3", "dp28"}};
	private static final int[] GUN_COST = {500, 750, 1300, 2000, 3000};
	private final ServerLevel level;
	private final RandomSource rnd;
	private int ox, oz;

	Complex(ServerLevel level, RandomSource rnd) {
		this.level = level; this.rnd = rnd;
		for (int cx = 0; cx < N; cx++) for (int cz = 0; cz < N; cz++) cell(cx, cz);
		for (int i = 0; i <= N; i++) for (int j = 0; j < N * S + 1; j++) { wall(O + i * S, O + j, i); wall(O + j, O + i * S, i); }
		for (int cx = 0; cx < N; cx++) for (int cz = 0; cz < N; cz++) {
			if (cx + 1 < N) door(cx, cz, cx + 1, cz);
			if (cz + 1 < N) door(cx, cz, cx, cz + 1);
			ox = O + cx * S; oz = O + cz * S;
			set(0, 3, 4, Blocks.SEA_LANTERN); // ilumina el arma de la pared
			if (outdoor(cx, cz)) continue;
			fill(1, 6, 1, 20, 6, 20, Blocks.SMOOTH_STONE);
			for (int x = 5; x <= 16; x += 11) for (int z = 5; z <= 16; z += 11) set(x, 6, z, Blocks.SEA_LANTERN);
		}
		resetDoors();
	}

	static int dist(int cx, int cz) { return Math.abs(cx - 2) + Math.abs(cz - 2); }
	static String name(int cx, int cz) { return cx + "," + cz; }
	static String cellAt(double x, double z) { return name((int) Math.floor((x - O) / S), (int) Math.floor((z - O) / S)); }
	private static boolean outdoor(int cx, int cz) { return switch (THEME[cz][cx]) { case "tumbas", "jardin", "plaza", "calle" -> true; default -> false; }; }
	static List<Vec3> graves(String cell) {
		String[] c = cell.split(",");
		double x = O + Integer.parseInt(c[0]) * S + .5, z = O + Integer.parseInt(c[1]) * S + .5;
		return List.of(new Vec3(x + 4, Y, z + 17), new Vec3(x + 17, Y, z + 17), new Vec3(x + 17, Y, z + 8), new Vec3(x + 4, Y, z + 11));
	}

	private void set(int x, int y, int z, BlockState s) { level.setBlock(new BlockPos(ox + x, Y + y, oz + z), s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); }
	private void set(int x, int y, int z, Block b) { set(x, y, z, b.defaultBlockState()); }
	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) { for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, b); }
	private static Block color(DyeColor c) { return Blocks.CONCRETE.pick(c); }

	private void wall(int x, int z, int line) {
		boolean edge = line == 0 || line == N;
		for (int y = -1; y <= (edge ? 9 : 6); y++) level.setBlock(new BlockPos(x, Y + y, z), (y == 0 || y == 6 ? Blocks.POLISHED_ANDESITE : rnd.nextInt(7) == 0 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState(), 18);
		if (edge) for (int y = 10; y < 26; y++) level.setBlock(new BlockPos(x, Y + y, z), Blocks.BARRIER.defaultBlockState(), 18);
	}

	private void door(int ax, int az, int bx, int bz) {
		List<BlockPos> blocks = new ArrayList<>();
		String key = name(ax, az) + "|" + name(bx, bz);
		int cost = 500 + 250 * Math.max(dist(ax, az), dist(bx, bz));
		for (int w = 9; w <= 12; w++) for (int y = 0; y <= 2; y++)
			blocks.add(ax != bx ? new BlockPos(O + bx * S, Y + y, O + az * S + w) : new BlockPos(O + ax * S + w, Y + y, O + bz * S));
		doors.put(key, blocks);
		BlockPos panel = ax != bx ? new BlockPos(O + bx * S, Y + 1, O + az * S + 8) : new BlockPos(O + ax * S + 8, Y + 1, O + bz * S);
		stations.put(panel, new Station("barricada", key, 0, panel));
		level.setBlock(panel, Blocks.OAK_LOG.defaultBlockState(), 18);
		for (BlockPos p : blocks) stations.put(p, new Station("puerta", key, cost, blocks.get(4)));
	}

	void resetDoors() { doors.values().forEach(l -> l.forEach(p -> level.setBlock(p, Blocks.SPRUCE_PLANKS.defaultBlockState(), 3))); }
	void open(String key) { doors.get(key).forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), 3)); }

	/** Tablas de una puerta abierta: las dos filas de abajo; por encima se puede disparar. */
	List<BlockPos> boards(String key) { return doors.get(key).stream().filter(p -> p.getY() < Y + 2).sorted(java.util.Comparator.comparingInt(BlockPos::getY)).toList(); }

	/** Pone o quita hasta dos tablas. Devuelve cuántas ha cambiado. */
	int board(String key, boolean put, java.util.function.Predicate<BlockPos> free) {
		int n = 0;
		var list = new ArrayList<>(boards(key));
		if (!put) java.util.Collections.reverse(list);
		for (BlockPos p : list) if (n < 2 && level.getBlockState(p).isAir() == put && (!put || free.test(p))) { level.setBlock(p, (put ? Blocks.OAK_PLANKS : Blocks.AIR).defaultBlockState(), 3); n++; }
		return n;
	}

	private void cell(int cx, int cz) {
		ox = O + cx * S; oz = O + cz * S;
		String t = THEME[cz][cx];
		Block floor = switch (t) { case "tumbas", "jardin" -> Blocks.GRASS_BLOCK; case "calle" -> color(DyeColor.GRAY); case "plaza" -> Blocks.STONE_BRICKS; case "hospital", "laboratorio" -> Blocks.SMOOTH_QUARTZ;
			case "iglesia", "biblioteca" -> Blocks.SPRUCE_PLANKS; case "invernadero" -> Blocks.PODZOL; case "comedor" -> Blocks.BRICKS; default -> Blocks.SMOOTH_STONE; };
		fill(0, -2, 0, 21, -2, 21, Blocks.BEDROCK);
		fill(1, -1, 1, 20, -1, 20, floor);
		switch (t) {
			case "tumbas" -> { for (int x = 3; x <= 18; x += 3) for (int z = 4; z <= 18; z += 4) { set(x, 0, z, Blocks.MOSSY_COBBLESTONE); if (rnd.nextBoolean()) set(x, 1, z, Blocks.MOSSY_COBBLESTONE); set(x, -1, z + 1, Blocks.PODZOL); } }
			case "iglesia" -> { for (int z = 6; z <= 17; z += 3) { fill(3, 0, z, 8, 0, z, Blocks.OAK_PLANKS); fill(13, 0, z, 18, 0, z, Blocks.OAK_PLANKS); } fill(8, 0, 2, 13, 0, 3, Blocks.SMOOTH_QUARTZ); fill(10, 1, 2, 11, 4, 2, Blocks.GOLD_BLOCK); fill(9, 3, 2, 12, 3, 2, Blocks.GOLD_BLOCK); }
			case "jardin" -> { for (int i = 0; i < 9; i++) { int x = 3 + rnd.nextInt(16), z = 3 + rnd.nextInt(16); if (i < 3) fill(x, 0, z, x, 4, z, Blocks.OAK_LOG); else fill(x, 0, z, x, rnd.nextInt(2), z, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT, true).getBlock()); } }
			case "invernadero" -> { for (int x = 4; x <= 17; x += 4) fill(x, 0, 6, x, 0, 16, Blocks.MOSS_BLOCK); for (int x = 4; x <= 17; x += 4) for (int z = 6; z <= 16; z += 3) set(x, 1, z, Blocks.FERN); }
			case "prision" -> { for (int z = 4; z <= 18; z += 5) { fill(1, 0, z, 6, 4, z, Blocks.IRON_BARS); fill(15, 0, z, 20, 4, z, Blocks.IRON_BARS); } for (int z = 5; z <= 18; z += 5) { set(2, 0, z + 1, Blocks.WOOL.pick(DyeColor.GRAY)); set(19, 0, z + 1, Blocks.WOOL.pick(DyeColor.GRAY)); } }
			case "hospital" -> { for (int z = 5; z <= 17; z += 4) for (int x : new int[] {3, 16}) { fill(x, 0, z, x + 2, 0, z, Blocks.WOOL.pick(DyeColor.WHITE)); fill(x, 0, z + 1, x, 2, z + 1, Blocks.WOOL.pick(DyeColor.LIGHT_BLUE)); } fill(9, 0, 15, 12, 1, 16, color(DyeColor.WHITE)); }
			case "laboratorio" -> { fill(5, 0, 6, 9, 1, 7, color(DyeColor.LIGHT_GRAY)); fill(5, 0, 13, 9, 1, 14, color(DyeColor.LIGHT_GRAY)); for (int z = 6; z <= 15; z += 4) { set(14, 0, z, Blocks.IRON_BLOCK); fill(14, 1, z, 14, 3, z, Blocks.STAINED_GLASS.pick(DyeColor.LIME)); set(14, 4, z, Blocks.IRON_BLOCK); } }
			case "central" -> { for (int x = 5; x <= 14; x += 9) { fill(x, 0, 6, x + 2, 3, 15, color(DyeColor.GRAY)); fill(x, 2, 6, x + 2, 2, 15, color(DyeColor.YELLOW)); fill(x + 1, 4, 7, x + 1, 5, 7, Blocks.IRON_BLOCK); } }
			case "almacen" -> { for (int i = 0; i < 11; i++) { int x = 3 + rnd.nextInt(14), z = 3 + rnd.nextInt(14), h = 1 + rnd.nextInt(2); fill(x, 0, z, x + 1, h, z + 1, rnd.nextBoolean() ? Blocks.SPRUCE_PLANKS : Blocks.BARREL); } }
			case "biblioteca" -> { for (int x = 4; x <= 17; x += 4) { fill(x, 0, 5, x, 3, 9, Blocks.BOOKSHELF); fill(x, 0, 13, x, 3, 17, Blocks.BOOKSHELF); } }
			case "comedor" -> { for (int x = 4; x <= 14; x += 5) for (int z = 6; z <= 16; z += 5) { fill(x, 0, z, x + 2, 0, z + 1, Blocks.OAK_PLANKS); } fill(6, 0, 19, 15, 0, 19, Blocks.SMOOTH_QUARTZ); }
			case "calle" -> { for (int z = 2; z <= 19; z += 5) fill(10, -1, z, 11, -1, z + 2, color(DyeColor.YELLOW)); DyeColor c = cx < 2 ? DyeColor.RED : DyeColor.BLUE; fill(4, 0, 13, 6, 0, 18, color(c)); fill(4, 1, 14, 6, 1, 17, Blocks.STAINED_GLASS.pick(DyeColor.GRAY)); fill(15, 0, 9, 17, 1, 13, color(DyeColor.GREEN)); }
			case "plaza" -> { fill(8, 0, 8, 13, 0, 13, Blocks.POLISHED_ANDESITE); fill(9, 0, 9, 12, 0, 12, Blocks.WATER); fill(10, 0, 10, 11, 3, 11, Blocks.POLISHED_ANDESITE); }
			default -> { fill(5, 0, 15, 6, 0, 16, Blocks.BARREL); fill(15, 0, 15, 16, 1, 16, Blocks.SPRUCE_PLANKS); }
		}
		if (outdoor(cx, cz)) for (int x : new int[] {7, 14}) { fill(x, 0, 18, x, 3, 18, Blocks.OAK_FENCE); set(x, 4, 18, Blocks.SEA_LANTERN); fill(x, 0, 3, x, 3, 3, Blocks.OAK_FENCE); set(x, 4, 3, Blocks.SEA_LANTERN); }
		// Accesos, tumbas de aparición y puestos siempre despejados
		fill(9, 0, 1, 12, 3, 2, Blocks.AIR); fill(9, 0, 19, 12, 3, 20, Blocks.AIR); fill(1, 0, 9, 2, 3, 12, Blocks.AIR); fill(19, 0, 9, 20, 3, 12, Blocks.AIR);
		for (Vec3 g : graves(name(cx, cz))) { int x = (int) Math.floor(g.x) - ox, z = (int) Math.floor(g.z) - oz; fill(x - 1, 0, z - 1, x + 1, 3, z + 1, Blocks.AIR); fill(x, -1, z, x, -1, z, Blocks.PODZOL); }
		fill(1, 0, 2, 3, 3, 6, Blocks.AIR); fill(15, 0, 1, 20, 3, 5, Blocks.AIR);
		int d = dist(cx, cz);
		String[] tier = TIER[d];
		stations.put(new BlockPos(ox + 1, Y + 1, oz + 4), new Station("arma", tier[(cx * 3 + cz * 5) % tier.length], GUN_COST[d], new BlockPos(ox + 1, Y + 1, oz + 4)));
		stations.put(new BlockPos(ox, Y + 1, oz + 4), stations.get(new BlockPos(ox + 1, Y + 1, oz + 4)));
		switch (cx + "" + cz) {
			case "11", "33", "40" -> station("caja", 950, Blocks.CHEST);
			case "04", "42" -> station("mejora", 3000, Blocks.ENCHANTING_TABLE);
			case "21", "23", "00" -> station("accesorios", 600, Blocks.CRAFTING_TABLE);
			case "12", "32", "44" -> station("municion", 500, Blocks.BARREL);
			case "20", "14" -> station("vida", 2500, color(DyeColor.RED));
			case "02", "41" -> station("velocidad", 2000, color(DyeColor.YELLOW));
			case "34", "10" -> station("medico", 2000, color(DyeColor.LIME));
			default -> {}
		}
	}

	private void station(String kind, int cost, Block b) {
		fill(16, -1, 2, 18, -1, 4, Blocks.POLISHED_ANDESITE); set(17, -1, 3, Blocks.SEA_LANTERN); set(17, 0, 3, b);
		BlockPos p = new BlockPos(ox + 17, Y, oz + 3);
		stations.put(p, new Station(kind, "", cost, p));
	}

	boolean clear(Vec3 v) { BlockPos p = BlockPos.containing(v); return level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir(); }
	Direction gunSide() { return Direction.EAST; }
}
