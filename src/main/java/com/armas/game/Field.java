package com.armas.game;

import java.util.ArrayDeque;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

/**
 * Mapa de tiroteos: herramientas para dibujarlo y puntos de aparición. Todos caben en la misma dimensión, separados.
 * Cada mitad se dibuja una vez y se gira 180 grados, así ningún equipo tiene ventaja.
 */
public abstract class Field {
	public static final int Y = 64;
	/** Mapas disponibles, en el orden del menú. */
	public static final List<String> IDS = List.of("zona", "almacen", "puerto", "nieve", "metro", "centro");
	/** Todos, con los que solo usa un modo. */
	static final List<String> ALL = List.of("zona", "almacen", "puerto", "nieve", "metro", "centro", "banco");
	public static String title(String id) { return switch (id) { case "banco" -> "Banco central"; case "almacen" -> "Almacén"; case "puerto" -> "Puerto"; case "nieve" -> "Base nevada"; case "metro" -> "Metro"; case "centro" -> "Centro comercial"; default -> "Zona de pruebas"; }; }

	public final String id;
	/** Centro y medio tamaño. */
	public final int cx, halfX, halfZ;
	/** Altura desde la que se dibuja el plano: por debajo del techo si lo hay. */
	final int planTop;
	public final List<Vec3> spawns = new ArrayList<>();
	protected final ServerLevel level;
	protected final RandomSource rnd;
	private final List<BlockPos> connect = new ArrayList<>();
	private final Set<BlockPos> reached = new HashSet<>();
	/** Sitios altos a los que se tiene que poder subir andando. */
	public final List<BlockPos> musts = new ArrayList<>();
	/** Hojas de puerta, por su mitad de abajo. */
	public final List<BlockPos> doors = new ArrayList<>();
	/** Si las dos mitades son iguales. */
	boolean mirrored = true;
	protected boolean east;
	protected int oz;

	protected Field(ServerLevel level, RandomSource rnd, String id, int halfX, int halfZ, int planTop) {
		this.level = level; this.rnd = rnd; this.id = id; this.cx = ALL.indexOf(id) * 1024; this.halfX = halfX; this.halfZ = halfZ; this.planTop = planTop;
	}

	static Field build(String id, ServerLevel level, RandomSource rnd) {
		Field f = switch (id) { case "almacen" -> new Warehouse(level, rnd); case "puerto" -> new Port(level, rnd); case "nieve" -> new Snow(level, rnd); case "banco" -> new Bank(level, rnd); case "metro" -> new Metro(level, rnd); case "centro" -> new Mall(level, rnd); default -> new Arena(level, rnd); };
		f.draw(); f.east = false; f.oz = 0; f.finish();
		return f;
	}

	protected abstract void draw();
	/** Si se puede aparecer ahí; coordenadas del mapa. */
	protected boolean hidden(int x, int z) { return true; }
	public boolean reachable(BlockPos p) { return reached.contains(p); }

