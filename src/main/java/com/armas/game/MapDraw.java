package com.armas.game;

import com.armas.Net;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/** Dibuja el plano de un mapa visto desde arriba, con los colores de los mapas de Minecraft: un byte por bloque. */
final class MapDraw {
	/** top: altura desde la que se mira. Con cut, la planta se corta a la altura del pecho y así se ven las habitaciones bajo techo. */
	static Net.MapImage draw(ServerLevel level, String name, int x0, int z0, int w, int h, int top, boolean cut) {
		byte[] out = new byte[w * h];
		int[] north = new int[w];
		var p = new BlockPos.MutableBlockPos();
		for (int z = 0; z < h; z++) for (int x = 0; x < w; x++) {
			int y = cut ? top : Math.min(top, level.getChunk(x0 + x >> 4, z0 + z >> 4).getHeight(Heightmap.Types.WORLD_SURFACE, x0 + x, z0 + z));
			MapColor c = MapColor.NONE;
			for (; y > level.getMinY(); y--) {
				BlockState s = level.getBlockState(p.set(x0 + x, y, z0 + z));
				if (s.isAir() || s.is(Blocks.BARRIER)) continue;
				c = s.getMapColor(level, p);
				if (c != MapColor.NONE) break;
			}
			int d = z == 0 || c == MapColor.NONE ? 0 : y - north[x];
			var b = cut ? (y >= top ? MapColor.Brightness.HIGH : MapColor.Brightness.LOWEST) : d > 0 ? MapColor.Brightness.HIGH : d < 0 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
			out[z * w + x] = c == MapColor.NONE ? 0 : c.getPackedId(b);
			north[x] = y;
		}
		return new Net.MapImage(name, x0, z0, w, h, out);
	}
}
