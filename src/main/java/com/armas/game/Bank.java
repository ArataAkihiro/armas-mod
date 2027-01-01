package com.armas.game;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** El banco del atraco: una avenida con túneles a los lados, el banco al norte y una manzana de edificios al sur. */
final class Bank extends Field {
	private static final int X = 70, Z = 46;
	Bank(ServerLevel level, RandomSource rnd) { super(level, rnd, "banco", X, Z, Y + 4); mirrored = false; }

	/** Los tres despachos donde puede estar la tarjeta, la puerta de la cámara, las bolsas, la furgoneta y la salida. */
	List<BlockPos> desks() { return List.of(at(-14, 6, -36), at(0, 6, -36), at(14, 6, -36)); }
	List<BlockPos> gate() { return List.of(at(-1, 0, -34), at(0, 0, -34), at(-1, 1, -34), at(0, 1, -34), at(-1, 2, -34), at(0, 2, -34)); }
	BlockPos drill() { return at(0, 0, -33); }
	BlockPos bags() { return at(0, 0, -40); }
	BlockPos lobby() { return at(0, 0, -16); }
	BlockPos van(int i) { return at(-30 - 9 * i, 0, 3); }
	BlockPos exit() { return at(63, 0, 0); }

	@Override protected void draw() {
		for (int x = -X; x <= X; x++) for (int z = -Z; z <= Z; z++) {
			int b = Math.abs(z); set(x, -3, z, Blocks.BEDROCK); set(x, -2, z, Blocks.STONE);
			set(x, -1, z, b == 0 && Math.floorMod(x, 6) < 3 ? color(DyeColor.WHITE) : b <= 6 ? color(DyeColor.GRAY) : b == 7 ? Blocks.SMOOTH_STONE : b <= 10 ? Blocks.STONE_BRICKS : rnd.nextInt(6) == 0 ? Blocks.ANDESITE : Blocks.POLISHED_ANDESITE);
			if (Math.abs(x) == X || b == Z) { fill(x, 0, z, x, 9, z, b % 9 == 0 && Math.abs(x) == X ? color(DyeColor.LIGHT_GRAY) : Blocks.BRICKS); fill(x, 10, z, x, 34, z, Blocks.BARRIER); }
		}
		// Bocas de túnel
		for (int s : new int[] {-1, 1}) { int a = Math.min(60 * s, 69 * s), b = Math.max(60 * s, 69 * s); fill(a, 0, -8, b, 7, -8, Blocks.STONE_BRICKS); fill(a, 0, 8, b, 7, 8, Blocks.STONE_BRICKS); fill(a, 6, -8, b, 7, 8, Blocks.STONE_BRICKS); for (int x = a; x <= b; x += 4) set(x, 6, 0, Blocks.SEA_LANTERN); fill(69 * s, 0, -7, 69 * s, 5, 7, color(DyeColor.BLACK)); }
		bank();
		// Manzanas de alrededor
		building(-62, 0, -26, 14, 13, 2, Blocks.BRICKS, Blocks.STONE_BRICKS, Blocks.SPRUCE_PLANKS); building(-42, 0, -28, 13, 13, 3, color(DyeColor.YELLOW), color(DyeColor.WHITE), Blocks.OAK_PLANKS);
		building(30, 0, -28, 13, 13, 3, color(DyeColor.LIGHT_BLUE), color(DyeColor.WHITE), Blocks.OAK_PLANKS); building(48, 0, -26, 14, 13, 2, Blocks.BRICKS, Blocks.STONE_BRICKS, Blocks.SPRUCE_PLANKS);
		int i = 0; for (int x : new int[] {-60, -40, -20, 2, 22, 42}) building(x, 0, 13 + i % 2 * 2, 14, 13, 1 + i++ % 3, any(Blocks.BRICKS, color(DyeColor.ORANGE), color(DyeColor.CYAN), color(DyeColor.PINK)), color(DyeColor.WHITE), Blocks.OAK_PLANKS);
		for (int x = -56; x <= 56; x += 14) { container(x, 0, 36, any(DyeColor.GREEN, DyeColor.BLUE, DyeColor.RED), true, rnd.nextBoolean()); fill(x + 9, 0, 33, x + 10, 1, 34, Blocks.BARREL); }
		// Farolas, coches aparcados y cortes que obligan a zigzaguear
		for (int x = -54; x <= 54; x += 18) for (int z : new int[] {-9, 9}) { fill(x, 0, z, x, 4, z, Blocks.IRON_BARS); set(x, 5, z, Blocks.SEA_LANTERN); }
		car(-14, -6, DyeColor.RED); car(-52, 4, DyeColor.WHITE); car(8, 4, DyeColor.YELLOW); car(22, -6, DyeColor.BLUE); car(42, 4, DyeColor.BLUE); car(50, -6, DyeColor.WHITE);
		fill(33, 0, -1, 34, 0, 1, color(DyeColor.ORANGE));
	}

