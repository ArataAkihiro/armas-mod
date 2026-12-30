package com.armas.game;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.HealItem;
import com.armas.Net;
import com.armas.Combat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

/** Lo común a todos los modos: reglas, vida, marcador y eventos. */
public abstract class Game {
	/** Las partidas viven en mundos "armas-partida-modo-fecha"; cualquier otro mundo no se toca. */
	public static final String PREFIX = "armas-partida-";
	public static final String FFA_TITLE = "TODOS CONTRA TODOS";
	public static final String LOBBY_TITLE = "LOBBY";
	private static final Set<String> MODES = Set.of("lobby", "ffa", "race", "zombies", "royale");
	/** Mapas ya construidos y armas elegidas: se conservan al cambiar de modo. */
	private static final Map<String, Object> MAPS = new HashMap<>();
	private static final Map<UUID, Net.Loadout> LOADOUTS = new HashMap<>();
	private static String next;
	private static int nextAt;
	private static Game current;

	protected final MinecraftServer server;
	protected final ServerLevel level;
	protected final RandomSource rnd = RandomSource.create();
	private final Map<UUID, Integer> lastHurt = new HashMap<>();

	Game(MinecraftServer server, String dimension) {
		this.server = server;
		ServerLevel own = server.getLevel(ResourceKey.create(Registries.DIMENSION, Armas.id(dimension)));
		this.level = own != null ? own : server.overworld(); // el lobby usa el mundo principal
		server.setRespawnData(LevelData.RespawnData.of(level.dimension(), new BlockPos(0, 70, 0), 0, 0));
		GameRules r = level.getGameRules();
		for (var rule : List.of(GameRules.ADVANCE_TIME, GameRules.ADVANCE_WEATHER, GameRules.SPAWN_MOBS, GameRules.SPAWN_MONSTERS, GameRules.SPAWN_PATROLS, GameRules.SPAWN_PHANTOMS,
			GameRules.SPAWN_WANDERING_TRADERS, GameRules.NATURAL_HEALTH_REGENERATION, GameRules.SHOW_ADVANCEMENT_MESSAGES, GameRules.SHOW_DEATH_MESSAGES, GameRules.MOB_DROPS, GameRules.MOB_GRIEFING, GameRules.LOCATOR_BAR)) r.set(rule, false, server);
		for (var rule : List.of(GameRules.IMMEDIATE_RESPAWN, GameRules.KEEP_INVENTORY, GameRules.LIMITED_CRAFTING)) r.set(rule, true, server);
		r.set(GameRules.RANDOM_TICK_SPEED, 0, server); // nada crece ni se marchita: menos carga
		time(6000);
	}

	abstract void join(ServerPlayer p);
	abstract void leave(ServerPlayer p);
	abstract void spawn(ServerPlayer p);
	abstract void death(LivingEntity victim, ServerPlayer killer);
	abstract void tick();
	boolean allowDamage(ServerPlayer p, ServerPlayer attacker) { return true; }
	void damaged(LivingEntity victim, ServerPlayer attacker) {}
	/** El jugador acaba de elegir armas en el menú. */
	void chosen(ServerPlayer p) {}

	public void choose(ServerPlayer p, Net.Loadout c) {
		if (!valid(c.main(), false) || !valid(c.side(), true)) return;
		LOADOUTS.put(p.getUUID(), c);
		if (p.isAlive()) chosen(p);
	}
	private static boolean valid(String id, boolean pistol) { return id.isEmpty() || Armas.ITEMS.get(id) instanceof GunItem g && g.stats.cls().equals("pistol") == pistol; }
	static Net.Loadout loadout(ServerPlayer p) { return LOADOUTS.getOrDefault(p.getUUID(), new Net.Loadout("", "")); }

	// ---- cambio de modo ----
	private static Game create(MinecraftServer s, String mode) {
		return switch (mode) { case "ffa" -> new Ffa(s, false); case "race" -> new Ffa(s, true); case "zombies" -> new Zombies(s); case "royale" -> new Royale(s); default -> new Lobby(s); };
	}

	boolean host(ServerPlayer p) { return server.isSingleplayerOwner(p.nameAndId()); }

	/** Solo el anfitrión puede cambiar de modo. */
	public static boolean request(ServerPlayer p, String mode) {
		if (current == null || !MODES.contains(mode) || !current.host(p)) return false;
		change(mode);
		return true;
	}

	static void change(String mode) {
		if (next != null) return;
		next = mode;
		nextAt = current.server.getTickCount() + 10; // da tiempo a que se vea el aviso antes de construir el mapa
		for (ServerPlayer p : current.server.getPlayerList().getPlayers()) title(p, "", "Preparando " + switch (mode) { case "ffa" -> "todos contra todos"; case "race" -> "carrera de armas"; case "zombies" -> "zombies"; case "royale" -> "battle royale"; default -> "el lobby"; } + "...");
	}

