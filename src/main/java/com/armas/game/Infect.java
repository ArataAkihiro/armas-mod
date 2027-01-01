package com.armas.game;

import com.armas.Armas;
import com.armas.Bots;
import com.armas.GunItem;
import com.armas.Inv;
import com.armas.Match;
import com.armas.Net;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Infectados: quien cae se pasa al otro bando. Los supervivientes tienen balas contadas; los infectados, velocidad y cuchillo. */
public final class Infect extends Ffa {
	private static final int PREP = 15 * 20, OVER = 6 * 20;
	private enum Phase { PREP, HUNT, OVER }
	private Phase phase = Phase.PREP;
	private int round = 1, until;
	private final Set<UUID> sick = new HashSet<>(), first = new HashSet<>();
	/** Quienes ya empezaron una ronda infectados: que le toque a otro. */
	private final Set<UUID> had = new HashSet<>();

	Infect(MinecraftServer server) { super(server, "infect"); until = server.getTickCount() + PREP; }

	// Consultas para las pruebas
	public String phase() { return phase.name(); }
	public int round() { return round; }
	public boolean sick(ServerPlayer p) { return sick.contains(p.getUUID()); }
	public void hurry() { until = server.getTickCount() + 1; }
	private int rounds() { return Match.length == 0 ? 2 : Match.length == 2 ? 5 : 3; }
	private List<ServerPlayer> all() { return server.getPlayerList().getPlayers(); }
	private List<ServerPlayer> healthy() { return all().stream().filter(p -> !sick(p)).toList(); }

	// Los infectados son el bando 0 (rojo)
	@Override public int side(ServerPlayer p) { return sick != null && sick(p) ? 0 : 1; }
	@Override public boolean home(ServerPlayer p, Vec3 at) { return true; }
	@Override ServerPlayer spare() { return Bots.all().stream().max(Comparator.comparingInt(b -> sick(b) ? 0 : 1)).orElse(null); }
	@Override public void streak(ServerPlayer p, int n) {}
	@Override boolean fits() { return phase != Phase.HUNT || people().size() + Bots.count() < 2; }
	@Override java.util.function.Consumer<ServerPlayer> memory(ServerPlayer p) { int k = kills.getOrDefault(p.getUUID(), 0); boolean was = sick(p); return q -> { kills.put(q.getUUID(), k); if (phase == Phase.HUNT && !was) { sick.remove(q.getUUID()); hideName(q); equip(q); } board(); }; }
	@Override boolean allowDamage(ServerPlayer p, ServerPlayer by) { return super.allowDamage(p, by) && phase == Phase.HUNT; }
	@Override public boolean mayTake(Player p, ItemStack s) { return !sick.contains(p.getUUID()); }
	@Override public boolean refills(ServerPlayer b) { return false; }

	@Override void join(ServerPlayer p) {
		if (phase == Phase.HUNT) { sick.add(p.getUUID()); hideName(p); } // quien llega tarde entra infectado
		super.join(p);
		title(p, "Infectados", sick(p) ? "Alcanza a los supervivientes" : "Aguanta sin que te toquen");
	}
	@Override void leave(ServerPlayer p) { sick.remove(p.getUUID()); first.remove(p.getUUID()); super.leave(p); }

