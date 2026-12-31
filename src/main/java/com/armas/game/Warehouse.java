package com.armas.game;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Almacén cerrado: pasillos de estanterías, pasarela elevada alrededor y oficina en el centro. */
final class Warehouse extends Field {
	private static final int X = 44, Z = 56, ROOF = 13;
	Warehouse(ServerLevel level, RandomSource rnd) { super(level, rnd, "almacen", X, Z, Y + 11); }

	@Override protected void draw() {
		for (int x = -X; x <= X; x++) for (int z = -Z; z <= Z; z++) {
			set(x, -2, z, Blocks.BEDROCK);
			boolean line = Math.abs(x) == 9 || Math.abs(x) == 39 || Math.abs(z) == 46;
			set(x, -1, z, line ? color(DyeColor.YELLOW) : (x + z) % 7 == 0 && rnd.nextInt(3) == 0 ? Blocks.ANDESITE : Blocks.SMOOTH_STONE);
			if (Math.abs(x) == X || Math.abs(z) == Z) for (int y = 0; y < ROOF; y++) set(x, y, z, y == 0 ? color(DyeColor.GRAY) : y == 4 ? color(DyeColor.ORANGE) : color(DyeColor.LIGHT_GRAY));
			set(x, ROOF, z, Math.floorMod(x, 6) < 3 ? Blocks.GLASS : color(DyeColor.GRAY));
			set(x, ROOF + 1, z, Blocks.BARRIER);
			if (Math.floorMod(z, 14) == 0 && Math.abs(x) < X) set(x, ROOF - 1, z, color(DyeColor.BLUE));
		}
		for (boolean e : new boolean[] {false, true}) { east = e; half(); }
		east = false; office();
	}

	private void half() {
		for (int x : new int[] {-35, -26, -17, 15, 24, 33}) rack(x);
		// Pasarela junto a las paredes, con barandilla
		Block deck = Blocks.POLISHED_ANDESITE;
		for (int s : new int[] {-1, 1}) {
			int a = s < 0 ? -43 : 40, b = s < 0 ? -40 : 43, rail = 40 * s;
			fill(a, 5, -55, b, 5, 0, deck); fill(rail, 6, -51, rail, 6, -3, Blocks.IRON_BARS);
			for (int z = -48; z < 0; z += 12) fill(rail, 0, z, rail, 4, z, color(DyeColor.BLUE));
			set(rail, 6, -9, Blocks.AIR); set(rail, 6, -8, Blocks.AIR);
			ramp(34 * s, 0, -9, 6, s < 0 ? Direction.WEST : Direction.EAST, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICKS);
			// Puente hasta el techo de la oficina
			fill(s < 0 ? -39 : 9, 5, -2, s < 0 ? -9 : 39, 5, 2, deck);
			fill(s < 0 ? -39 : 9, 6, -2, s < 0 ? -9 : 39, 6, -2, Blocks.IRON_BARS);
			musts.add(at(42 * s, 6, -30)); musts.add(at(20 * s, 6, 0));
		}
		fill(-39, 5, -55, 39, 5, -52, deck); fill(-39, 6, -52, 39, 6, -52, Blocks.IRON_BARS);
		musts.add(at(0, 6, -54));
		// Muelles de carga: remolques con la caja abierta, bajo la pasarela
		DyeColor[] c = {DyeColor.RED, DyeColor.WHITE, DyeColor.GREEN};
		for (int i = 0; i < 3; i++) { int x = -24 + i * 22; container(x, 0, -55, c[i], false, true); fill(x + 1, 0, -55, x + 2, 2, -55, color(DyeColor.BLACK)); set(x + 1, 0, -53, Blocks.BARREL); }
		// Palés y carretillas
		for (int[] p : new int[][] {{-6, -44}, {4, -36}, {-5, -27}, {5, -19}, {-6, -13}, {-11, -47}, {30, -48}}) { fill(p[0], 0, p[1], p[0] + 1, rnd.nextInt(2), p[1] + 1, any(Blocks.SPRUCE_PLANKS, Blocks.BARREL, Blocks.HAY_BLOCK)); }
		fill(-2, 0, -32, 0, 0, -30, color(DyeColor.YELLOW)); fill(-1, 1, -30, -1, 3, -30, Blocks.IRON_BARS); set(-2, 1, -32, color(DyeColor.BLACK)); set(0, 1, -32, color(DyeColor.BLACK));
	}

