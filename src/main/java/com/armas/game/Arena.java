package com.armas.game;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

/**
 * "Zona de pruebas": barrio de los 50 en un campo de pruebas. Dos casas enfrentadas con garaje, balcón y jardín.
 * Se dibuja el lado oeste y se gira 180 grados para el este, así ningún lado tiene ventaja.
 */
public final class Arena {
	public static final int Y = 64, X = 52, Z = 63, PLOT = 42, OUT = 16;
	public final List<Vec3> spawns = new ArrayList<>();
	private final ServerLevel level;
	private final RandomSource rnd;
	private final List<BlockPos> connect = new ArrayList<>();
	private boolean east;
	private int oz;

	private Arena(ServerLevel level, RandomSource rnd) { this.level = level; this.rnd = rnd; }

	public static Arena build(ServerLevel level, RandomSource rnd) {
		Arena a = new Arena(level, rnd);
		a.desert();
		a.street();
		DyeColor[][] colors = {{DyeColor.LIME, DyeColor.PINK}, {DyeColor.YELLOW, DyeColor.LIGHT_BLUE}, {DyeColor.ORANGE, DyeColor.CYAN}};
		for (int plot = -1; plot <= 1; plot++) {
			a.oz = plot * PLOT;
			for (boolean e : new boolean[] {false, true}) { a.east = e; DyeColor c = colors[plot + 1][e ? 1 : 0]; a.house(c); a.garage(c); a.yards(); a.alley(plot); }
			a.east = false;
			if (plot == 0) a.vehicles(); else a.checkpoint(plot);
		}
		a.oz = 0;
		a.finish();
		return a;
	}

