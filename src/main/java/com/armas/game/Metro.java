package com.armas.game;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Estación de metro: dos vías hundidas con trenes parados, andenes, galerías comerciales y dos vestíbulos en alto unidos por un puente. */
final class Metro extends Field {
	private static final int X = 38, Z = 58, ROOF = 13;
	Metro(ServerLevel level, RandomSource rnd) { super(level, rnd, "metro", X, Z, Y + 12); }

	@Override protected void draw() {
		Block tile = Blocks.POLISHED_DIORITE, dark = color(DyeColor.GRAY);
		for (int x = -X; x <= X; x++) for (int z = -Z; z <= Z; z++) {
			int a = Math.abs(x); boolean track = a >= 4 && a <= 8;
			set(x, -4, z, Blocks.BEDROCK); fill(x, -3, z, x, -2, z, track ? Blocks.GRAVEL : Blocks.STONE);
			if (track) { set(x, -1, z, Blocks.AIR); if (a == 5 || a == 7) set(x, -2, z, Blocks.POLISHED_DEEPSLATE); }
			else set(x, -1, z, a == 3 || a == 9 ? color(DyeColor.YELLOW) : a > 20 ? Blocks.SMOOTH_STONE : (x + z) % 2 == 0 ? tile : Blocks.POLISHED_ANDESITE);
			if (a == X || Math.abs(z) == Z) { fill(x, -1, z, x, ROOF, z, dark); set(x, 1, z, color(DyeColor.CYAN)); set(x, 8, z, color(DyeColor.CYAN)); if (track) fill(x, -1, z, x, 3, z, color(DyeColor.BLACK)); }
			set(x, ROOF, z, Math.floorMod(x, 8) == 4 && Math.floorMod(z, 8) == 4 ? Blocks.SEA_LANTERN : color(DyeColor.LIGHT_GRAY)); set(x, ROOF + 1, z, Blocks.BARRIER);
		}
		for (boolean e : new boolean[] {false, true}) { east = e; half(); }
		east = false;
		// Puente central
		fill(-20, 6, -2, 20, 6, 2, Blocks.SMOOTH_STONE); fill(-15, 7, -2, 15, 7, -2, Blocks.GLASS_PANE); fill(-15, 7, 2, 15, 7, 2, Blocks.GLASS_PANE);
		for (int x : new int[] {-12, 0, 12}) for (int z : new int[] {-2, 2}) fill(x, 0, z, x, 5, z, color(DyeColor.CYAN));
		musts.add(at(0, 7, 0));
	}