	@Override void equip(ServerPlayer p) {
		body(p, .1, .42, 20, 3);
		p.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY); p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
		if (!sick(p)) {
			super.equip(p);
			// Balas contadas: tres cargadores para el arma principal y cuatro para la pistola. Por el suelo hay más
			var inv = p.getInventory(); for (int i = 9; i < 36; i++) inv.setItem(i, ItemStack.EMPTY);
			for (int s : new int[] {0, 2}) if (inv.getItem(s).getItem() instanceof GunItem g) inv.setItem(9 + s, new ItemStack(Armas.ITEMS.get("ammo_" + g.stats.ammo()), Math.min(99, g.magSize(inv.getItem(s)) * (s == 0 ? 3 : 4))));
			return;
		}
		boolean alpha = first.contains(p.getUUID());
		p.getInventory().clearContent(); extra(p);
		p.setItemSlot(EquipmentSlot.HEAD, plain(new ItemStack(Items.ZOMBIE_HEAD)));
		ItemStack rag = plain(new ItemStack(Items.LEATHER_CHESTPLATE)); rag.set(DataComponents.DYED_COLOR, new DyedItemColor(alpha ? 0x8A1F1F : 0x4C6B2F)); p.setItemSlot(EquipmentSlot.CHEST, rag);
		body(p, alpha ? .132 : .126, .52, alpha ? 40 : 20, 9); p.setHealth(p.getMaxHealth()); Inv.select(p, 5);
	}
	/** Solo adorno: no protege. */
	private static ItemStack plain(ItemStack s) { s.set(DataComponents.ATTRIBUTE_MODIFIERS, net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY); return s; }
	private static void body(ServerPlayer p, double speed, double jump, double life, double fall) {
		p.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed); p.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(jump); p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(life); p.getAttribute(Attributes.SAFE_FALL_DISTANCE).setBaseValue(fall);
		if (p.getHealth() > life) p.setHealth((float) life);
	}
	@Override void stop() { for (ServerPlayer p : all()) { body(p, .1, .42, 20, 3); p.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY); p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY); } super.stop(); }

	private void turn(ServerPlayer p, boolean alpha) {
		if (!sick.add(p.getUUID())) return;
		if (alpha) { first.add(p.getUUID()); had.add(p.getUUID()); }
		hideName(p); if (Bots.is(p)) Bots.mind(p).forget();
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.ITEM_SLIME, p.getX(), p.getY() + 1, p.getZ(), 40, .4, .7, .4, .1);
		level.playSound(null, p.blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.PLAYERS, 1.2f, 1.3f);
	}
	@Override void death(LivingEntity victim, ServerPlayer killer) {
		boolean fell = victim instanceof ServerPlayer v && phase == Phase.HUNT && restartAt < 0 && !sick(v);
		super.death(victim, killer);
		if (!fell) return;
		ServerPlayer v = (ServerPlayer) victim; turn(v, false);
		if (killer != null && killer != v) kills.merge(killer.getUUID(), 2, Integer::sum); // contagiar vale tres
		int left = healthy().size();
		for (ServerPlayer p : all()) title(p, "", left == 0 ? "No queda nadie" : left == 1 ? "¡Solo queda uno!" : v.getScoreboardName() + " infectado");
		if (left == 0) end("Los infectados se imponen");
		board();
	}

	private void end(String why) {
		if (phase == Phase.OVER) return;
		phase = Phase.OVER; until = server.getTickCount() + OVER;
		for (ServerPlayer p : all()) { title(p, "Fin", why + " · ronda " + round + " de " + rounds()); level.playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, .6f, 1.2f); }
	}
	private void fresh() {
		phase = Phase.PREP; until = server.getTickCount() + PREP; sick.clear(); first.clear(); cams.clear();
		for (ServerPlayer p : all()) { hideName(p); if (Bots.is(p)) Bots.mind(p).forget(); p.setCamera(p); if (p.isSpectator()) p.setGameMode(GameType.ADVENTURE); if (p.isAlive()) spawn(p); title(p, "Ronda " + round, "Coge sitio: alguien va a caer infectado"); }
		scatter(); board();
	}
	@Override void mapReady() { if (sick == null) return; round = 1; had.clear(); phase = Phase.PREP; until = server.getTickCount() + PREP; sick.clear(); first.clear(); for (ServerPlayer p : all()) hideName(p); }

	@Override void tick() {
		super.tick();
		int now = server.getTickCount(), left = until - now;
		if (restartAt >= 0) return;
		switch (phase) {
			case PREP -> {
				if (left > 0) { if (left <= 100 && left % 20 == 0) for (ServerPlayer p : all()) p.sendOverlayMessage(Component.literal("Infección en " + left / 20)); break; }
				var pool = new ArrayList<>(all().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList()); if (pool.size() < 2) { until = now + 100; break; }
				java.util.Collections.shuffle(pool); pool.sort(Comparator.comparingInt(p -> had.contains(p.getUUID()) ? 1 : 0));
				phase = Phase.HUNT; until = now + Match.scale(180) * 20;
				for (ServerPlayer p : pool.subList(0, Math.max(1, Math.round(pool.size() / 5f)))) { turn(p, true); equip(p); }
				for (ServerPlayer p : all()) title(p, sick(p) ? "¡Infectado!" : "Ha empezado", sick(p) ? "Alcánzalos a cuchillo: corres más" : "No dejes que te toquen");
			}
			case HUNT -> {
				if (healthy().isEmpty()) end("Los infectados se imponen");
				else if (left <= 0) { for (ServerPlayer p : healthy()) kills.merge(p.getUUID(), 5, Integer::sum); end("Los supervivientes aguantan"); }
				else if (sick.isEmpty()) { ServerPlayer p = healthy().get(rnd.nextInt(healthy().size())); turn(p, true); equip(p); title(p, "¡Infectado!", "Te ha tocado"); }
			}
			case OVER -> { if (left <= 0) { if (++round > rounds()) { round = rounds(); finish(all().stream().max(Comparator.comparingInt(p -> kills.getOrDefault(p.getUUID(), 0))).map(p -> p.getScoreboardName()).orElse("nadie")); } else fresh(); } }
		}
		if (now % 10 == 0) for (ServerPlayer p : all()) send(p, new Net.Status(sick.size(), healthy().size(), Math.max(0, left / 20), side(p), phase == Phase.PREP ? "Ronda " + round + " de " + rounds() + " · preparaos" : sick(p) ? "Eres un infectado" : "Eres un superviviente"));
	}
	/** Al último no le vale esconderse: en los 30 segundos finales los infectados lo ven. */
	@Override List<Net.Pin> pins(ServerPlayer p) {
		if (phase != Phase.HUNT || !sick(p) || until - server.getTickCount() > 600 || healthy().size() != 1) return List.of();
		ServerPlayer o = healthy().getFirst(); return List.of(new Net.Pin(Net.PIN_ENEMY, -1, (float) o.getX(), (float) o.getY() + 2.2f, (float) o.getZ(), 0, "El último"));
	}

	@Override public Vec3 goal(ServerPlayer b, Bots.Mind m) {
		if (sick(b)) { var f = healthy().stream().filter(p -> p.isAlive()).min(Comparator.comparingDouble(p -> p.distanceTo(b) + rnd.nextInt(30))).orElse(null); if (f == null) return null; var near = com.armas.Nav.of(level).around(f.position(), 6); return near.isEmpty() ? f.position() : Vec3.atBottomCenterOf(near.get(rnd.nextInt(near.size()))); }
		// Los supervivientes suben a sitios altos o se juntan
		if (!arena.musts.isEmpty() && rnd.nextInt(3) > 0) return Vec3.atBottomCenterOf(arena.musts.get(rnd.nextInt(arena.musts.size())));
		return super.goal(b, m);
	}
	@Override public boolean wait(ServerPlayer b, Bots.Mind m) { return !sick(b) && rnd.nextInt(400) > 0; }

	@Override void board() {
		if (sick == null) return;
		var l = new ArrayList<>(all().stream().filter(p -> kills.containsKey(p.getUUID())).toList()); l.sort(Comparator.comparingInt(p -> -kills.get(p.getUUID())));
		sendBoard("INFECTADOS", l.stream().limit(8).map(p -> kills.get(p.getUUID()) + "  " + p.getScoreboardName() + (sick(p) ? " · rojo" : " · azul")).toList());
	}
}