	/** Estantería de 3 de ancho: huecos vacíos al azar por los que se cruza y se dispara. */
	private void rack(int x) {
		for (int z = -45; z <= -13; z++) {
			if (z >= -31 && z <= -28) continue; // pasillo transversal
			int bay = Math.floorDiv(z + 1, 4);
			boolean post = Math.floorMod(z, 8) == 3 || z == -45 || z == -13 || z == -32 || z == -27;
			for (int y : new int[] {2, 5}) fill(x, y, z, x + 2, y, z, Blocks.OAK_PLANKS);
			if (post) { fill(x, 0, z, x, 7, z, color(DyeColor.BLUE)); fill(x + 2, 0, z, x + 2, 7, z, color(DyeColor.BLUE)); }
			int h = Math.floorMod(bay * 31 + x * 17 + z / 9, 5); // 0 y 1: hueco para pasar
			Block box = new Block[] {Blocks.SPRUCE_PLANKS, Blocks.BARREL, color(DyeColor.BROWN), Blocks.WOOL.pick(DyeColor.WHITE)}[Math.floorMod(bay + x, 4)];
			if (h > 1) fill(post ? x + 1 : x, 0, z, post ? x + 1 : x + 2, h == 2 ? 0 : 1, z, box);
			if (rnd.nextInt(3) > 0) fill(x + 1, 3, z, x + 1, 3 + rnd.nextInt(2), z, box);
			if (rnd.nextInt(2) == 0) fill(x + 1, 6, z, x + 1, 6 + rnd.nextInt(2), z, box);
		}
	}

	private void office() {
		Block wall = color(DyeColor.WHITE);
		fill(-8, 0, -8, 8, 4, 8, wall); fill(-7, 0, -7, 7, 4, 7, Blocks.AIR); fill(-8, 5, -8, 8, 5, 8, Blocks.POLISHED_ANDESITE);
		fill(-7, -1, -7, 7, -1, 7, Blocks.SPRUCE_PLANKS);
		for (int s : new int[] {-8, 8}) {
			fill(-1, 0, s, 1, 2, s, Blocks.AIR); fill(s, 0, -1, s, 2, 1, Blocks.AIR);
			fill(-6, 1, s, -3, 2, s, Blocks.AIR); fill(3, 1, s, 6, 2, s, Blocks.AIR); fill(s, 1, -6, s, 2, -3, Blocks.AIR); fill(s, 1, 3, s, 2, 6, Blocks.AIR);
			fill(-8, 6, s, 8, 6, s, Blocks.IRON_BARS); fill(s, 6, -8, s, 6, -3, Blocks.IRON_BARS); fill(s, 6, 3, s, 6, 8, Blocks.IRON_BARS);
		}
		fill(-2, 0, -4, 2, 3, -4, wall); fill(-2, 0, 4, 2, 3, 4, wall); // tapan la línea de tiro de puerta a puerta
		for (int x : new int[] {-6, 5}) for (int z : new int[] {-6, 5}) { fill(x, 0, z, x + 1, 0, z, Blocks.SMOOTH_QUARTZ); set(x, 1, z, Blocks.BOOKSHELF); }
		for (int x : new int[] {-4, 4}) for (int z : new int[] {-4, 4}) set(x, 5, z, Blocks.SEA_LANTERN);
		fill(-4, 6, -1, -3, 6, 1, Blocks.SPRUCE_PLANKS); fill(3, 6, -1, 4, 6, 1, Blocks.SPRUCE_PLANKS);
	}
}
