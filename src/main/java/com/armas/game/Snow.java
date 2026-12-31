package com.armas.game;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Base nevada: observatorio entre montañas, cabañas, trincheras, pinar y lagos helados. */
final class Snow extends Field {
	private static final int X = 52, Z = 60, OUT = 18;
	Snow(ServerLevel level, RandomSource rnd) { super(level, rnd, "nieve", X, Z, Y + 40); }

	@Override protected void draw() {
		for (int x = -X - OUT; x <= X + OUT; x++) for (int z = -Z - OUT; z <= Z + OUT; z++) {
			int d = Math.max(Math.abs(x) - X, Math.abs(z) - Z) + 1;
			int h = d <= 0 ? 0 : (int) (2 + d * (1.05 + .5 * Math.sin(x * .16) * Math.cos(z * .13)) + rnd.nextInt(2));
			set(x, -5, z, Blocks.BEDROCK); fill(x, -4, z, x, -2, z, Blocks.STONE);
			set(x, -1, z, Blocks.SNOW_BLOCK);
			if (h > 0) { fill(x, 0, z, x, h - 1, z, rnd.nextInt(6) == 0 ? Blocks.ANDESITE : Blocks.STONE); set(x, h, z, h < 6 && rnd.nextInt(3) == 0 ? Blocks.STONE : Blocks.SNOW_BLOCK); }
			if (d == 1) fill(x, h + 1, z, x, 34, z, Blocks.BARRIER);
		}
		for (boolean e : new boolean[] {false, true}) { east = e; half(); }
		// Observatorio con cúpula en la azotea
		east = false;
		building(-8, 0, -8, 17, 17, 2, Blocks.STONE_BRICKS, Blocks.POLISHED_ANDESITE, Blocks.SMOOTH_STONE);
		for (int x = -4; x <= 5; x++) for (int y = 0; y <= 5; y++) for (int z = -4; z <= 5; z++) { double r = Math.sqrt((x - .5) * (x - .5) + y * y + (z - .5) * (z - .5)); if (r <= 5.2 && r > 4.1 && !(y < 3 && (x == 0 || x == 1)) && !(y < 3 && (z == 0 || z == 1))) set(x, 8 + y, z, color(DyeColor.WHITE)); }
		fill(0, 8, 0, 1, 9, 1, color(DyeColor.GRAY)); fill(0, 10, 0, 1, 10, 3, color(DyeColor.LIGHT_BLUE));
		nature();
	}

	private void cabin(int x, int z, int w, int d, int floors) {
		building(x, 0, z, w, d, floors, Blocks.SPRUCE_PLANKS, Blocks.STRIPPED_SPRUCE_LOG, Blocks.OAK_PLANKS);
		for (int i = 1; i < w - 1; i++) for (int k = 1; k < d - 1; k++) { int y = 4 * floors; if (level.getBlockState(at(x + i, y - 1, z + k)).isCollisionShapeFullBlock(level, at(x + i, y - 1, z + k)) && rnd.nextInt(3) > 0) set(x + i, y, z + k, Blocks.SNOW); }
		set(x + w - 2, 0, z + 1, Blocks.BARREL); set(x + w - 2, 0, z + d - 2, Blocks.CRAFTING_TABLE);
	}

	/** Trinchera de dos de fondo con rampas en los extremos. */
	private void trench(int x0, int x1, int z) {
		fill(x0, -2, z, x1, -1, z + 1, Blocks.AIR); fill(x0, -3, z - 1, x1, -3, z + 2, Blocks.COARSE_DIRT);
		fill(x0, -2, z - 1, x1, -2, z - 1, Blocks.SPRUCE_PLANKS); fill(x0, -2, z + 2, x1, -2, z + 2, Blocks.SPRUCE_PLANKS);
		ramp(x0 + 1, -2, z, 2, Direction.WEST, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS); ramp(x1 - 1, -2, z, 2, Direction.EAST, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS);
		for (int x = x0 + 3; x < x1 - 2; x += 5) { fill(x, 0, z - 1, x + 2, 0, z - 1, Blocks.SANDSTONE); fill(x + 1, 0, z + 2, x + 3, 0, z + 2, Blocks.SANDSTONE); }
		musts.add(at((x0 + x1) / 2, -2, z));
	}

