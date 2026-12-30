package com.armas.game;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.Net;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/** Partida de todos contra todos. Alterna rondas normales y carrera de armas. */
public final class Game {
	/** Las partidas viven en mundos con este prefijo; cualquier otro mundo no se toca. */
	public static final String PREFIX = "armas-partida-";
	private static final int TARGET = 20, BOTS = 6;
	private static final String[] RACE = {"p92", "uzi", "s1897", "ump45", "akm", "p90", "m416", "s12k", "mini14", "beryl", "m249", "slr", "kar98k", "deagle", "r1895"};
	private static Game current;

	private final MinecraftServer server;
	private final ServerLevel level;
	private final Arena arena;
	private final RandomSource rnd = RandomSource.create();
	private final Map<UUID, Integer> kills = new HashMap<>();
	private final Map<UUID, Integer> lastHurt = new HashMap<>();
	private final List<Husk> bots = new ArrayList<>();
	private boolean race;
	private int restartAt = -1;

	private Game(MinecraftServer server) {
		this.server = server;
		this.level = server.overworld();
		GameRules r = level.getGameRules();
		for (var rule : List.of(GameRules.ADVANCE_TIME, GameRules.ADVANCE_WEATHER, GameRules.SPAWN_MOBS, GameRules.SPAWN_MONSTERS, GameRules.SPAWN_PATROLS, GameRules.SPAWN_PHANTOMS,
			GameRules.SPAWN_WANDERING_TRADERS, GameRules.NATURAL_HEALTH_REGENERATION, GameRules.SHOW_ADVANCEMENT_MESSAGES, GameRules.MOB_DROPS, GameRules.MOB_GRIEFING, GameRules.LOCATOR_BAR)) r.set(rule, false, server);
		for (var rule : List.of(GameRules.IMMEDIATE_RESPAWN, GameRules.KEEP_INVENTORY, GameRules.LIMITED_CRAFTING)) r.set(rule, true, server);
		server.clockManager().setTotalTicks(server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD), 6000);
		this.arena = Arena.build(level, rnd);
	}

	public static boolean active() { return current != null; }

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(s -> { if (s.getWorldData().getLevelName().startsWith(PREFIX)) current = new Game(s); });
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> current = null);
		ServerTickEvents.END_SERVER_TICK.register(s -> { if (current != null) current.tick(); });
		ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> { if (current != null) current.join(h.player); });
		ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> { if (current != null) { current.kills.remove(h.player.getUUID()); current.board(); } });
		ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> { if (current != null) current.spawn(p); });
		ServerLivingEntityEvents.AFTER_DEATH.register((e, src) -> { if (current != null) current.death(e, src.getEntity() instanceof ServerPlayer k ? k : null); });
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, src, amount) -> {
			if (current == null || !(e instanceof ServerPlayer p)) return true;
			if (current.restartAt >= 0 || p.tickCount < 40) return false; // 2 s de protección al aparecer
			current.lastHurt.put(p.getUUID(), current.server.getTickCount());
			return true;
		});
	}

	private void join(ServerPlayer p) {
		kills.put(p.getUUID(), 0);
		p.setGameMode(GameType.ADVENTURE);
		spawn(p);
		title(p, race ? "Carrera de armas" : "Todos contra todos", race ? "Cada baja te da otra arma" : "Gana quien llegue a " + TARGET);
		board();
	}

	private Vec3 spawnPoint(LivingEntity who) {
		// De 16 puntos al azar, el que deje al rival más cercano a unos 32 bloques: ni encima ni en la otra punta
		Vec3 best = arena.spawns.getFirst();
		double bestD = Double.MAX_VALUE;
		for (int i = 0; i < 16; i++) {
			Vec3 c = arena.spawns.get(rnd.nextInt(arena.spawns.size()));
			double d = 1e9;
			for (ServerPlayer o : server.getPlayerList().getPlayers()) if (o != who && o.isAlive()) d = Math.min(d, o.position().distanceToSqr(c));
			double score = Math.abs(Math.sqrt(d) - 32);
			if (score < bestD) { bestD = score; best = c; }
		}
		return best;
	}

	private void spawn(ServerPlayer p) {
		Vec3 at = spawnPoint(p);
		p.teleportTo(at.x, at.y, at.z);
		p.setHealth(p.getMaxHealth());
		equip(p);
	}

	private void equip(ServerPlayer p) {
		p.getInventory().clearContent();
		if (race) {
			give(p, 0, RACE[Math.min(kills.getOrDefault(p.getUUID(), 0), RACE.length - 1)]);
		} else {
			List<GunItem> main = Armas.GUNS.stream().filter(g -> !g.stats.cls().equals("pistol")).toList();
			List<GunItem> side = Armas.GUNS.stream().filter(g -> g.stats.cls().equals("pistol")).toList();
			give(p, 0, main.get(rnd.nextInt(main.size())).stats.id());
			give(p, 1, side.get(rnd.nextInt(side.size())).stats.id());
		}
		p.getInventory().setSelectedSlot(0);
	}

	private void give(ServerPlayer p, int slot, String id) {
		GunItem gun = (GunItem) Armas.ITEMS.get(id);
		ItemStack s = Armas.loaded(gun);
		Map<Character, List<String>> options = Map.of('S', gun.stats.cls().equals("sr") ? List.of("x4", "x8") : gun.stats.cls().equals("dmr") ? List.of("x2", "x4") : List.of("reddot", "holo", "x2"),
			'M', List.of("silencer", "compensator", "flashhider"), 'G', List.of("vertical", "angled"), 'C', List.of("extmag", "quickmag"), 'K', List.of("tacstock"));
		for (char c : gun.stats.slots().toCharArray()) if (rnd.nextInt(10) < (c == 'S' ? 8 : 5)) {
			List<String> o = options.get(c);
			GunItem.setAttachment(s, c, o.get(rnd.nextInt(o.size())));
		}
		s.set(Armas.AMMO, gun.magSize(s));
		p.getInventory().setItem(slot, s);
		p.getInventory().setItem(9 + slot, new ItemStack(Armas.ITEMS.get("ammo_" + gun.stats.ammo()), 99));
		p.getInventory().setItem(18 + slot, new ItemStack(Armas.ITEMS.get("ammo_" + gun.stats.ammo()), 99));
	}

	private void death(LivingEntity victim, ServerPlayer killer) {
		boolean counts = victim instanceof ServerPlayer || victim instanceof Husk h && bots.contains(h);
		if (!counts || killer == null || killer == victim || restartAt >= 0) return;
		int k = kills.merge(killer.getUUID(), 1, Integer::sum);
		killer.heal(6);
		if (k >= (race ? RACE.length : TARGET)) {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) title(p, "¡Gana " + killer.getScoreboardName() + "!", "Siguiente: " + (race ? "todos contra todos" : "carrera de armas"));
			restartAt = server.getTickCount() + 160;
		} else if (race) equip(killer);
		board();
	}

	private void tick() {
		int now = server.getTickCount();
		var players = server.getPlayerList().getPlayers();
		if (restartAt >= 0 && now >= restartAt) {
			restartAt = -1;
			race = !race;
			for (ServerPlayer p : players) { kills.put(p.getUUID(), 0); if (p.isAlive()) spawn(p); }
			board();
		}
		for (ServerPlayer p : players) {
			p.getFoodData().setFoodLevel(18); // permite correr sin hambre
			p.getFoodData().setSaturation(0);
			p.removeEffect(net.minecraft.world.effect.MobEffects.HUNGER);
			if (p.isAlive() && now % 10 == 0 && now - lastHurt.getOrDefault(p.getUUID(), -200) > 100) p.heal(1);
			if (p.isAlive() && p.getY() < Arena.Y - 12) p.teleportTo(0.5, Arena.Y + 11, 0.5);
		}
		// Si estás solo hay zombies para practicar; al entrar alguien desaparecen
		if (now % 40 != 0) return;
		bots.removeIf(b -> !b.isAlive());
		if (players.size() == 1 && bots.size() < BOTS) {
			Husk h = EntityTypes.HUSK.create(level, EntitySpawnReason.EVENT);
			if (h == null) return;
			Vec3 at = spawnPoint(h);
			h.snapTo(at.x, at.y, at.z, 0, 0);
			h.setPersistenceRequired();
			h.setTarget(players.getFirst());
			level.addFreshEntity(h);
			bots.add(h);
		} else if (players.size() != 1) { bots.forEach(b -> b.discard()); bots.clear(); }
	}

	private void board() {
		var players = new ArrayList<>(server.getPlayerList().getPlayers());
		players.removeIf(p -> !kills.containsKey(p.getUUID()));
		players.sort(Comparator.comparingInt(p -> -kills.get(p.getUUID())));
		var msg = new Net.Board(race ? "CARRERA DE ARMAS" : "TODOS CONTRA TODOS", players.stream().limit(8).map(p -> kills.get(p.getUUID()) + "  " + p.getScoreboardName()).toList());
		for (ServerPlayer p : players) if (ServerPlayNetworking.canSend(p, Net.Board.TYPE)) ServerPlayNetworking.send(p, msg);
	}

	private static void title(ServerPlayer p, String a, String b) {
		p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(Component.literal(b)));
		p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(Component.literal(a)));
	}
}