	private void bank() {
		Block wall = Blocks.SMOOTH_QUARTZ, in = color(DyeColor.WHITE), deck = Blocks.POLISHED_DIORITE;
		fill(-22, -1, -44, 22, -1, -12, Blocks.POLISHED_BLACKSTONE); fill(-20, -1, -29, 20, -1, -14, deck);
		fill(-22, 5, -44, 22, 5, -12, deck); fill(-22, 10, -44, 22, 10, -12, Blocks.SMOOTH_STONE);
		for (int x = -22; x <= 22; x++) for (int z : new int[] {-44, -12}) { fill(x, 0, z, x, 11, z, wall); if (z == -12 && Math.floorMod(x, 5) > 1 && Math.abs(x) < 21) { if (Math.abs(x) > 3) fill(x, 1, z, x, 3, z, Blocks.GLASS_PANE); fill(x, 7, z, x, 8, z, Blocks.GLASS_PANE); } }
		for (int z = -44; z <= -12; z++) for (int x : new int[] {-22, 22}) { fill(x, 0, z, x, 11, z, wall); if (Math.floorMod(z, 5) > 1 && z > -30 && z < -13) { set(x, 2, z, Blocks.GLASS_PANE); set(x, 8, z, Blocks.GLASS_PANE); } }
		for (int x = -20; x <= 20; x += 8) fill(x, 0, -11, x, 9, -11, wall); fill(-20, 10, -11, 20, 10, -11, wall); fill(-6, 9, -11, 6, 9, -11, color(DyeColor.YELLOW));
		// Entradas: la principal y la del callejón
		fill(-2, 0, -12, 1, 2, -12, Blocks.AIR); fill(-2, 2, -12, 1, 2, -12, wall); door(-2, 0, -12, Direction.SOUTH, false); door(0, 0, -12, Direction.SOUTH, false);
		fill(22, 0, -20, 22, 2, -19, Blocks.AIR); fill(22, 2, -20, 22, 2, -19, wall); door(22, 0, -20, Direction.EAST, true);
		// Mostradores con mampara
		for (int x = -15; x <= 15; x++) if (Math.abs(x) > 1) { set(x, 0, -24, Blocks.POLISHED_BLACKSTONE); if (Math.floorMod(x, 4) != 0) set(x, 1, -24, Blocks.GLASS_PANE); }
		for (int x : new int[] {-10, 9}) { fill(x, 0, -18, x + 1, 0, -17, Blocks.SPRUCE_PLANKS); fill(x, 0, -21, x, 4, -21, wall); }
		// Pasillo, cámara acorazada y cuartos
		fill(-21, 0, -30, 21, 4, -30, in); for (int x : new int[] {-14, 13}) { fill(x, 2, -30, x + 1, 2, -30, in); door(x, 0, -30, Direction.NORTH, false); }
		fill(-9, 0, -43, 9, 4, -34, Blocks.IRON_BLOCK); fill(-8, 0, -43, 8, 3, -35, Blocks.AIR); fill(-8, -1, -43, 8, -1, -35, Blocks.POLISHED_BLACKSTONE);
		for (int x : new int[] {-8, -5, 5, 8}) for (int z = -43; z <= -36; z += 2) fill(x, 0, z, x, 1, z, Blocks.GOLD_BLOCK); set(0, 3, -39, Blocks.SEA_LANTERN); set(-1, 0, -34, Blocks.NETHERITE_BLOCK);
		for (BlockPos p : gate()) level.setBlock(p, Blocks.NETHERITE_BLOCK.defaultBlockState(), 2);
		for (int s : new int[] {-1, 1}) { int a = Math.min(10 * s, 21 * s), b = Math.max(10 * s, 21 * s); fill(a, 0, -34, b, 4, -34, in); fill(Math.min(14 * s, 16 * s), 0, -34, Math.max(14 * s, 16 * s), 2, -34, Blocks.AIR); fill(Math.min(18 * s, 20 * s), 0, -42, Math.max(18 * s, 20 * s), 1, -41, Blocks.BARREL); fill(Math.min(11 * s, 13 * s), 0, -39, Math.max(11 * s, 13 * s), 0, -38, Blocks.SPRUCE_PLANKS); set(15 * s, 4, -38, Blocks.SEA_LANTERN); }
		for (int x = -18; x <= 18; x += 9) { set(x, 5, -32, Blocks.SEA_LANTERN); set(x, 5, -27, Blocks.SEA_LANTERN); }
		// Planta de arriba: hueco sobre el vestíbulo y tres despachos
		fill(-8, 5, -23, 8, 5, -15, Blocks.AIR); for (int x = -9; x <= 9; x++) { set(x, 6, -24, Blocks.GLASS_PANE); set(x, 6, -14, Blocks.GLASS_PANE); } fill(-9, 6, -24, -9, 6, -14, Blocks.GLASS_PANE); fill(9, 6, -24, 9, 6, -14, Blocks.GLASS_PANE);
		ramp(-20, 0, -28, 6, Direction.SOUTH, Blocks.QUARTZ_STAIRS, Blocks.SMOOTH_QUARTZ); ramp(19, 0, -28, 6, Direction.SOUTH, Blocks.QUARTZ_STAIRS, Blocks.SMOOTH_QUARTZ);
		fill(-21, 6, -30, 21, 9, -30, in); for (int x : new int[] {-7, 7}) fill(x, 6, -43, x, 9, -31, in);
		for (int x : new int[] {-15, -1, 14}) { fill(x, 8, -30, x + 1, 8, -30, in); door(x, 6, -30, Direction.NORTH, false); }
		for (BlockPos d : desks()) { int x = d.getX() - cx; fill(x - 1, 6, -38, x + 1, 6, -38, Blocks.SPRUCE_PLANKS); fill(x - 2, 6, -43, x + 2, 7, -43, Blocks.BOOKSHELF); set(x, 10, -36, Blocks.SEA_LANTERN); musts.add(d); }
		for (int x = -16; x <= 16; x += 8) set(x, 10, -20, Blocks.SEA_LANTERN);
	}
}