	private static void applyChange(MinecraftServer s) {
		var players = List.copyOf(s.getPlayerList().getPlayers());
		if (s.getTickCount() < nextAt || players.stream().anyMatch(p -> !p.isAlive()) && s.getTickCount() < nextAt + 100) return;
		String mode = next;
		next = null;
		current.stop();
		Combat.clear();
		List<Entity> left = new ArrayList<>();
		current.level.getAllEntities().forEach(e -> { if (!(e instanceof Player) && !(e instanceof ItemFrame)) left.add(e); });
		left.forEach(e -> e.discard());
		current = create(s, mode);
		for (ServerPlayer p : players) {
			p.stopFallFlying(); p.stopUsingItem(); p.removeAllEffects(); p.clearFire();
			p.getInventory().clearContent();
			p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20); p.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.1);
			p.setDeltaMovement(0, 0, 0); p.fallDistance = 0;
			current.hideName(p);
			current.join(p);
		}
		if (current instanceof Royale r) r.begin();
	}

	/** Limpieza propia del modo antes de pasar a otro. */
	void stop() {}

	/** Coloca al jugador en el espacio de este modo, venga de donde venga. */
	void put(ServerPlayer p, double x, double y, double z) {
		if (p.level() == level) p.teleportTo(x, y, z); else p.teleportTo(level, x, y, z, Set.of(), p.getYRot(), p.getXRot(), true);
	}

	@SuppressWarnings("unchecked")
	static <T> T map(String key, Supplier<T> build) {
		Object m = MAPS.get(key);
		if (m == null) MAPS.put(key, m = build.get());
		return (T) m;
	}

	/** Clic derecho en un bloque o marco. Devuelve true si el modo lo ha usado. */
	boolean use(ServerPlayer p, BlockPos pos) { return false; }

	public static boolean active() { return current != null; }
	public static Game current() { return current; }

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			String name = s.getWorldData().getLevelName();
			if (name.startsWith(PREFIX)) current = create(s, name.substring(PREFIX.length()).split("-")[0]);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> { current = null; next = null; MAPS.clear(); LOADOUTS.clear(); });
		ServerTickEvents.END_SERVER_TICK.register(s -> { if (current != null) { if (next != null) applyChange(s); current.upkeep(); current.tick(); } });
		ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> { if (current != null) { current.hideName(h.player); current.join(h.player); } });
		ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> { if (current != null) current.leave(h.player); });
		ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> { if (current != null) current.spawn(p); });
		ServerLivingEntityEvents.AFTER_DEATH.register((e, src) -> { if (current != null) { if (e instanceof ServerPlayer v) current.feed(v, src); current.death(e, player(src)); } });
		ServerLivingEntityEvents.AFTER_DAMAGE.register((e, src, base, taken, blocked) -> { if (current == null) return; current.damaged(e, player(src)); if (e instanceof ServerPlayer p && src.getEntity() != null && ServerPlayNetworking.canSend(p, Net.Hurt.TYPE)) ServerPlayNetworking.send(p, new Net.Hurt(src.getEntity().getX(), src.getEntity().getZ())); });
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, src, amount) -> {
			if (current == null || !(e instanceof ServerPlayer p)) return true;
			if (p.tickCount < 40 || !current.allowDamage(p, player(src))) return false; // 2 s de protección al aparecer
			current.lastHurt.put(p.getUUID(), current.server.getTickCount());
			return true;
		});
		UseBlockCallback.EVENT.register((p, l, hand, hit) -> current != null && p instanceof ServerPlayer sp && hand == InteractionHand.MAIN_HAND && current.use(sp, hit.getBlockPos()) ? InteractionResult.SUCCESS : InteractionResult.PASS);
		AttackEntityCallback.EVENT.register((p, l, hand, e, hit) -> current != null && e instanceof ItemFrame ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((p, l, hand, e, hit) -> {
			if (current == null || !(e instanceof ItemFrame)) return InteractionResult.PASS;
			if (p instanceof ServerPlayer sp && hand == InteractionHand.MAIN_HAND) current.use(sp, e.blockPosition());
			return InteractionResult.SUCCESS; // los marcos nunca se giran ni se vacían
		});
	}

	private static ServerPlayer player(DamageSource src) { return src.getEntity() instanceof ServerPlayer p ? p : null; }

	private void feed(ServerPlayer victim, DamageSource src) {
		Entity by = src.getEntity();
		boolean shot = src.is(Combat.BULLET) && by instanceof ServerPlayer k && k.getMainHandItem().getItem() instanceof GunItem;
		String killer = by == null || by == victim ? "" : by instanceof ServerPlayer k ? k.getScoreboardName() : by.getDisplayName().getString();
		var msg = new Net.Kill(killer, victim.getScoreboardName(), shot ? ((GunItem) ((ServerPlayer) by).getMainHandItem().getItem()).stats.id() : "", shot && Combat.lastHead);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) if (ServerPlayNetworking.canSend(p, Net.Kill.TYPE)) ServerPlayNetworking.send(p, msg);
	}

	/** Cascos y chalecos que tenía cada uno en la última revisión: solo se pone solo lo recién cogido, no lo que alguien se quita. */
	private static final Map<java.util.UUID, Map<net.minecraft.world.item.Item, Integer>> ARMOR = new java.util.HashMap<>();

	/** Ordena solo: munición y accesorios a la mochila, y casco o chaleco puestos al cogerlos si mejoran el que llevas. La barra rápida queda para armas y curas. */
	private static void tidy(ServerPlayer p) {
		if (!p.inventoryMenu.getCarried().isEmpty()) return; // está moviendo algo
		var inv = p.getInventory();
		Map<net.minecraft.world.item.Item, Integer> have = new java.util.HashMap<>();
		for (int i = 0; i < 36; i++) if (Armas.armorLevel(inv.getItem(i)) > 0) have.merge(inv.getItem(i).getItem(), inv.getItem(i).getCount(), Integer::sum);
		for (var e : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST)) if (Armas.armorLevel(p.getItemBySlot(e)) > 0) have.merge(p.getItemBySlot(e).getItem(), 1, Integer::sum);
		var last = ARMOR.put(p.getUUID(), have);
		Map<net.minecraft.world.item.Item, Integer> before = last == null ? Map.of() : last;
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (s.isEmpty()) continue;
			if (Armas.armorLevel(s) > 0 && s.getCount() == 1 && have.get(s.getItem()) > before.getOrDefault(s.getItem(), 0)) { // recién cogido
				var slot = p.getEquipmentSlotForItem(s);
				ItemStack worn = p.getItemBySlot(slot);
				if (worn.isEmpty() || Armas.armorLevel(worn) > 0 && Armas.armorLevel(s) > Armas.armorLevel(worn)) { ItemStack old = worn.copy(); p.setItemSlot(slot, s.copy()); inv.setItem(i, old); s = old; if (s.isEmpty()) continue; }
			}
			if (i >= 9 || s.getItem() instanceof GunItem || s.getItem() instanceof HealItem) continue;
			for (int j = 9; j < 36 && !s.isEmpty(); j++) {
				ItemStack t = inv.getItem(j);
				if (!ItemStack.isSameItemSameComponents(s, t)) continue;
				int n = Math.min(s.getCount(), t.getMaxStackSize() - t.getCount());
				if (n > 0) { t.grow(n); s.shrink(n); }
			}
			for (int j = 9; j < 36 && !s.isEmpty(); j++) if (inv.getItem(j).isEmpty()) { inv.setItem(j, s.copy()); inv.setItem(i, ItemStack.EMPTY); break; }
		}
	}

	private void upkeep() {
		int now = server.getTickCount();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			p.getFoodData().setFoodLevel(18); // permite correr sin hambre
			p.getFoodData().setSaturation(0);
			p.removeEffect(MobEffects.HUNGER);
			if (now % 5 == 0 && p.isAlive() && !p.isSpectator()) tidy(p);
			if (p.isAlive() && now % 10 == 0 && now - lastHurt.getOrDefault(p.getUUID(), -200) > regenDelay(p)) p.heal(1);
		}
	}

	int regenDelay(ServerPlayer p) { return 100; }

	/** Los nombres se ven a través de las paredes: solo se muestran si el modo es cooperativo. */
	boolean showNames() { return false; }

	private void hideName(ServerPlayer p) {
		var board = server.getScoreboard();
		PlayerTeam t = board.getPlayerTeam("armas");
		if (t == null) t = board.addPlayerTeam("armas");
		t.setAllowFriendlyFire(true);
		t.setNameTagVisibility(showNames() ? Team.Visibility.ALWAYS : Team.Visibility.NEVER);
		board.addPlayerToTeam(p.getScoreboardName(), t);
	}

	void time(long ticks) { server.clockManager().setTotalTicks(server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD), ticks); }

	/** Arma cargada; chance (0 a 10) es la probabilidad de cada accesorio. */
	ItemStack gun(String id, int chance) {
		GunItem gun = (GunItem) Armas.ITEMS.get(id);
		ItemStack s = Armas.loaded(gun);
		Map<Character, List<String>> options = Map.of('S', gun.stats.cls().equals("sr") ? List.of("x4", "x8") : gun.stats.cls().equals("dmr") ? List.of("x2", "x4") : List.of("reddot", "holo", "x2"),
			'M', List.of("silencer", "compensator", "flashhider"), 'G', List.of("vertical", "angled"), 'C', List.of("extmag", "quickmag"), 'K', List.of("tacstock"));
		for (char c : gun.stats.slots().toCharArray()) if (rnd.nextInt(10) < (c == 'S' ? Math.min(10, chance + 3) : chance)) {
			List<String> o = options.get(c);
			GunItem.setAttachment(s, c, o.get(rnd.nextInt(o.size())));
		}
		s.set(Armas.AMMO, gun.magSize(s));
		return s;
	}

	void sendBoard(String title, List<String> lines) {
		var msg = new Net.Board(title, lines);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) if (ServerPlayNetworking.canSend(p, Net.Board.TYPE)) ServerPlayNetworking.send(p, msg);
	}

	static void title(ServerPlayer p, String a, String b) {
		p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 30, 10));
		p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(b)));
		p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(a)));
	}
}