	// ---- utilidades ----
	private void set(int x, int y, int z, BlockState s) {
		if (east) { x = -x; z = -z; s = s.rotate(Rotation.CLOCKWISE_180); }
		BlockPos p = new BlockPos(x, Y + y, z + oz);
		level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		if (!s.isAir() && (s.hasProperty(BlockStateProperties.NORTH) || s.getBlock() instanceof StairBlock)) connect.add(p);
	}
	private void set(int x, int y, int z, Block b) { set(x, y, z, b.defaultBlockState()); }
	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
		for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, s);
	}
	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) { fill(x0, y0, z0, x1, y1, z1, b.defaultBlockState()); }
	private static BlockState stair(Block b, Direction up) { return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, up); }
	private static BlockState under(Block b, Direction up) { return stair(b, up).setValue(BlockStateProperties.HALF, Half.TOP); }
	private static BlockState top(Block slab) { return slab.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP); }
	private static Block color(DyeColor c) { return Blocks.CONCRETE.pick(c); }

	// ---- entorno ----
	private void desert() {
		for (int x = -X - OUT; x <= X + OUT; x++) for (int z = -Z - OUT; z <= Z + OUT; z++) {
			double d = Math.max(Math.abs(x) - X, Math.abs(z) - Z);
			int h = d < 4 ? 0 : (int) Math.max(0, (d - 4) * .75 * (1 + .6 * Math.sin(x * .13) * Math.cos(z * .17)));
			fill(x, -2, z, x, -2, z, Blocks.BEDROCK);
			fill(x, -1, z, x, h - 1, z, h > 5 ? Blocks.RED_SANDSTONE : h > 2 ? Blocks.SMOOTH_SANDSTONE : Blocks.SANDSTONE);
			set(x, h - 1, z, h > 5 ? Blocks.TERRACOTTA : Blocks.SAND);
			if (d > 2 && h < 3 && rnd.nextInt(90) == 0) fill(x, h, z, x, h + rnd.nextInt(3), z, Blocks.CACTUS);
			else if (d > 2 && rnd.nextInt(50) == 0) set(x, h, z, Blocks.DEAD_BUSH);
		}
		// Límite invisible detrás de una valla
		for (int x = -X; x <= X; x++) for (int z = -Z; z <= Z; z++) if (Math.abs(x) == X || Math.abs(z) == Z) {
			boolean road = Math.abs(x) <= 6;
			fill(x, 0, z, x, 1, z, road ? Blocks.IRON_BARS : Blocks.BIRCH_PLANKS);
			set(x, 2, z, road ? Blocks.AIR : Blocks.BIRCH_FENCE);
			fill(x, 3, z, x, 30, z, Blocks.BARRIER);
			if (road) set(x, 2, z, Blocks.BARRIER);
		}
		// Torre de la prueba al fondo y búnker de observación
		for (int y = 0; y < 26; y++) for (int i = -2; i <= 2; i += 4) { set(i, y, -74, Blocks.IRON_BARS); set(i, y, -70, Blocks.IRON_BARS); if (y % 5 == 4) fill(-2, y, -74, 2, y, -70, Blocks.IRON_BARS); }
		fill(-3, 26, -75, 3, 26, -69, Blocks.SMOOTH_STONE);
		fill(-1, 27, -73, 1, 29, -71, color(DyeColor.GRAY)); set(0, 30, -72, Blocks.REDSTONE_BLOCK);
		fill(-6, 0, 66, 6, 3, 72, color(DyeColor.LIGHT_GRAY)); fill(-5, 2, 66, 5, 2, 66, color(DyeColor.BLACK));
	}

	private void street() {
		for (int z = -Z + 1; z < Z; z++) for (int x = -X + 1; x < X; x++) {
			int a = Math.abs(x);
			Block b = a <= 6 ? (a == 0 && Math.floorMod(z, 6) < 3 ? color(DyeColor.YELLOW) : rnd.nextInt(12) == 0 ? Blocks.CONCRETE_POWDER.pick(DyeColor.GRAY) : color(DyeColor.GRAY)) : a <= 8 ? Blocks.SMOOTH_STONE : a <= 35 ? Blocks.GRASS_BLOCK : rnd.nextInt(5) == 0 ? Blocks.COARSE_DIRT : Blocks.GRAVEL;
			set(x, -1, z, b);
		}
	}

	// ---- casa: x -24..-11, z -8..6; la fachada mira a +x ----
	private void house(DyeColor c) {
		Block wall = color(c), trim = Blocks.SMOOTH_QUARTZ, floor = Blocks.OAK_PLANKS;
		fill(-24, -1, -8, -11, -1, 6, floor);
		for (int y = 0; y <= 8; y++) for (int x = -24; x <= -11; x++) for (int z = -8; z <= 6; z++) {
			boolean ex = x == -24 || x == -11, ez = z == -8 || z == 6;
			if (y == 4) set(x, y, z, ex || ez ? trim : floor);
			else if (ex && ez) set(x, y, z, trim);
			else if (ex || ez) set(x, y, z, wall);
		}
		// Tabiques
		fill(-17, 0, -7, -17, 3, 5, color(DyeColor.WHITE)); fill(-17, 0, -3, -17, 2, 0, Blocks.AIR);
		fill(-17, 5, -7, -17, 8, 5, color(DyeColor.WHITE)); fill(-17, 5, -1, -17, 7, 1, Blocks.AIR);
		// Fachada: puerta, ventanal y ventanas de arriba (sin cristal para poder disparar)
		fill(-11, 0, -2, -11, 2, -1, Blocks.AIR);
		fill(-11, 1, 1, -11, 2, 4, Blocks.AIR); fill(-11, 1, -6, -11, 2, -5, Blocks.AIR);
		fill(-11, 6, -6, -11, 7, -3, Blocks.AIR); fill(-11, 6, 1, -11, 7, 4, Blocks.AIR);
		for (int[] w : new int[][] {{1, 4, 0}, {-6, -5, 0}, {-6, -3, 5}, {1, 4, 5}}) {
			for (int z = w[0]; z <= w[1]; z++) { set(-10, w[2], z, under(Blocks.SMOOTH_QUARTZ_STAIRS, Direction.WEST)); set(-10, w[2] + 3, z, top(Blocks.SMOOTH_QUARTZ_SLAB)); }
			for (int y = 1; y <= 2; y++) { set(-10, w[2] + y, w[0] - 1, trap(Direction.EAST)); set(-10, w[2] + y, w[1] + 1, trap(Direction.EAST)); }
		}
		// Porche
		fill(-10, -1, -3, -9, -1, 0, Blocks.SMOOTH_STONE);
		fill(-10, 3, -3, -9, 3, 0, top(Blocks.DEEPSLATE_TILE_SLAB)); fill(-9, 0, -3, -9, 2, -3, Blocks.BIRCH_FENCE); fill(-9, 0, 0, -9, 2, 0, Blocks.BIRCH_FENCE);
		// Laterales y trasera
		fill(-20, 1, -8, -18, 2, -8, Blocks.AIR); fill(-15, 6, -8, -13, 7, -8, Blocks.AIR); fill(-22, 6, -8, -20, 7, -8, Blocks.AIR);
		fill(-24, 0, 3, -24, 2, 4, Blocks.AIR); fill(-24, 1, -6, -24, 2, -4, Blocks.AIR); fill(-24, 6, 2, -24, 7, 4, Blocks.AIR);
		// Balcón trasero con escalera al jardín
		fill(-24, 5, -7, -24, 7, -6, Blocks.AIR);
		fill(-27, 4, -8, -25, 4, -3, floor); fill(-27, 5, -8, -27, 5, -4, Blocks.BIRCH_FENCE); fill(-27, 5, -8, -25, 5, -8, Blocks.BIRCH_FENCE);
		for (int y = 0; y < 4; y++) { set(-27, y, -8, Blocks.BIRCH_FENCE); set(-27, y, -3, Blocks.BIRCH_FENCE); }
		for (int i = 0; i < 4; i++) { set(-26, 3 - i, -2 + i, stair(Blocks.OAK_STAIRS, Direction.NORTH)); set(-25, 3 - i, -2 + i, stair(Blocks.OAK_STAIRS, Direction.NORTH)); }
		// Escalera interior y su hueco
		fill(-23, 4, -2, -22, 4, 1, Blocks.AIR);
		for (int i = 0; i <= 4; i++) for (int x = -23; x <= -22; x++) { if (i > 0) fill(x, 0, 1 - i, x, i - 1, 1 - i, Blocks.SPRUCE_PLANKS); set(x, i, 1 - i, stair(Blocks.OAK_STAIRS, Direction.NORTH)); }
		fill(-21, 5, -2, -21, 5, 1, Blocks.BIRCH_FENCE);
		// Tejado a dos aguas con alero
		for (int i = 0; i <= 7; i++) for (int z = -9; z <= 7; z++) {
			set(-25 + i, 9 + i / 2, z, i % 2 == 0 ? Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState() : top(Blocks.DEEPSLATE_TILE_SLAB));
			set(-10 - i, 9 + i / 2, z, i % 2 == 0 ? Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState() : top(Blocks.DEEPSLATE_TILE_SLAB));
			if ((z == -8 || z == 6) && i > 1) { fill(-25 + i, 9, z, -25 + i, 8 + i / 2, z, wall); fill(-10 - i, 9, z, -10 - i, 8 + i / 2, z, wall); }
		}
		fill(-14, 9, -7, -13, 14, -6, Blocks.BRICKS);
		// Salón y cocina
		Block sofa = Blocks.CONCRETE_STAIRS.pick(DyeColor.RED);
		for (int z = 2; z <= 4; z++) set(-16, 0, z, stair(sofa, Direction.WEST));
		fill(-15, 0, -7, -13, 0, -7, Blocks.BOOKSHELF); set(-12, 0, -7, Blocks.JUKEBOX); set(-12, 0, 5, Blocks.LOOM);
		fill(-23, 0, -7, -18, 0, -7, Blocks.SMOOTH_QUARTZ); set(-21, 0, -7, Blocks.SMOKER); fill(-18, 0, -7, -18, 1, -7, Blocks.IRON_BLOCK);
		set(-20, 0, -3, Blocks.BIRCH_FENCE); set(-20, 1, -3, Blocks.OAK_PRESSURE_PLATE); set(-19, 0, 4, Blocks.CRAFTING_TABLE);
		for (int x = -14; x <= -12; x++) for (int z = 1; z <= 4; z++) set(x, 0, z, Blocks.CARPET.pick((x + z & 1) == 0 ? DyeColor.WHITE : DyeColor.ORANGE));
		// Dormitorios
		fill(-15, 5, 3, -14, 5, 5, Blocks.WOOL.pick(DyeColor.WHITE)); fill(-15, 5, 5, -14, 6, 5, Blocks.SPRUCE_PLANKS);
		fill(-12, 5, -7, -12, 6, -7, Blocks.BOOKSHELF); fill(-20, 5, 5, -18, 5, 5, Blocks.BARREL);
		for (int[] l : new int[][] {{-14, 3, 0}, {-20, 3, 3}, {-14, 8, 0}, {-20, 8, 3}}) set(l[0], l[1], l[2], Blocks.SEA_LANTERN);
	}

	private static BlockState trap(Direction facing) { return Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing).setValue(BlockStateProperties.OPEN, true); }

	// ---- garaje pegado a la casa: x -22..-11, z 7..16; su techo se alcanza desde el dormitorio ----
	private void garage(DyeColor c) {
		Block wall = color(DyeColor.WHITE);
		fill(-22, -1, 7, -11, -1, 16, Blocks.SMOOTH_STONE);
		fill(-22, 0, 7, -11, 3, 16, wall); fill(-21, 0, 7, -12, 3, 15, Blocks.AIR);
		fill(-22, 4, 7, -10, 4, 17, Blocks.SMOOTH_STONE); fill(-10, 4, 7, -10, 4, 17, color(c)); fill(-22, 4, 17, -10, 4, 17, color(c));
		fill(-11, 0, 9, -11, 2, 14, Blocks.AIR); fill(-22, 0, 11, -22, 2, 12, Blocks.AIR); fill(-18, 1, 16, -15, 2, 16, Blocks.AIR);
		fill(-16, 5, 6, -15, 7, 6, Blocks.AIR); // salida del dormitorio al techo
		fill(-20, 0, 6, -19, 2, 6, Blocks.AIR); // paso casa-garaje
		for (int x = -10; x <= -7; x++) for (int z = 9; z <= 14; z++) set(x, -1, z, Blocks.SMOOTH_STONE);
		car(-19, 10, DyeColor.RED);
		set(-12, 0, 15, Blocks.CRAFTING_TABLE); set(-13, 0, 15, Blocks.ANVIL); fill(-21, 0, 15, -20, 1, 15, Blocks.BARREL);
		set(-16, 3, 11, Blocks.SEA_LANTERN);
		fill(-13, 5, 10, -12, 5, 12, Blocks.SPRUCE_PLANKS); // cobertura en el techo
	}

	/** Coche clásico de 6x3 con el morro hacia +x. */
	private void car(int x, int z, DyeColor c) {
		fill(x, 0, z, x + 5, 0, z + 2, color(c));
		for (int dz = 0; dz <= 2; dz += 2) { set(x + 1, 0, z + dz, color(DyeColor.BLACK)); set(x + 4, 0, z + dz, color(DyeColor.BLACK)); }
		fill(x + 1, 1, z, x + 3, 1, z + 2, Blocks.STAINED_GLASS.pick(DyeColor.LIGHT_GRAY));
		for (int dz = 0; dz <= 2; dz++) set(x + 4, 1, z + dz, stair(Blocks.CONCRETE_STAIRS.pick(c), Direction.WEST));
		fill(x + 1, 2, z, x + 3, 2, z + 2, Blocks.CONCRETE_SLAB.pick(c));
	}

	private void yards() {
		// Delante: vallita, buzón y setos
		for (int z = -18; z <= 18; z++) if ((z < -4 || z > 1) && (z < 8 || z > 15)) set(-9, 0, z, z % 5 == 0 ? Blocks.OAK_LEAVES : Blocks.BIRCH_FENCE);
		set(-8, 0, 2, Blocks.BIRCH_FENCE); set(-8, 1, 2, color(DyeColor.BLUE));
		// Paso lateral entre calle y jardín
		fill(-12, 0, -14, -11, 1, -12, Blocks.OAK_LEAVES); fill(-19, 0, -16, -16, 0, -15, Blocks.SPRUCE_PLANKS); set(-18, 1, -15, Blocks.SPRUCE_PLANKS);
		// Refugio: montículo hueco con dos entradas
		fill(-33, 0, -18, -27, 2, -12, Blocks.GRASS_BLOCK); fill(-32, 0, -17, -28, 1, -13, Blocks.AIR); fill(-31, 0, -12, -29, 1, -12, Blocks.AIR); fill(-27, 0, -16, -27, 1, -15, Blocks.AIR);
		fill(-32, 0, -17, -32, 0, -14, Blocks.BARREL); set(-30, 2, -15, Blocks.SEA_LANTERN);
		// Mesa de picnic, piscina, caseta y árbol
		fill(-31, 0, -6, -29, 0, -5, top(Blocks.SPRUCE_SLAB)); for (int x = -31; x <= -29; x++) { set(x, 0, -8, stair(Blocks.SPRUCE_STAIRS, Direction.NORTH)); set(x, 0, -3, stair(Blocks.SPRUCE_STAIRS, Direction.SOUTH)); }
		fill(-33, -1, 2, -29, -1, 7, Blocks.SMOOTH_QUARTZ); fill(-32, -1, 3, -30, -1, 6, Blocks.WATER);
		fill(-33, 0, 12, -29, 3, 17, Blocks.SPRUCE_PLANKS); fill(-32, 0, 13, -30, 2, 16, Blocks.AIR); fill(-29, 0, 14, -29, 1, 15, Blocks.AIR); fill(-32, 1, 12, -31, 1, 12, Blocks.AIR);
		fill(-34, 4, 11, -28, 4, 18, Blocks.DEEPSLATE_TILE_SLAB);
		fill(-26, 0, 9, -26, 4, 9, Blocks.OAK_LOG);
		for (int x = -28; x <= -24; x++) for (int y = 4; y <= 7; y++) for (int z = 7; z <= 11; z++) if (Math.abs(x + 26) + Math.abs(z - 9) + Math.abs(y - 5) <= 3 && !(x == -26 && z == 9 && y == 4) && x <= -25) set(x, y, z, Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true));
		// Cartel del barrio con contador
		if (!east) { fill(-8, 0, -19, -8, 3, -19, Blocks.BIRCH_LOG); fill(-12, 0, -19, -12, 3, -19, Blocks.BIRCH_LOG); fill(-12, 3, -19, -8, 5, -19, color(DyeColor.CYAN)); fill(-11, 4, -19, -9, 4, -19, color(DyeColor.WHITE)); }
	}

	/** Callejón industrial tras los jardines, x -51..-36: contenedores, sacos y torre de agua. */
	private void alley(int plot) {
		for (int z = -21; z <= 20; z++) if (!(z >= -11 && z <= -8) && !(z >= 8 && z <= 11)) { set(-35, 0, z, Blocks.BIRCH_PLANKS); set(-35, 1, z, Blocks.BIRCH_PLANKS); set(-35, 2, z, Blocks.BIRCH_FENCE); }
		DyeColor[] c = {DyeColor.RED, DyeColor.BLUE, DyeColor.GREEN, DyeColor.ORANGE};
		fill(-49, 0, -18, -46, 3, -9, color(c[plot + 1])); fill(-48, 0, -18, -47, 2, -9, Blocks.AIR);
		fill(-43, 0, -4, -40, 3, 5, color(c[plot + 2])); fill(-42, 0, -4, -41, 2, 5, Blocks.AIR);
		fill(-49, 0, 3, -46, 2, 11, color(c[(plot + 4) % 4]));
		for (int i = 0; i < 3; i++) set(-47, i, 14 - i, stair(Blocks.STONE_STAIRS, Direction.NORTH));
		fill(-47, 0, 12, -47, 1, 12, Blocks.STONE); set(-47, 0, 13, Blocks.STONE);
		fill(-41, 0, -15, -38, 0, -15, Blocks.SANDSTONE); fill(-41, 0, -16, -41, 1, -16, Blocks.SANDSTONE); fill(-40, 0, 11, -37, 1, 11, Blocks.SANDSTONE);
		fill(-44, 0, 15, -43, 1, 16, Blocks.BARREL); fill(-39, 0, 17, -38, 0, 18, Blocks.SPRUCE_PLANKS);
		if (plot == 0) {
			for (int x = -50; x <= -46; x += 4) for (int z = -4; z <= 0; z += 4) fill(x, 0, z, x, 7, z, Blocks.OAK_LOG);
			fill(-51, 8, -5, -45, 8, 1, Blocks.SPRUCE_PLANKS); fill(-50, 9, -4, -46, 12, 0, color(DyeColor.WHITE)); fill(-50, 11, -4, -46, 11, 0, color(DyeColor.RED));
		}
	}

	/** Control militar que corta la línea de tiro larga de la avenida. */
	private void checkpoint(int plot) {
		east = plot > 0;
		fill(-6, 0, -10, -2, 1, -10, Blocks.SANDSTONE); fill(2, 0, -6, 6, 1, -6, Blocks.SANDSTONE);
		fill(-5, 0, 0, -2, 0, 8, color(DyeColor.GREEN)); fill(-5, 1, 0, -2, 1, 2, color(DyeColor.GREEN)); fill(-5, 1, 3, -2, 3, 8, Blocks.WOOL.pick(DyeColor.GREEN)); fill(-4, 1, 4, -3, 2, 8, Blocks.AIR);
		for (int z : new int[] {1, 7}) for (int x : new int[] {-5, -2}) set(x, 0, z, color(DyeColor.BLACK));
		car(0, 11, plot > 0 ? DyeColor.PURPLE : DyeColor.BROWN);
		fill(4, 0, 2, 5, 2, 3, Blocks.SPRUCE_PLANKS); fill(3, 0, 2, 3, 0, 3, Blocks.SPRUCE_PLANKS);
		east = false;
	}

	private void vehicles() {
		// Autobús escolar: se puede cruzar por dentro. x 2..5, z -3..8
		fill(2, 0, -3, 5, 4, 8, color(DyeColor.YELLOW)); fill(3, 1, -2, 4, 3, 7, Blocks.AIR);
		fill(2, 1, -4, 5, 1, -4, color(DyeColor.YELLOW)); fill(2, 0, -4, 5, 0, -4, color(DyeColor.BLACK));
		for (int z = -2; z <= 7; z++) if (z % 3 != 0) { set(2, 3, z, Blocks.AIR); set(5, 3, z, Blocks.AIR); }
		fill(3, 3, -3, 4, 3, -3, Blocks.AIR); fill(3, 1, 8, 4, 3, 8, Blocks.AIR);
		fill(2, 1, -2, 2, 3, -1, Blocks.AIR); set(1, 0, -2, stair(Blocks.STONE_STAIRS, Direction.EAST)); set(1, 0, -1, stair(Blocks.STONE_STAIRS, Direction.EAST));
		for (int x = 3; x <= 4; x++) set(x, 0, 9, stair(Blocks.STONE_STAIRS, Direction.NORTH));
		fill(2, 2, -2, 2, 2, 8, color(DyeColor.BLACK)); fill(5, 2, -2, 5, 2, 8, color(DyeColor.BLACK)); fill(2, 1, -2, 2, 3, -1, Blocks.AIR);
		for (int z : new int[] {-1, 6}) for (int x : new int[] {2, 5}) set(x, 0, z, color(DyeColor.BLACK));
		// Camión de mudanzas con la caja abierta. x -5..-2, z -9..3
		fill(-5, 1, -5, -2, 1, 3, Blocks.SMOOTH_STONE); fill(-5, 2, -5, -2, 5, 3, color(DyeColor.WHITE)); fill(-4, 2, -4, -3, 4, 3, Blocks.AIR);
		fill(-5, 3, -4, -5, 3, 2, color(DyeColor.RED)); fill(-2, 3, -4, -2, 3, 2, color(DyeColor.RED));
		fill(-5, 0, -9, -2, 2, -6, color(DyeColor.RED)); fill(-5, 3, -8, -2, 3, -6, color(DyeColor.RED)); fill(-5, 2, -8, -2, 2, -8, Blocks.STAINED_GLASS.pick(DyeColor.LIGHT_GRAY));
		for (int z : new int[] {-8, -4, 2}) for (int x : new int[] {-5, -2}) set(x, 0, z, color(DyeColor.BLACK));
		for (int x = -4; x <= -3; x++) { set(x, 1, 4, stair(Blocks.STONE_STAIRS, Direction.NORTH)); set(x, 0, 4, Blocks.STONE); set(x, 0, 5, stair(Blocks.STONE_STAIRS, Direction.NORTH)); }
		set(-4, 2, -4, Blocks.BARREL);
		// Coche cruzado y coberturas en los extremos de la calle
		car(1, -14, DyeColor.CYAN);
		east = true; car(1, -14, DyeColor.GREEN); east = false;
		fill(-5, 0, -16, -4, 1, -15, Blocks.SPRUCE_PLANKS); fill(4, 0, 15, 5, 1, 16, Blocks.SPRUCE_PLANKS);
	}

	private void finish() {
		// Vallas, rejas y escaleras se conectan cuando ya está todo puesto
		for (BlockPos p : connect) {
			BlockState s = level.getBlockState(p), n = Block.updateFromNeighbourShapes(s, level, p);
			if (n != s && !n.isAir()) level.setBlock(p, n, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		for (int x = -X + 2; x <= X - 2; x += 2) for (int z = -Z + 2; z <= Z - 2; z += 2) {
			BlockPos p = new BlockPos(x, Y, z);
			boolean floor = level.getBlockState(p.below()).isCollisionShapeFullBlock(level, p.below());
			boolean hidden = Math.abs(x) > 9 || Math.abs(z) > 14; // nunca en mitad de la calle
			if (floor && hidden && level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()) spawns.add(new Vec3(x + .5, Y, z + .5));
		}
	}
}
