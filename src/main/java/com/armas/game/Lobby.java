package com.armas.game;

import com.armas.Armas;
import com.armas.AttachmentItem;
import com.armas.GunItem;
import com.armas.Net;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Sala de espera con campo de tiro. El anfitrión elige desde aquí el modo. */
public final class Lobby extends Game {
	private static final int Y = 64, X = 15, BACK = 14, END = -48;
	private static final int[] ROWS = {-14, -26, -42}, LANES = {-9, 0, 9};
	private final List<Husk> targets = new ArrayList<>();

	Lobby(MinecraftServer server) {
		super(server, "lobby");
		map("lobby", () -> { build(); return this; });
		drawMap();
		for (int i = 0; i < 9; i++) targets.add(null);
	}

	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) { for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) level.setBlock(new BlockPos(x, Y + y, z), b.defaultBlockState(), 18); }
	private static Block color(DyeColor c) { return Blocks.CONCRETE.pick(c); }

	private void build() {
		fill(-X, -1, END, X, -1, -5, Blocks.SMOOTH_STONE);
		fill(-X, -1, -4, X, -1, BACK, Blocks.SPRUCE_PLANKS);
		for (int z : ROWS) fill(-X, -1, z, X, -1, z, color(DyeColor.YELLOW));
		// Paredes, fondo del campo de tiro y barrera por encima
		fill(-X - 1, -1, END - 1, -X - 1, 5, BACK + 1, Blocks.STONE_BRICKS); fill(X + 1, -1, END - 1, X + 1, 5, BACK + 1, Blocks.STONE_BRICKS);
		fill(-X, -1, BACK + 1, X, 5, BACK + 1, Blocks.STONE_BRICKS); fill(-X, -1, END - 1, X, 5, END - 1, Blocks.HAY_BLOCK);
		fill(-X - 1, 6, END - 1, -X - 1, 14, BACK + 1, Blocks.BARRIER); fill(X + 1, 6, END - 1, X + 1, 14, BACK + 1, Blocks.BARRIER);
		fill(-X, 6, BACK + 1, X, 14, BACK + 1, Blocks.BARRIER); fill(-X, 6, END - 1, X, 14, END - 1, Blocks.BARRIER);
		// Sala: techo con luces, columnas y mostrador
		fill(-X, 5, -4, X, 5, BACK, Blocks.DARK_OAK_PLANKS);
		for (int x = -12; x <= 12; x += 6) for (int z = -1; z <= BACK - 3; z += 5) fill(x, 5, z, x, 5, z, Blocks.SEA_LANTERN);
		for (int x = -X; x <= X; x += 10) fill(x, 0, -4, x, 4, -4, Blocks.STRIPPED_SPRUCE_LOG);
		for (int x = -X + 1; x < X; x++) if (Math.floorMod(x + X, 10) > 1 && Math.floorMod(x + X, 10) < 9) fill(x, 0, -4, x, 0, -4, Blocks.POLISHED_ANDESITE);
		for (int x : new int[] {-4, 5}) fill(x, 0, END, x, 1, -7, Blocks.SANDSTONE); // separadores bajos entre calles
		// Alfombra central y bancos
		fill(-3, -1, 3, 3, -1, 9, color(DyeColor.ORANGE)); fill(-2, -1, 4, 2, -1, 8, color(DyeColor.BLACK));
		for (int x : new int[] {-10, 8}) fill(x, 0, 10, x + 2, 0, 10, Blocks.SPRUCE_PLANKS);
		// Expositor de armas en la pared del fondo
		String[] show = {"akm", "m416", "awm", "p90", "s12k", "m249", "kar98k", "groza", "vector", "slr", "dbs", "deagle"};
		fill(-13, 1, BACK, 13, 3, BACK, color(DyeColor.GRAY));
		for (int i = 0; i < show.length; i++) {
			ItemFrame f = new ItemFrame(level, new BlockPos(-11 + i % 6 * 4 + (i >= 6 ? 1 : 0), Y + (i >= 6 ? 1 : 3), BACK - 1), Direction.NORTH);
			f.setItem(Armas.loaded((GunItem) Armas.ITEMS.get(show[i])), false);
			level.addFreshEntity(f);
		}
	}

	// Para las pruebas
	public List<Husk> targets() { return targets; }

	@Override void join(ServerPlayer p) { spawn(p); title(p, "Lobby", host(p) ? "Pulsa N para elegir modo" : "El anfitrión elige el modo"); }
	@Override void leave(ServerPlayer p) {}
	@Override void death(LivingEntity victim, ServerPlayer killer) {}
	@Override boolean showNames() { return true; }
	@Override boolean allowDamage(ServerPlayer p, ServerPlayer attacker) { return false; }

	@Override void spawn(ServerPlayer p) {
		p.setGameMode(GameType.ADVENTURE);
		put(p, rnd.nextInt(7) - 2.5, Y, rnd.nextInt(5) + 4.5);
		p.setHealth(p.getMaxHealth());
		equip(p);
	}

	private void equip(ServerPlayer p) {
		var inv = p.getInventory();
		inv.clearContent();
		Net.Loadout c = loadout(p);
		String[] ids = {c.main().isEmpty() ? "m416" : c.main(), c.side().isEmpty() ? "p1911" : c.side()};
		for (int i = 0; i < 2; i++) {
			GunItem g = (GunItem) Armas.ITEMS.get(ids[i]);
			inv.setItem(i * 2, Armas.loaded(g));
			inv.setItem(9 + i, new ItemStack(Armas.ITEMS.get("ammo_" + g.stats.ammo()), 99));
		}
		extra(p, "granada", "humo", "aturdidora");
		inv.setItem(26, new ItemStack(Armas.ITEMS.get("molotov")));
		int slot = 11;
		for (Item a : Armas.ITEMS.values()) if (a instanceof AttachmentItem) inv.setItem(slot++, new ItemStack(a)); // aquí se prueba todo
		com.armas.Inv.select(p, 0);
	}

	@Override void chosen(ServerPlayer p) { equip(p); }

	@Override Net.MapImage drawMap() { return map("plano-lobby", () -> MapDraw.draw(level, "Campo de tiro", -X - 2, END - 2, 2 * X + 5, BACK - END + 5, Y + 1, true)); }
	@Override List<ServerPlayer> mates(ServerPlayer p) { return server.getPlayerList().getPlayers(); }

	@Override void tick() {
		int now = server.getTickCount();
		for (int i = 0; i < 9; i++) {
			Husk h = targets.get(i);
			double x = LANES[i % 3] + .5, z = ROWS[i / 3] + .5;
			if (h == null || h.isRemoved() || !h.isAlive()) {
				if (now % 40 != 0) continue;
				h = EntityTypes.HUSK.create(level, EntitySpawnReason.EVENT);
				if (h == null) continue;
				h.snapTo(x, Y, z, 0, 0);
				h.setNoAi(true); h.setBaby(false); h.setSilent(true); h.setPersistenceRequired();
				level.addFreshEntity(h);
				targets.set(i, h);
			} else if (i / 3 == 1) h.snapTo(x + Math.sin(now / 25.0 + i) * 3, Y, z, 0, 0); // la fila del medio se mueve
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.isAlive() && p.getY() < Y - 6) spawn(p);
			if (now % 200 == 0) for (int i = 6; i < 9; i++) if (p.getInventory().getItem(i).isEmpty()) { String[] g = {"granada", "humo", "aturdidora"}; p.getInventory().setItem(i, new ItemStack(Armas.ITEMS.get(g[i - 6]), 2)); }
			if (now % 40 == 0) for (int i = 9; i < 11; i++) if (p.getInventory().getItem(i).getCount() > 0) p.getInventory().getItem(i).setCount(99);
		}
		if (now % 20 == 0) sendBoard(LOBBY_TITLE, server.getPlayerList().getPlayers().stream().limit(10).map(p -> p.getScoreboardName() + (host(p) ? " (anfitrión)" : "")).toList());
	}
}