	// ---- utilidades ----
	protected BlockPos at(int x, int y, int z) { return east ? new BlockPos(cx - x, Y + y, -z + oz) : new BlockPos(cx + x, Y + y, z + oz); }
	protected void set(int x, int y, int z, BlockState s) {
		if (east) s = s.rotate(Rotation.CLOCKWISE_180);
		BlockPos p = at(x, y, z);
		level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		if (!s.isAir() && (s.hasProperty(BlockStateProperties.NORTH) || s.getBlock() instanceof StairBlock)) connect.add(p);
	}
	protected void set(int x, int y, int z, Block b) { set(x, y, z, b.defaultBlockState()); }
	protected void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
		for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, s);
	}
	protected void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) { fill(x0, y0, z0, x1, y1, z1, b.defaultBlockState()); }
	protected static BlockState stair(Block b, Direction up) { return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, up); }
	protected static BlockState under(Block b, Direction up) { return stair(b, up).setValue(BlockStateProperties.HALF, Half.TOP); }
	protected static BlockState top(Block slab) { return slab.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP); }
	protected static Block color(DyeColor c) { return Blocks.CONCRETE.pick(c); }
	@SafeVarargs protected final <T> T any(T... o) { return o[rnd.nextInt(o.length)]; }

	/** Puerta de dos hojas mirando hacia d: la segunda va hacia +x o +z. */
	protected void door(int x, int y, int z, Direction d, boolean alongZ) {
		for (int i = 0; i < 2; i++) for (int h = 0; h < 2; h++) {
			int px = x + (alongZ ? 0 : i), pz = z + (alongZ ? i : 0); boolean left = (i == 0) == (d == Direction.NORTH || d == Direction.EAST);
			set(px, y + h, pz, Blocks.SPRUCE_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, d).setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, h == 0 ? net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER : net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER).setValue(BlockStateProperties.DOOR_HINGE, left ? net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT : net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT));
			if (h == 0) doors.add(at(px, y, pz));
		}
	}

	/** Tramo de escalera de dos de ancho con hueco para la cabeza; el rellano queda al nivel y + steps. */
	protected void ramp(int x, int y, int z, int steps, Direction d, Block stairs, Block under) {
		int sx = d.getStepZ() != 0 ? 1 : 0, sz = 1 - sx;
		for (int i = 0; i < steps; i++) for (int k = 0; k < 2; k++) {
			int px = x + d.getStepX() * i + sx * k, pz = z + d.getStepZ() * i + sz * k;
			for (int h = 0; h < i; h++) set(px, y + h, pz, under);
			set(px, y + i, pz, stair(stairs, d));
			for (int h = 1; h <= 3; h++) set(px, y + i + h, pz, Blocks.AIR);
		}
	}

	/** Edificio transitable: plantas de 4, puertas en tres lados, ventanas abiertas y escalera hasta la azotea. */
	protected void building(int x0, int y0, int z0, int w, int d, int floors, Block wall, Block corner, Block floor) {
		int x1 = x0 + w - 1, z1 = z0 + d - 1, mx = x0 + w / 2, mz = z0 + d / 2;
		fill(x0, y0 - 1, z0, x1, y0 - 1, z1, floor);
		for (int f = 0; f < floors; f++) {
			int y = y0 + 4 * f;
			fill(x0 + 1, y, z0 + 1, x1 - 1, y + 2, z1 - 1, Blocks.AIR);
			for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
				boolean ex = x == x0 || x == x1, ez = z == z0 || z == z1;
				set(x, y + 3, z, ex || ez ? corner : floor);
				if (!ex && !ez) continue;
				int k = ex ? z - z0 : x - x0, len = ex ? d : w;
				boolean window = k % 4 >= 2 && k < len - 2;
				for (int h = 0; h < 3; h++) set(x, y + h, z, ex && ez ? corner : window && h == 1 ? Blocks.GLASS_PANE : wall);
			}
			set(mx, y + 3, mz, Blocks.SEA_LANTERN);
		}
		fill(mx, y0, z0, mx + 1, y0 + 2, z0, Blocks.AIR); fill(mx, y0, z1, mx + 1, y0 + 2, z1, Blocks.AIR); fill(x1, y0, mz, x1, y0 + 2, mz + 1, Blocks.AIR);
		fill(mx, y0 + 2, z0, mx + 1, y0 + 2, z0, corner); door(mx, y0, z0, Direction.NORTH, false); fill(x1, y0 + 2, mz, x1, y0 + 2, mz + 1, corner); door(x1, y0, mz, Direction.EAST, true);
		int top = y0 + 4 * floors;
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (x == x0 || x == x1 || z == z0 || z == z1) set(x, top, z, wall);
		for (int f = 0; f < floors; f++) ramp(x0 + 1 + f % 2 * 2, y0 + 4 * f, z0 + 2, 4, Direction.SOUTH, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS);
		musts.add(at(x1 - 1, top, z1 - 1));
	}

	/** Contenedor de 4x4x8 (o 8x4x4). Abierto se puede cruzar por dentro. */
	protected void container(int x, int y, int z, DyeColor c, boolean alongX, boolean open) {
		int w = alongX ? 7 : 3, d = alongX ? 3 : 7;
		fill(x, y, z, x + w, y + 3, z + d, color(c));
		if (!open) return;
		if (alongX) fill(x, y, z + 1, x + w, y + 2, z + 2, Blocks.AIR); else fill(x + 1, y, z, x + 2, y + 2, z + d, Blocks.AIR);
	}

	/** Coche de adorno de 6x3 con el morro hacia +x. */
	protected void car(int x, int z, DyeColor c) {
		fill(x, 0, z, x + 5, 0, z + 2, color(c));
		for (int dz = 0; dz <= 2; dz += 2) { set(x + 1, 0, z + dz, color(DyeColor.BLACK)); set(x + 4, 0, z + dz, color(DyeColor.BLACK)); }
		fill(x + 1, 1, z, x + 3, 1, z + 2, Blocks.STAINED_GLASS.pick(DyeColor.LIGHT_GRAY));
		for (int dz = 0; dz <= 2; dz++) set(x + 4, 1, z + dz, stair(Blocks.CONCRETE_STAIRS.pick(c), Direction.WEST));
		fill(x + 1, 2, z, x + 3, 2, z + 2, Blocks.CONCRETE_SLAB.pick(c));
	}

	/** El mapa en juego se queda cargado entero: si se descargase, sus objetos parecerían recogidos y saldrían repetidos. */
	void hold(boolean on) { Game.hold(level, cx - halfX, -halfZ, cx + halfX, halfZ, on); }

	private void finish() {
		// Vallas, rejas y escaleras se conectan cuando ya está todo puesto
		for (BlockPos p : connect) {
			BlockState s = level.getBlockState(p), n = Block.updateFromNeighbourShapes(s, level, p);
			if (n != s && !n.isAir()) level.setBlock(p, n, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		List<Vec3> all = new ArrayList<>();
		for (int x = -halfX + 2; x <= halfX - 2; x += 2) for (int z = -halfZ + 2; z <= halfZ - 2; z += 2) {
			BlockPos p = at(x, 0, z);
			boolean floor = level.getBlockState(p.below()).isCollisionShapeFullBlock(level, p.below());
			if (floor && hidden(x, z) && level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()) all.add(new Vec3(p.getX() + .5, Y, p.getZ() + .5));
		}
		// Solo vale lo que está conectado andando con el resto del mapa: se queda la zona más grande
		Set<BlockPos> seen = new HashSet<>();
		for (Vec3 v : all) { BlockPos p = BlockPos.containing(v); if (seen.contains(p)) continue; Set<BlockPos> zone = walk(p); seen.addAll(zone); if (zone.size() > reached.size()) { reached.clear(); reached.addAll(zone); } }
		for (Vec3 v : all) if (reached.contains(BlockPos.containing(v))) spawns.add(v);
	}

	private double solid(BlockPos p) { if (level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return 0; var s = level.getBlockState(p).getCollisionShape(level, p); return s.isEmpty() ? 0 : s.max(Direction.Axis.Y); }
	private boolean stand(BlockPos p) { double under = solid(p.below()); return under > .4 && under <= 1 && solid(p) < .2 && solid(p.above()) == 0; }
	private Set<BlockPos> walk(BlockPos from) {
		Set<BlockPos> seen = new HashSet<>(); ArrayDeque<BlockPos> todo = new ArrayDeque<>();
		seen.add(from); todo.add(from);
		while (!todo.isEmpty()) {
			BlockPos p = todo.poll();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = p.relative(d);
				if (Math.abs(n.getX() - cx) >= halfX || Math.abs(n.getZ()) >= halfZ) continue;
				if (solid(p.above(2)) == 0 && stand(n.above())) { if (seen.add(n.above())) todo.add(n.above()); continue; }
				if (solid(n) >= .2 || solid(n.above()) > 0) continue;
				for (int i = 0; i < 4; i++) { BlockPos q = n.below(i); if (solid(q) >= .2) break; if (stand(q)) { if (seen.add(q)) todo.add(q); break; } }
			}
		}
		return seen;
	}
}
