package com.armas.game;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.Inv;
import com.armas.Net;
import com.armas.Stats;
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
	public static final String DUEL_TITLE = "DUELO POR EQUIPOS";
	public static final String LOBBY_TITLE = "LOBBY";
	private static final Set<String> MODES = Set.of("lobby", "duel", "ffa", "race", "zombies", "royale", "prop");
	/** Mapas ya construidos y armas elegidas: se conservan al cambiar de modo. */
	private static final Map<String, Object> MAPS = new HashMap<>();
	private static final Map<UUID, Net.Loadout> LOADOUTS = new HashMap<>();
	private static String next;
	private static int nextAt;
	private static Game current;
	private static String mode = "lobby";

	public static String mode() { return mode; }
	public static String modeName(String id) { return switch (id) { case "ffa" -> "Todos contra todos"; case "duel" -> "Duelo por equipos"; case "race" -> "Carrera de armas"; case "zombies" -> "Zombies"; case "royale" -> "Battle royale"; case "prop" -> "Prop hunt"; default -> "Lobby"; }; }

	// ---- votación de la siguiente partida ----
	private static final class Ballot { List<String> options; final Map<UUID, Integer> votes = new HashMap<>(); int end; }
	private static Ballot ballot;
	private void openVote() {
		var others = new ArrayList<>(List.of("ffa", "duel", "race", "zombies", "royale", "prop")); others.remove(mode);
		ballot = new Ballot();
		ballot.options = List.of(mode, others.remove(rnd.nextInt(others.size())), others.remove(rnd.nextInt(others.size())));
		ballot.end = server.getTickCount() + 200;
		sendVote();
	}
	public static void vote(ServerPlayer p, int choice) {
		if (ballot == null || current == null || choice < 0 || choice > 2) return;
		ballot.votes.put(p.getUUID(), choice); current.sendVote();
	}
	private static int count(int option) { return (int) ballot.votes.values().stream().filter(v -> v == option).count(); }
	private void sendVote() {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) if (ServerPlayNetworking.canSend(p, Net.VoteState.TYPE)) ServerPlayNetworking.send(p, ballot == null ? new Net.VoteState(List.of(), List.of(), -1, 0)
			: new Net.VoteState(ballot.options, List.of(count(0), count(1), count(2)), ballot.votes.getOrDefault(p.getUUID(), -1), Math.max(0, (ballot.end - server.getTickCount() + 19) / 20)));
	}
	private void tally(int now) {
		if (ballot == null) return;
		if (now < ballot.end) { if (now % 20 == 0) sendVote(); return; }
		int most = Math.max(count(0), Math.max(count(1), count(2)));
		List<String> best = new ArrayList<>();
		for (int i = 0; i < 3; i++) if (most > 0 && count(i) == most) best.add(ballot.options.get(i));
		ballot = null; sendVote();
		if (best.isEmpty()) return; // nadie vota: cada modo sigue como siempre
		String win = best.get(rnd.nextInt(best.size()));
		if (!win.equals(mode) || win.equals("royale")) change(win); // los demás modos ya se reinician solos
	}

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

	private static final List<ServerPlayer> ARRIVED = new ArrayList<>();
	private static void arrivals() {
		if (current == null || ARRIVED.isEmpty()) return;
		var now = List.copyOf(ARRIVED); ARRIVED.clear();
		for (ServerPlayer p : now) if (!p.hasDisconnected()) { p.stopRiding(); PropHunt.human(p); current.hideName(p); current.join(p); }
	}
	abstract void join(ServerPlayer p);
	abstract void leave(ServerPlayer p);
	abstract void spawn(ServerPlayer p);
	abstract void death(LivingEntity victim, ServerPlayer killer);
	abstract void tick();
	boolean allowDamage(ServerPlayer p, ServerPlayer attacker) { return true; }
	void damaged(LivingEntity victim, ServerPlayer attacker) {}
	/** false para dejarlo derribado en vez de muerto. */
	boolean mayDie(ServerPlayer p) { return true; }
	/** Si ahora mismo puede disparar, golpear y lanzar. */
	public boolean canFight(ServerPlayer p) { return true; }

	/** Una bala suya ha dado en el mapa. */
	public void missed(ServerPlayer p, BlockPos at) {}
	/** Caja a la que hay que acertar si no es la del jugador. */
	public net.minecraft.world.phys.AABB body(ServerPlayer p) { return null; }
	/** Teclas propias del prop hunt. */
	public void prop(ServerPlayer p, int action) {}
	/** Mantiene cargada (o suelta) una zona entera. */
	static void hold(ServerLevel l, int x0, int z0, int x1, int z1, boolean on) { for (int x = x0 >> 4; x <= x1 >> 4; x++) for (int z = z0 >> 4; z <= z1 >> 4; z++) l.setChunkForced(x, z, on); }

	/** Muestra el resumen a todos y pone las cuentas a cero. */
	void summary(String title) {
		var rows = server.getPlayerList().getPlayers().stream().map(p -> { int[] v = Stats.of(p); return new Net.Row(p.getScoreboardName(), v[Stats.KILLS], v[Stats.DEATHS], v[Stats.DAMAGE], v[Stats.SHOTS] == 0 ? 0 : Math.min(100, v[Stats.HITS] * 100 / v[Stats.SHOTS]), v[Stats.HEADS]); })
			.sorted(java.util.Comparator.<Net.Row>comparingInt(q -> -q.kills()).thenComparingInt(q -> -q.damage())).limit(40).toList();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) if (ServerPlayNetworking.canSend(p, Net.Summary.TYPE)) ServerPlayNetworking.send(p, new Net.Summary(title, rows));
		Stats.clear();
		openVote();
	}
	/** Objeto común a todos: cuchillo y granadas. */
	static void extra(ServerPlayer p, String... ids) {
		p.getInventory().setItem(5, new ItemStack(Armas.ITEMS.get("cuchillo")));
		for (int i = 0; i < ids.length; i++) p.getInventory().setItem(6 + i, new ItemStack(Armas.ITEMS.get(ids[i])));
	}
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
		Game.mode = MODES.contains(mode) ? mode : "lobby"; ballot = null; com.armas.Stance.clear();
		return switch (mode) { case "ffa", "duel", "race" -> new Ffa(s, mode); case "zombies" -> new Zombies(s); case "royale" -> new Royale(s); case "prop" -> new PropHunt(s); default -> new Lobby(s); };
	}

	boolean host(ServerPlayer p) { return server.isSingleplayerOwner(p.nameAndId()); }

	/** Solo el anfitrión puede cambiar de modo. */
	public static boolean request(ServerPlayer p, String mode) {
		String[] parts = mode.split("@", 2); // modo@mapa
		mode = parts[0];
		if (current == null || !MODES.contains(mode) || !current.host(p)) return false;
		if (parts.length > 1) Ffa.wanted = Field.IDS.contains(parts[1]) ? parts[1] : "";
		change(mode);
		return true;
	}

	static void change(String mode) {
		if (next != null) return;
		next = mode;
		nextAt = current.server.getTickCount() + 10; // da tiempo a que se vea el aviso antes de construir el mapa
		for (ServerPlayer p : current.server.getPlayerList().getPlayers()) title(p, "", "Preparando " + modeName(mode).toLowerCase() + "...");
	}

	private static void applyChange(MinecraftServer s) {
		var players = List.copyOf(s.getPlayerList().getPlayers());
		if (s.getTickCount() < nextAt || players.stream().anyMatch(p -> !p.isAlive()) && s.getTickCount() < nextAt + 100) return;
		String mode = next;
		next = null;
		for (ServerPlayer p : players) p.stopRiding();
		current.stop();
		Combat.clear(); com.armas.Grenades.clear(); Stats.clear();
		List<Entity> left = new ArrayList<>();
		current.level.getAllEntities().forEach(e -> { if (!(e instanceof Player) && !(e instanceof ItemFrame)) left.add(e); });
		left.forEach(e -> e.discard());
		current = create(s, mode);
		for (ServerPlayer p : players) {
			p.setCamera(p); p.stopFallFlying(); p.stopUsingItem(); p.removeAllEffects(); p.clearFire();
			p.getInventory().clearContent();
			p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20); p.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.1);
			p.getAttribute(Attributes.CAMERA_DISTANCE).setBaseValue(4);
			p.setDeltaMovement(0, 0, 0); p.fallDistance = 0;
			current.hideName(p);
			current.join(p);
		}
		current.sendVote();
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
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> { current = null; next = null; ballot = null; ARRIVED.clear(); MAPS.clear(); LOADOUTS.clear(); Ffa.wanted = ""; });
		ServerTickEvents.END_SERVER_TICK.register(s -> { if (current != null) { if (next != null) applyChange(s); current.upkeep(); current.tick(); } });
		ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> ARRIVED.add(h.player));
		// Un tick después: si se le mueve al mapa durante la conexión, los demás aún no tienen sus datos y no le ven
		ServerTickEvents.START_SERVER_TICK.register(s -> arrivals());
		ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> { if (current != null) { current.hasMap.remove(h.player.getUUID()); current.pings.remove(h.player.getUUID()); current.leave(h.player); } });
		ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> { if (current != null) current.spawn(p); });
		ServerLivingEntityEvents.AFTER_DEATH.register((e, src) -> { if (current != null) { if (e instanceof ServerPlayer v) { com.armas.Stance.set(v, false); current.feed(v, src); Stats.add(v, Stats.DEATHS, 1); } if (player(src) != null && player(src) != e) Stats.add(player(src), Stats.KILLS, 1); current.death(e, player(src)); } });
		ServerLivingEntityEvents.AFTER_DAMAGE.register((e, src, base, taken, blocked) -> { if (current == null) return; current.damaged(e, player(src)); if (e instanceof ServerPlayer p && src.getEntity() != null && ServerPlayNetworking.canSend(p, Net.Hurt.TYPE)) ServerPlayNetworking.send(p, new Net.Hurt(src.getEntity().getX(), src.getEntity().getZ())); });
		ServerLivingEntityEvents.ALLOW_DEATH.register((e, src, amount) -> current == null || !(e instanceof ServerPlayer p) || current.mayDie(p));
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
		String killer = by == null || by == victim ? "" : by instanceof ServerPlayer k ? k.getScoreboardName() : by.getDisplayName().getString();
		var msg = new Net.Kill(killer, victim.getScoreboardName(), Combat.weapon, src.is(Combat.BULLET) && Combat.lastHead);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) if (ServerPlayNetworking.canSend(p, Net.Kill.TYPE)) ServerPlayNetworking.send(p, msg);
	}

	// ---- mapa ----
	private Net.MapImage image;
	private final Set<UUID> hasMap = new java.util.HashSet<>();
	private final Map<UUID, Net.Mark> pings = new HashMap<>();

	abstract Net.MapImage drawMap();
	/** Lo que este jugador ve marcado, aparte de sus compañeros y sus marcas. */
	List<Net.Mark> marks(ServerPlayer p) { return List.of(); }
	/** Con quién comparte posición, nombre y marcas. */
	List<ServerPlayer> mates(ServerPlayer p) { return List.of(); }
	void redraw() { image = null; hasMap.clear(); pings.clear(); }

	public void ping(ServerPlayer p, Net.Ping m) {
		if (!Float.isFinite(m.x()) || !Float.isFinite(m.z())) return;
		var old = pings.get(p.getUUID());
		if (old != null && Math.hypot(old.x() - m.x(), old.z() - m.z()) < 6) pings.remove(p.getUUID()); else pings.put(p.getUUID(), new Net.Mark(Net.PING, m.x(), m.z(), p.getScoreboardName()));
		sendMarks(p); mates(p).forEach(this::sendMarks);
	}
	private void sendMarks(ServerPlayer p) {
		if (!ServerPlayNetworking.canSend(p, Net.Marks.TYPE)) return;
		List<Net.Mark> out = new ArrayList<>(marks(p));
		if (pings.containsKey(p.getUUID())) out.add(pings.get(p.getUUID()));
		for (ServerPlayer o : mates(p)) if (o != p) {
			if (o.isAlive() && !o.isSpectator() && o.level() == level) out.add(new Net.Mark(Net.MATE, (float) o.getX(), (float) o.getZ(), o.getScoreboardName()));
			if (pings.containsKey(o.getUUID())) out.add(pings.get(o.getUUID()));
		}
		ServerPlayNetworking.send(p, new Net.Marks(out.size() > 200 ? List.copyOf(out.subList(0, 200)) : out));
	}
	private void sendMaps(int now) {
		if (now % 10 != 0) return;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!hasMap.contains(p.getUUID()) && ServerPlayNetworking.canSend(p, Net.MapImage.TYPE)) { if (image == null) image = drawMap(); ServerPlayNetworking.send(p, image); hasMap.add(p.getUUID()); }
			sendMarks(p);
		}
	}

	private void upkeep() {
		int now = server.getTickCount();
		sendMaps(now);
		tally(now);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			p.getFoodData().setFoodLevel(18); // permite correr sin hambre
			p.getFoodData().setSaturation(0);
			p.removeEffect(MobEffects.HUNGER);
			if (p.isAlive() && !p.isSpectator()) Inv.tidy(p);
			if (p.isAlive() && now % 10 == 0 && now - lastHurt.getOrDefault(p.getUUID(), -200) > regenDelay(p)) p.heal(1);
		}
	}

	int regenDelay(ServerPlayer p) { return 100; }

	/** Los nombres se ven a través de las paredes: solo se muestran si el modo es cooperativo. */
	boolean showNames() { return false; }

	/** Equipo del marcador: decide el color y quién ve los nombres. */
	String teamName(ServerPlayer p) { return "armas"; }

	void hideName(ServerPlayer p) {
		var board = server.getScoreboard();
		String name = teamName(p);
		PlayerTeam t = board.getPlayerTeam(name);
		if (t == null) t = board.addPlayerTeam(name);
		boolean red = name.endsWith("rojo"), blue = name.endsWith("azul");
		if (red || blue) t.setColor(java.util.Optional.of(red ? net.minecraft.world.scores.TeamColor.RED : net.minecraft.world.scores.TeamColor.BLUE));
		t.setAllowFriendlyFire(true);
		t.setNameTagVisibility(red || blue ? Team.Visibility.HIDE_FOR_OTHER_TEAMS : showNames() ? Team.Visibility.ALWAYS : Team.Visibility.NEVER);
		boolean prey = name.endsWith("presas"); t.setSeeFriendlyInvisibles(!prey); t.setCollisionRule(prey ? Team.CollisionRule.NEVER : Team.CollisionRule.ALWAYS);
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