	private void half() {
		// Camino de grava y lago helado
		for (int z = -Z + 1; z <= 0; z++) for (int x = -2; x <= 2; x++) if (rnd.nextInt(5) > 0) set(x + (int) (4 * Math.sin(z * .12)), -1, z, Blocks.GRAVEL);
		for (int x = -44; x <= -20; x++) for (int z = -42; z <= -24; z++) { double r = Math.pow((x + 32) / 11.0, 2) + Math.pow((z + 33) / 8.5, 2); if (r <= 1) set(x, -1, z, r > .8 ? Blocks.SNOW_BLOCK : Blocks.PACKED_ICE); }
		cabin(-44, -56, 11, 10, 2); cabin(-14, -55, 10, 9, 1); cabin(12, -57, 11, 10, 2); cabin(36, -48, 11, 9, 1); cabin(38, -20, 10, 10, 2); cabin(-47, -14, 10, 9, 1);
		trench(-26, -10, -19); trench(10, 30, -31); trench(-34, -18, -6);
		// Vehículos aparcados, leña y barriles
		car(6, -46, DyeColor.RED); car(-28, -52, DyeColor.ORANGE);
		fill(-6, 0, -36, -2, 1, -35, Blocks.OAK_LOG); fill(26, 0, -14, 30, 1, -13, Blocks.OAK_LOG); fill(20, 0, -44, 21, 1, -43, Blocks.BARREL); fill(12, 0, -20, 15, 1, -20, Blocks.SANDSTONE); fill(-16, 0, -28, -13, 1, -28, Blocks.SANDSTONE);
		// Torre de radio
		for (int y = 0; y < 20; y++) for (int x : new int[] {30, 33}) for (int z : new int[] {-8, -5}) set(x, y, z, y % 6 < 3 ? color(DyeColor.RED) : color(DyeColor.WHITE));
		fill(30, 20, -8, 33, 20, -5, Blocks.SMOOTH_STONE); set(31, 21, -7, Blocks.REDSTONE_BLOCK);
	}

	private boolean free(int x, int z, int r) {
		for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (!level.getBlockState(at(x + dx, 0, z + dz)).isAir() || !level.getBlockState(at(x + dx, -1, z + dz)).is(Blocks.SNOW_BLOCK)) return false;
		return true;
	}

	private void nature() {
		BlockState leaves = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
		for (int i = 0; i < 230; i++) {
			int x = rnd.nextInt(2 * X - 6) - X + 3, z = rnd.nextInt(2 * Z - 6) - Z + 3;
			if (!free(x, z, 2)) continue;
			if (i % 3 == 0) { // roca
				Block b = any(Blocks.STONE, Blocks.ANDESITE, Blocks.COBBLESTONE);
				fill(x, 0, z, x + 1 + rnd.nextInt(2), 1, z + 1, b); fill(x, 2, z, x + 1, 1 + rnd.nextInt(2), z, b);
				continue;
			}
			int h = 7 + rnd.nextInt(4);
			for (int y = 2; y <= h + 1; y++) { int r = y > h - 1 ? 0 : (h - y) % 3 == 0 ? 2 : 1; for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (Math.abs(dx) + Math.abs(dz) <= r + (r == 2 ? 1 : 0)) set(x + dx, y, z + dz, leaves); }
			fill(x, 0, z, x, h, z, Blocks.SPRUCE_LOG);
		}
		for (int i = 0; i < 1400; i++) { int x = rnd.nextInt(2 * X - 2) - X + 1, z = rnd.nextInt(2 * Z - 2) - Z + 1; if (free(x, z, 0)) set(x, 0, z, Blocks.SNOW); }
	}
}
