package com.armas.game;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Puerto: patio de contenedores entre dos barcos atracados a los que se sube por pasarelas. */
final class Port extends Field {
	private static final int X = 50, Z = 60, OUT = 16;
	Port(ServerLevel level, RandomSource rnd) { super(level, rnd, "puerto", X, Z, Y + 14); }

	@Override protected void draw() {
		for (int x = -X - OUT; x <= X + OUT; x++) for (int z = -Z - OUT; z <= Z + OUT; z++) {
			int a = Math.abs(x);
			boolean land = a <= 31;
			set(x, -5, z, Blocks.BEDROCK);
			if (land) { fill(x, -4, z, x, -2, z, Blocks.STONE); set(x, -1, z, a == 31 ? color(DyeColor.YELLOW) : a > 28 ? Blocks.STONE_BRICKS : a == 9 ? color(DyeColor.WHITE) : rnd.nextInt(9) == 0 ? Blocks.CONCRETE_POWDER.pick(DyeColor.GRAY) : color(DyeColor.GRAY)); }
			else { set(x, -4, z, Blocks.SAND); fill(x, -3, z, x, -1, z, Blocks.WATER); }
			boolean edge = a == X && Math.abs(z) <= Z || Math.abs(z) == Z && a <= X;
			if (edge) { fill(x, -3, z, x, -1, z, land ? Blocks.STONE : Blocks.BARRIER); fill(x, 0, z, x, 30, z, Blocks.BARRIER); if (land) fill(x, 0, z, x, 2, z, Blocks.IRON_BARS); }
		}
		for (boolean e : new boolean[] {false, true}) { east = e; ship(); yard(); }
		east = false;
		building(-6, 0, -6, 13, 13, 2, Blocks.BRICKS, Blocks.STONE_BRICKS, Blocks.SMOOTH_STONE);
	}

	private void ship() {
		// Casco con la proa afilada
		for (int z = -34; z <= 30; z++) {
			int cut = z < -26 ? (-26 - z + 1) / 2 : 0;
			fill(-46 + cut, -4, z, -36 - cut, -1, z, color(DyeColor.RED)); fill(-46 + cut, 0, z, -36 - cut, 1, z, color(DyeColor.BLACK)); fill(-46 + cut, 2, z, -36 - cut, 2, z, Blocks.SPRUCE_PLANKS);
			set(-46 + cut, 3, z, color(DyeColor.WHITE)); set(-36 - cut, 3, z, color(DyeColor.WHITE));
			if (z == -34 || z == 30) fill(-46 + cut, 3, z, -36 - cut, 3, z, color(DyeColor.WHITE));
		}
		// Bodega abierta con escalera a los dos lados
		fill(-44, 0, -18, -38, 2, 8, Blocks.AIR); fill(-44, -1, -18, -38, -1, 8, Blocks.OAK_PLANKS);
		ramp(-42, 0, 6, 3, Direction.SOUTH, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS); ramp(-42, 0, -16, 3, Direction.NORTH, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS);
		fill(-44, 0, -8, -42, 1, -6, Blocks.BARREL); fill(-40, 0, -2, -38, 0, 0, Blocks.SPRUCE_PLANKS); fill(-44, 0, 2, -43, 1, 3, color(DyeColor.ORANGE));
		// Contenedor en cubierta y puente de mando
		container(-43, 3, -28, DyeColor.CYAN, false, true);
		building(-45, 3, 14, 9, 12, 2, color(DyeColor.WHITE), color(DyeColor.LIGHT_GRAY), Blocks.OAK_PLANKS);
		fill(-42, 12, 22, -40, 16, 24, color(DyeColor.ORANGE));
		// Pasarelas al muelle
		for (int z : new int[] {-22, 10}) {
			fill(-35, -1, z, -32, -1, z + 1, Blocks.OAK_PLANKS); ramp(-33, 0, z, 3, Direction.WEST, Blocks.OAK_STAIRS, Blocks.OAK_PLANKS);
			fill(-36, 3, z, -36, 3, z + 1, Blocks.AIR);
		}
		musts.add(at(-41, 3, -20)); musts.add(at(-41, 0, 0));
		for (int z = -50; z <= 50; z += 10) set(-30, 0, z, color(DyeColor.BLACK)); // norays
	}

	private void yard() {
		DyeColor[] c = {DyeColor.RED, DyeColor.BLUE, DyeColor.GREEN, DyeColor.ORANGE, DyeColor.CYAN, DyeColor.WHITE, DyeColor.PURPLE};
		for (int x : new int[] {-27, -20, -13, 10, 17, 24}) for (int z : new int[] {-56, -45, -34, -23, -12}) {
			int n = rnd.nextInt(20);
			if (n < 2) { fill(x, 0, z + 2, x + 1, rnd.nextInt(2), z + 3, Blocks.SPRUCE_PLANKS); fill(x + 2, 0, z + 5, x + 3, 0, z + 5, Blocks.BARREL); continue; }
			container(x, 0, z, any(c), false, n % 3 != 0);
			if (n < 8) container(x, 4, z, any(c), false, n % 2 == 0);
			else if (n < 14) for (int i = 0; i < 3; i++) fill(x + 1, 0, z - 3 + i, x + 2, i, z - 3 + i, Blocks.SPRUCE_PLANKS); // cajas para subirse
		}
		// Grúa pórtico con un contenedor colgado
		Block y = color(DyeColor.YELLOW);
		for (int x : new int[] {-9, 8}) for (int z : new int[] {-40, -33}) fill(x, 0, z, x + 1, 15, z + 1, y);
		for (int z : new int[] {-40, -33}) fill(-30, 16, z, 30, 17, z + 1, y);
		fill(-9, 14, -39, -8, 14, -33, y); fill(8, 14, -39, 9, 14, -33, y);
		fill(-2, 16, -38, 2, 18, -34, color(DyeColor.GRAY)); fill(0, 11, -36, 0, 15, -36, Blocks.IRON_BARS); container(-4, 7, -38, DyeColor.ORANGE, true, false);
		// Avenida central: camión, coche y bloques
		fill(-3, 0, -31, 0, 3, -24, color(DyeColor.WHITE)); fill(-2, 1, -31, -1, 2, -25, Blocks.AIR); fill(-2, 0, -31, -1, 0, -25, Blocks.SMOOTH_STONE); fill(-3, 0, -22, 0, 2, -20, color(DyeColor.BLUE));
		car(2, -47, DyeColor.RED); fill(-7, 0, -52, -3, 1, -52, Blocks.STONE_BRICKS); fill(3, 0, -14, 7, 1, -14, Blocks.STONE_BRICKS); fill(-7, 0, -45, -6, 1, -44, Blocks.BARREL);
	}
}