	private void half() {
		Block slab = Blocks.SMOOTH_STONE;
		// Vestíbulo elevado con taquillas y tornos
		fill(-37, 6, -57, 37, 6, -40, slab); fill(-37, 7, -40, 37, 7, -40, Blocks.GLASS_PANE);
		for (int x = -30; x <= 30; x += 10) if (Math.abs(x) > 3) { fill(x, 0, -44, x, 5, -44, color(DyeColor.CYAN)); set(x, 5, -48, Blocks.SEA_LANTERN); }
		for (int x : new int[] {-14, 13}) { fill(x, 7, -40, x + 1, 7, -40, Blocks.AIR); ramp(x, 0, -34, 7, Direction.NORTH, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICKS); }
		for (int x = -36; x <= 36; x++) if (Math.floorMod(x, 4) == 0) fill(x, 7, -48, x, 7, -47, Blocks.IRON_BLOCK); else if (Math.floorMod(x, 8) < 4) set(x, 7, -48, Blocks.IRON_BARS); // un paso sí y otro no
		for (int x : new int[] {-28, -4, 20}) { fill(x, 7, -56, x + 8, 9, -53, color(DyeColor.WHITE)); fill(x + 1, 7, -56, x + 7, 9, -54, Blocks.AIR); fill(x + 1, 8, -53, x + 7, 8, -53, Blocks.GLASS_PANE); fill(x + 3, 7, -53, x + 4, 9, -53, Blocks.AIR); set(x + 6, 7, -55, Blocks.BOOKSHELF); }
		musts.add(at(0, 7, -50));
		// Subida del andén al puente
		ramp(17, 0, -14, 7, Direction.SOUTH, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICKS); fill(16, 6, -7, 20, 6, -3, slab); fill(16, 7, -7, 16, 7, -3, Blocks.IRON_BARS);
		// Tren parado, con puertas a los dos lados
		int x0 = 4, x1 = 8; fill(x0, -1, -32, x1, -1, -5, Blocks.SMOOTH_STONE);
		for (int z = -32; z <= -5; z++) {
			boolean end = z == -32 || z == -5, door = Math.floorMod(z, 7) < 2 && !end;
			for (int x : new int[] {x0, x1}) { if (door) continue; set(x, 0, z, color(DyeColor.WHITE)); set(x, 1, z, end ? color(DyeColor.WHITE) : Blocks.GLASS_PANE); set(x, 2, z, color(DyeColor.CYAN)); }
			if (end) { fill(x0 + 1, 0, z, x1 - 1, 2, z, color(DyeColor.WHITE)); fill(x0 + 1, 1, z, x1 - 1, 1, z, Blocks.GLASS); }
			fill(x0, 3, z, x1, 3, z, color(DyeColor.LIGHT_GRAY)); if (z % 6 == 0) set(x0 + 2, 3, z, Blocks.SEA_LANTERN);
			if (!door && !end && Math.floorMod(z, 7) == 4) { set(x0 + 1, 0, z, stair(Blocks.OAK_STAIRS, Direction.WEST)); set(x1 - 1, 0, z, stair(Blocks.OAK_STAIRS, Direction.EAST)); }
		}
		// Bancos, columnas y máquinas en los andenes
		for (int z : new int[] {-28, -20, -8}) { fill(-1, 0, z, 1, 0, z, Blocks.SPRUCE_PLANKS); fill(-1, 1, z, 1, 1, z, Blocks.SPRUCE_PLANKS); fill(-13, 0, z + 2, -12, 0, z + 4, Blocks.SPRUCE_SLAB); }
		for (int z = -36; z <= -4; z += 8) for (int x : new int[] {-10, 10}) { fill(x, 0, z, x, 3, z, color(DyeColor.CYAN)); set(x, 4, z, Blocks.SEA_LANTERN); }
		for (int z : new int[] {-25, -11}) fill(20, 0, z, 20, 1, z + 1, any(color(DyeColor.RED), color(DyeColor.BLUE)));
		// Galería: tres locales con escaparate que se comunican por detrás
		for (int s : new int[] {-1, 1}) {
			int front = 21 * s, in = 22 * s, back = 37 * s, lo = Math.min(in, back), hi = Math.max(in, back);
			fill(front, 0, -39, front, 5, -1, color(DyeColor.WHITE)); fill(lo, 4, -39, hi, 5, -1, color(DyeColor.LIGHT_GRAY));
			for (int i = 0; i < 3; i++) {
				int z = -38 + i * 13; if (i > 0) { fill(lo, 0, z - 1, hi, 3, z - 1, color(DyeColor.WHITE)); fill(Math.min(33 * s, 35 * s), 0, z - 1, Math.max(33 * s, 35 * s), 2, z - 1, Blocks.AIR); }
				fill(front, 0, z + 1, front, 2, z + 10, Blocks.GLASS_PANE); fill(front, 0, z + 4, front, 2, z + 7, Blocks.AIR); fill(front, 3, z + 1, front, 3, z + 10, any(color(DyeColor.RED), color(DyeColor.ORANGE), color(DyeColor.GREEN), color(DyeColor.BLUE)));
				for (int x : new int[] {26, 31}) { fill(Math.min(x * s, (x + 1) * s), 0, z + 2, Math.max(x * s, (x + 1) * s), rnd.nextInt(2), z + 4, any(Blocks.BARREL, Blocks.BOOKSHELF, Blocks.SPRUCE_PLANKS)); fill(Math.min(x * s, (x + 1) * s), 0, z + 8, Math.max(x * s, (x + 1) * s), 1, z + 9, any(Blocks.BOOKSHELF, Blocks.SPRUCE_PLANKS, Blocks.HAY_BLOCK)); }
				set(29 * s, 4, z + 6, Blocks.SEA_LANTERN);
			}
			fill(front, 0, -3, front, 2, -2, Blocks.AIR); fill(lo, 0, -1, hi, 3, -1, color(DyeColor.WHITE)); fill(Math.min(33 * s, 35 * s), 0, -1, Math.max(33 * s, 35 * s), 2, -1, Blocks.AIR);
		}
	}
}
