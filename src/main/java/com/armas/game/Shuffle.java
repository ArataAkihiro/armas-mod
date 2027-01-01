package com.armas.game;

import com.armas.Armas;
import com.armas.Bots;
import com.armas.GunItem;
import com.armas.Inv;
import com.armas.Match;
import com.armas.Net;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Armas al azar: todos llevan siempre la misma, y cambia para todos a la vez cada medio minuto. */
public final class Shuffle extends Ffa {
	private static final int EVERY = 30 * 20;
	private static final String KNIVES = "cuchillos", BOMBS = "granadas";
	private final List<String> bag = new ArrayList<>();
	private String now = "", next = "";
	/** El arma ya montada, con los mismos accesorios para todos. */
	private ItemStack gun = ItemStack.EMPTY;
	private int changeAt, endAt, turns;

	Shuffle(MinecraftServer server) { super(server, "shuffle"); begin(); }

	// Consultas para las pruebas
	public String weapon() { return now; }
	public String upcoming() { return next; }
	public void hurry() { changeAt = server.getTickCount() + 61; }
	public void force(String id) { next = id; hurry(); }
	public void close() { endAt = server.getTickCount() + 1; }

	private void begin() { turns = 0; next = draw(); swap(); endAt = server.getTickCount() + Match.scale(8 * 60) * 20; }
	/** Se sacan de una bolsa: no se repite ninguna hasta que han salido todas. Una de cada cinco es especial. */
	private String draw() {
		if (++turns % 5 == 0) return List.of(KNIVES, BOMBS, "awm", "deagle").get(rnd.nextInt(4));
		if (bag.isEmpty()) { Armas.GUNS.forEach(g -> bag.add(g.stats.id())); Collections.shuffle(bag); }
		return bag.removeLast();
	}
	private void swap() { now = next; next = draw(); gun = Armas.ITEMS.get(now) instanceof GunItem ? gun(now, 4) : ItemStack.EMPTY; changeAt = server.getTickCount() + EVERY; }
	private static String name(String id) { return id.equals(KNIVES) ? "Solo cuchillos" : id.equals(BOMBS) ? "Solo granadas" : new ItemStack(Armas.ITEMS.get(id)).getHoverName().getString(); }

	@Override int target() { return Integer.MAX_VALUE; } // se juega a tiempo
	@Override boolean guns() { return false; }
	@Override public void streak(ServerPlayer p, int n) {}
	@Override public boolean mayTake(Player p, ItemStack s) { return !(s.getItem() instanceof GunItem) && !(s.getItem() instanceof com.armas.ThrowItem && now.equals(KNIVES)); }
	@Override void chosen(ServerPlayer p) { p.sendOverlayMessage(Component.literal("Aquí el arma la decide el azar")); }
	@Override void mapReady() { if (bag != null) begin(); }

	@Override void join(ServerPlayer p) { super.join(p); title(p, "Armas al azar", "Todos con la misma: " + name(now)); }
	@Override void equip(ServerPlayer p) {
		p.getInventory().clearContent(); extra(p);
		if (gun.isEmpty()) { if (now.equals(BOMBS)) p.getInventory().setItem(6, new ItemStack(Armas.ITEMS.get("granada"), 3)); Inv.select(p, now.equals(BOMBS) ? 6 : 5); return; }
		ItemStack s = gun.copy(); Inv.give(p, s); var ammo = Armas.ITEMS.get("ammo_" + ((GunItem) s.getItem()).stats.ammo());
		p.getInventory().setItem(9, new ItemStack(ammo, 99)); p.getInventory().setItem(10, new ItemStack(ammo, 99));
	}

	@Override void tick() {
		super.tick();
		if (restartAt >= 0) return;
		int t = server.getTickCount(), left = changeAt - t; var all = server.getPlayerList().getPlayers();
		if (left == 60 || left == 40 || left == 20) for (ServerPlayer p : all) { p.sendOverlayMessage(Component.literal(left / 20 + "...  Siguiente: " + name(next))); level.playSound(null, p.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, .5f, 1.6f); }
		if (left <= 0) {
			swap();
			for (ServerPlayer p : all) if (p.isAlive() && !p.isSpectator()) { p.stopUsingItem(); equip(p); title(p, "", name(now)); level.playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, .8f, 1); }
		}
		if (now.equals(BOMBS) && t % 50 == 0) for (ServerPlayer p : all) if (p.isAlive() && !p.isSpectator()) { ItemStack s = p.getInventory().getItem(6); if (s.isEmpty()) p.getInventory().setItem(6, new ItemStack(Armas.ITEMS.get("granada"))); else if (s.is(Armas.ITEMS.get("granada")) && s.getCount() < 3) s.grow(1); }
		if (t >= endAt) { finish(all.stream().max(Comparator.comparingInt(p -> kills.getOrDefault(p.getUUID(), 0))).map(p -> p.getScoreboardName()).orElse("nadie")); return; }
		if (t % 10 == 0) for (ServerPlayer p : all) send(p, new Net.Status(0, 0, Math.max(0, endAt - t) / 20, -1, name(now) + " · cambia en " + Math.max(0, left + 19) / 20));
	}
	@Override void board() {
		if (bag == null) return;
		var l = new ArrayList<>(server.getPlayerList().getPlayers().stream().filter(p -> kills.containsKey(p.getUUID())).toList()); l.sort(Comparator.comparingInt(p -> -kills.get(p.getUUID())));
		sendBoard("ARMAS AL AZAR", l.stream().limit(8).map(p -> kills.get(p.getUUID()) + "  " + p.getScoreboardName()).toList());
	}
}
