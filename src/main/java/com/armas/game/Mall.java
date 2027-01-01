package com.armas.game;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Centro comercial: dos plantas de tiendas alrededor de un patio con techo de cristal. */
final class Mall extends Field {
	private static final int X = 44, Z = 54, ROOF = 12;
	Mall(ServerLevel level, RandomSource rnd) { super(level, rnd, "centro", X, Z, Y + 11); }

	@Override protected void draw() {
		for (int x = -X; x <= X; x++) for (int z = -Z; z <= Z; z++) {
			int a = Math.abs(x), b = Math.abs(z); boolean open = a <= 9 && b <= 34;
			set(x, -3, z, Blocks.BEDROCK); set(x, -2, z, Blocks.STONE);
			set(x, -1, z, a > 18 ? Blocks.SPRUCE_PLANKS : (a == 9 || a == 18) ? Blocks.POLISHED_BLACKSTONE : Math.floorMod(x + z, 4) == 0 ? Blocks.POLISHED_DIORITE : Blocks.SMOOTH_QUARTZ);
			if (!open) set(x, 5, z, a > 18 ? Blocks.SPRUCE_PLANKS : Blocks.SMOOTH_QUARTZ);
			if (a == X || b == Z) { fill(x, 0, z, x, ROOF, z, color(DyeColor.WHITE)); set(x, 5, z, color(DyeColor.ORANGE)); set(x, ROOF, z, color(DyeColor.ORANGE)); }
			set(x, ROOF, z, a <= 16 && b <= 40 && Math.floorMod(z, 6) != 0 ? Blocks.GLASS : color(DyeColor.LIGHT_GRAY)); set(x, ROOF + 1, z, Blocks.BARRIER);
			if (a == 14 && Math.floorMod(z, 8) == 0 && b < 40) { set(x, 5, z, Blocks.SEA_LANTERN); }
		}
		for (boolean e : new boolean[] {false, true}) { east = e; half(); }
		east = false;
		fill(-9, 5, -2, 9, 5, 2, Blocks.SMOOTH_QUARTZ); fill(-9, 6, -2, 9, 6, -2, Blocks.GLASS_PANE); fill(-9, 6, 2, 9, 6, 2, Blocks.GLASS_PANE); // puente
		fill(-3, 0, -1, 3, 1, 1, color(DyeColor.ORANGE)); fill(-2, 2, 0, 2, 2, 0, Blocks.BOOKSHELF); // punto de información
		musts.add(at(0, 6, 0));
	}

