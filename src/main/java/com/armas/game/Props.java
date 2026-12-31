package com.armas.game;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

/** Objetos de varios bloques del prop hunt: están repartidos por el mapa y las presas pueden convertirse en ellos. */
public final class Props {
	/** cells: casillas respecto a la de quien va disfrazado. */
	public record Look(String name, Map<BlockPos, BlockState> cells) {
		AABB box(double x, double y, double z) {
			int a = 9, b = 9, c = 9, d = -9, e = -9, f = -9;
			for (BlockPos p : cells.keySet()) { a = Math.min(a, p.getX()); b = Math.min(b, p.getY()); c = Math.min(c, p.getZ()); d = Math.max(d, p.getX()); e = Math.max(e, p.getY()); f = Math.max(f, p.getZ()); }
			return new AABB(x - .5 + a, y + b, z - .5 + c, x + .5 + d, y + 1 + e, z + .5 + f);
		}
	}
	public static final List<Look> ALL = List.of(table(), lamp(), car(), bench(), drums(), crates());

	private static BlockState facing(Block b, Direction d) { return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, d); }
	private static Look table() {
		Map<BlockPos, BlockState> m = new LinkedHashMap<>(); var leg = Blocks.SPRUCE_FENCE.defaultBlockState(); var top = Blocks.SPRUCE_PRESSURE_PLATE.defaultBlockState();
		m.put(new BlockPos(0, 0, 0), leg.setValue(BlockStateProperties.EAST, true)); m.put(new BlockPos(1, 0, 0), leg.setValue(BlockStateProperties.WEST, true)); m.put(new BlockPos(0, 1, 0), top); m.put(new BlockPos(1, 1, 0), top);
		return new Look("Mesa", m);
	}
	private static Look lamp() {
		Map<BlockPos, BlockState> m = new LinkedHashMap<>(); m.put(BlockPos.ZERO, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
		for (int y = 1; y < 3; y++) m.put(new BlockPos(0, y, 0), Blocks.IRON_BARS.defaultBlockState()); m.put(new BlockPos(0, 3, 0), Blocks.SEA_LANTERN.defaultBlockState());
		return new Look("Farola", m);
	}
	private static Look car() {
		Map<BlockPos, BlockState> m = new LinkedHashMap<>();
		// Carrocería roja, ruedas negras y cabina de cristal
		for (int x = 0; x < 2; x++) { for (int z = -1; z < 3; z++) m.put(new BlockPos(x, 0, z), (z == 0 || z == 1 ? Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.RED) : Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.BLACK)).defaultBlockState()); m.put(new BlockPos(x, 1, -1), Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.RED).defaultBlockState()); m.put(new BlockPos(x, 1, 0), Blocks.TINTED_GLASS.defaultBlockState()); m.put(new BlockPos(x, 1, 1), Blocks.TINTED_GLASS.defaultBlockState()); m.put(new BlockPos(x, 1, 2), Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.RED).defaultBlockState()); }
		return new Look("Coche", m);
	}
	private static Look bench() {
		Map<BlockPos, BlockState> m = new LinkedHashMap<>(); var s = facing(Blocks.OAK_STAIRS, Direction.NORTH); for (int x = -1; x < 2; x++) m.put(new BlockPos(x, 0, 0), s);
		return new Look("Banco", m);
	}
	private static Look drums() {
		Map<BlockPos, BlockState> m = new LinkedHashMap<>(); m.put(BlockPos.ZERO, Blocks.CUT_COPPER.waxed().unaffected().defaultBlockState()); m.put(new BlockPos(0, 1, 0), Blocks.CUT_COPPER.waxed().unaffected().defaultBlockState()); m.put(new BlockPos(1, 0, 0), Blocks.CUT_COPPER.waxed().oxidized().defaultBlockState());
		return new Look("Bidones", m);
	}
	private static Look crates() {
		Map<BlockPos, BlockState> m = new LinkedHashMap<>(); for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) m.put(new BlockPos(x, 0, z), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState()); m.put(new BlockPos(0, 1, 0), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState());
		return new Look("Cajas apiladas", m);
	}

	/** El objeto del que forma parte ese bloque, o -1. */
	public static int match(BlockGetter level, BlockPos at) {
		BlockState here = level.getBlockState(at);
		for (int i = 0; i < ALL.size(); i++) for (var c : ALL.get(i).cells.entrySet()) {
			if (c.getValue() != here) continue;
			BlockPos o = at.subtract(c.getKey()); if (ALL.get(i).cells.entrySet().stream().allMatch(e -> level.getBlockState(o.offset(e.getKey())) == e.getValue())) return i;
		}
		return -1;
	}
	/** Un disfraz viaja como número: el bloque, o -1 - índice si es un objeto de estos. */
	public static Map<BlockPos, BlockState> cells(int code) { return code < 0 ? ALL.get(Math.min(ALL.size() - 1, -1 - code)).cells : Map.of(BlockPos.ZERO, Block.stateById(code)); }
	public static AABB box(int code, double x, double y, double z) { return code < 0 ? ALL.get(-1 - code).box(x, y, z) : new AABB(x - .5, y, z - .5, x + .5, y + 1, z + .5); }
	public static String name(int code) { return code < 0 ? ALL.get(-1 - code).name.toLowerCase() : Block.stateById(code).getBlock().getName().getString(); }
	static List<BlockPos> at(int code, BlockPos o) { List<BlockPos> l = new ArrayList<>(); cells(code).keySet().forEach(c -> l.add(o.offset(c))); return l; }
}