	private void half() {
		// Barandilla de cristal y escaleras mecánicas
		fill(-10, 6, -34, -10, 6, -3, Blocks.GLASS_PANE); fill(10, 6, -34, 10, 6, -3, Blocks.GLASS_PANE); fill(-10, 6, -35, 10, 6, -35, Blocks.GLASS_PANE);
		for (int x : new int[] {-5, 4}) { ramp(x, 0, -29, 6, Direction.NORTH, Blocks.POLISHED_ANDESITE_STAIRS, Blocks.POLISHED_ANDESITE); fill(x, 6, -35, x + 1, 6, -35, Blocks.AIR); }
		ramp(13, 0, -16, 6, Direction.SOUTH, Blocks.POLISHED_ANDESITE_STAIRS, Blocks.POLISHED_ANDESITE);
		musts.add(at(0, 6, -39)); musts.add(at(-14, 6, -20));
		// Fuente, jardineras y quioscos del patio
		fill(-3, 0, -17, 3, 0, -11, Blocks.SMOOTH_QUARTZ); fill(-2, 0, -16, 2, 0, -12, Blocks.WATER); fill(0, 0, -14, 0, 2, -14, Blocks.SMOOTH_QUARTZ); set(0, 3, -14, Blocks.SEA_LANTERN);
		for (int[] p : new int[][] {{-8, -24}, {7, -22}, {-7, -7}, {6, -8}}) { fill(p[0], 0, p[1], p[0] + 1, 0, p[1] + 2, Blocks.SPRUCE_PLANKS); fill(p[0], 1, p[1], p[0] + 1, 1, p[1] + 2, Blocks.MOSS_BLOCK); }
		DyeColor[] c = {DyeColor.RED, DyeColor.CYAN, DyeColor.LIME, DyeColor.PINK, DyeColor.BLUE, DyeColor.YELLOW, DyeColor.PURPLE};
		// Tiendas a los dos lados, en las dos plantas
		for (int y : new int[] {0, 6}) for (int s : new int[] {-1, 1}) for (int i = 0; i < 3; i++) {
			int z = -42 + i * 14, f = 19 * s; DyeColor k = c[rnd.nextInt(c.length)];
			box(s, 19, 43, y, z, z, color(DyeColor.WHITE), 5); box(s, 38, 40, y, z, z, Blocks.AIR, 3);
			fill(f, y, z, f, y + 4, z + 13, color(DyeColor.WHITE)); fill(f, y, z + 2, f, y + 2, z + 12, Blocks.GLASS_PANE); fill(f, y, z + 6, f, y + 2, z + 8, Blocks.AIR); fill(f, y + 3, z + 1, f, y + 3, z + 13, color(k));
			if (i == 1 && y == 0) { door(f, y, z + 6, s < 0 ? Direction.EAST : Direction.WEST, true); fill(f, y + 2, z + 6, f, y + 2, z + 8, color(k)); set(f, y, z + 8, color(k)); set(f, y + 1, z + 8, color(k)); }
			int kind = rnd.nextInt(3);
			for (int x = 23; x <= 35; x += 4) for (int q : new int[] {3, 9}) {
				if (kind == 0) box(s, x, x, y, z + q, z + q + 2, Blocks.BOOKSHELF, 1 + rnd.nextInt(2)); // estanterías
				else if (kind == 1) { box(s, x, x + 1, y, z + q, z + q + 1, Blocks.WOOL.pick(c[rnd.nextInt(c.length)]), 1); if (rnd.nextBoolean()) box(s, x, x, y + 1, z + q, z + q, Blocks.WOOL.pick(k), 1); } // ropa
				else if (x % 8 == 3) { box(s, x, x + 1, y, z + q, z + q, Blocks.SMOOTH_QUARTZ, 1); box(s, x + 3, x + 3, y, z + q, z + q, Blocks.SPRUCE_PLANKS, 1); } // cafetería
			}
			box(s, 41, 42, y, z + 5, z + 9, Blocks.SMOOTH_QUARTZ, 1); for (int x : new int[] {24, 32, 40}) for (int q : new int[] {4, 10}) box(s, x, x, y + 5, z + q, z + q, Blocks.SEA_LANTERN, 1);
		}
		// Grandes almacenes al fondo
		for (int y : new int[] {0, 6}) {
			for (int x = -16; x <= 16; x += 8) { fill(x, y, -50, x + 2, y + 1, -49, any(Blocks.BOOKSHELF, Blocks.SPRUCE_PLANKS, Blocks.WOOL.pick(DyeColor.WHITE))); fill(x + 3, y, -45, x + 4, y, -44, any(Blocks.BARREL, Blocks.HAY_BLOCK)); set(x + 1, y + 4, -47, Blocks.SEA_LANTERN); }
			for (int s : new int[] {-1, 1}) { box(s, 24, 27, y, -50, -48, Blocks.SPRUCE_PLANKS, 1); box(s, 33, 35, y, -47, -46, Blocks.BARREL, 2); box(s, 30, 30, y + 4, -48, -48, Blocks.SEA_LANTERN, 1); }
		}
	}
	/** Caja entre |x| a y b, del lado s. */
	private void box(int s, int a, int b, int y, int z0, int z1, Block k, int h) { fill(Math.min(a * s, b * s), y, z0, Math.max(a * s, b * s), y + h - 1, z1, k); }
}
