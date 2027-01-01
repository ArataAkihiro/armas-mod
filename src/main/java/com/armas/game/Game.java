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
import net.minecraft.world.phys.Vec3;

/** Lo común a todos los modos: reglas, vida, marcador y eventos. */
public abstract class Game {
	/** Las partidas viven en mundos "armas-partida-modo-fecha"; cualquier otro mundo no se toca. */
	public static final String PREFIX = "armas-partida-";
	public static final String FFA_TITLE = "TODOS CONTRA TODOS";
	public static final String DUEL_TITLE = "DUELO POR EQUIPOS";
	public static final String LOBBY_TITLE = "LOBBY";
	private static final Set<String> MODES = Set.of("lobby", "duel", "ffa", "race", "zombies", "royale", "prop", "sd", "flag", "dom", "infect", "shuffle", "heist");
	/** Mapas ya construidos y armas elegidas: se conservan al cambiar de modo. */
	private static final Map<String, Object> MAPS = new HashMap<>();
	private static final Map<UUID, Net.Loadout> LOADOUTS = new HashMap<>();
	private static String next;
	private static int nextAt;
	private static Game current;
	private static String mode = "lobby";

	public static String mode() { return mode; }
	public static String modeName(String id) { return switch (id) { case "ffa" -> "Todos contra todos"; case "duel" -> "Duelo por equipos"; case "race" -> "Carrera de armas"; case "zombies" -> "Zombies"; case "royale" -> "Battle royale"; case "prop" -> "Prop hunt"; case "sd" -> "Buscar y destruir"; case "flag" -> "Capturar la bandera"; case "dom" -> "Dominio"; case "infect" -> "Infectados"; case "shuffle" -> "Armas al azar"; case "heist" -> "Atraco"; default -> "Lobby"; }; }

	// ---- votación de la siguiente partida ----
	private static final class Ballot { List<String> options; final Map<UUID, Integer> votes = new HashMap<>(); int end; }
	private static Ballot ballot;
	private void openVote() {
		var others = new ArrayList<>(List.of("ffa", "duel", "race", "zombies", "royale", "prop", "sd", "flag", "dom", "infect", "shuffle", "heist")); others.remove(mode);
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
		Scene.sky(this, Scene.DAY);
	}

	private static final List<ServerPlayer> ARRIVED = new ArrayList<>();
	private static void arrivals() {
		if (current == null || ARRIVED.isEmpty()) return;
		var now = List.copyOf(ARRIVED); ARRIVED.clear();
		for (ServerPlayer p : now) if (!p.hasDisconnected()) { p.stopRiding(); PropHunt.human(p); current.hideName(p); current.join(p); current.back(p); }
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
		openVote(); match++;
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
		Game.mode = MODES.contains(mode) ? mode : "lobby"; ballot = null; com.armas.Stance.clear(); com.armas.Nav.forget(); match++;
		return switch (mode) { case "ffa", "duel", "race" -> new Ffa(s, mode); case "sd", "flag", "dom" -> new Objective(s, mode); case "infect" -> new Infect(s); case "shuffle" -> new Shuffle(s); case "heist" -> new Heist(s); case "zombies" -> new Zombies(s); case "royale" -> new Royale(s); case "prop" -> new PropHunt(s); default -> new Lobby(s); };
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
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> { current = null; next = null; ballot = null; ARRIVED.clear(); MAPS.clear(); LOADOUTS.clear(); AWAY.clear(); Ffa.wanted = ""; });
		ServerTickEvents.END_SERVER_TICK.register(s -> { if (current != null) { if (next != null) applyChange(s); current.upkeep(); current.tick(); } });
		ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> ARRIVED.add(h.player));
		// Un tick después: si se le mueve al mapa durante la conexión, los demás aún no tienen sus datos y no le ven
		ServerTickEvents.START_SERVER_TICK.register(s -> arrivals());
		ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> gone(h.player));
		ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> { if (current != null) current.spawn(p); });
		ServerLivingEntityEvents.AFTER_DEATH.register((e, src) -> { if (current != null) { if (e instanceof ServerPlayer v) { com.armas.Stance.set(v, false); current.feed(v, src); Stats.add(v, Stats.DEATHS, 1); } if (player(src) != null && player(src) != e) Stats.add(player(src), Stats.KILLS, 1); current.death(e, player(src)); } });
		ServerLivingEntityEvents.AFTER_DAMAGE.register((e, src, base, taken, blocked) -> { if (current == null) return; current.damaged(e, player(src)); if (com.armas.Bots.is(e) && src.getEntity() instanceof LivingEntity by && by != e) com.armas.Bots.mind((ServerPlayer) e).hurtBy(by); if (e instanceof ServerPlayer p && src.getEntity() != null && ServerPlayNetworking.canSend(p, Net.Hurt.TYPE)) ServerPlayNetworking.send(p, new Net.Hurt(src.getEntity().getX(), src.getEntity().getZ())); });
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

	/** Alguien se va. Los bots no tienen conexión que se corte, así que lo avisan ellos. */
	public static void gone(ServerPlayer p) {
		if (current == null) return;
		var id = p.getUUID(); ARRIVED.remove(p); current.hasMap.remove(id); current.pings.remove(id); current.pointers.remove(id); current.acting.remove(id); current.keep(p); current.leave(p);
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
		for (ServerPlayer o : audience(p)) { Pointer q = pointers.get(o.getUUID()); if (q != null) out.add(new Net.Mark(q.kind == Net.PIN_ENEMY ? Net.ENEMY : Net.PING, (float) (q.who == null ? q.at : q.who.position()).x, (float) (q.who == null ? q.at : q.who.position()).z, q.label)); }
		if (pings.containsKey(p.getUUID())) out.add(pings.get(p.getUUID()));
		for (ServerPlayer o : mates(p)) if (o != p) {
			if (o.isAlive() && !o.isSpectator() && o.level() == level) out.add(new Net.Mark(Net.MATE, (float) o.getX(), (float) o.getZ(), o.getScoreboardName()));
			if (pings.containsKey(o.getUUID())) out.add(pings.get(o.getUUID()));
		}
		ServerPlayNetworking.send(p, new Net.Marks(out.size() > 200 ? List.copyOf(out.subList(0, 200)) : out));
	}
	// ---- bots ----
	/** Si a le dispararía a b. */
	public boolean hostile(ServerPlayer a, ServerPlayer b) { return false; }
	/** Todo a lo que ese bot querría disparar. */
	public List<? extends LivingEntity> foes(ServerPlayer b) { return server.getPlayerList().getPlayers().stream().filter(o -> o != b && o.isAlive() && !o.isSpectator() && hostile(b, o)).toList(); }
	/** Si lo reconoce como rival aunque lo tenga delante. */
	public boolean spots(ServerPlayer b, LivingEntity e) { return true; }
	/** Si la munición no se le acaba nunca. */
	public boolean refills(ServerPlayer b) { return true; }
	/** Vehículos que puede coger. */
	public List<com.armas.Vehicle> cars() { return List.of(); }
	/** Si le compensa ir en coche hasta su destino. */
	public boolean travels(ServerPlayer b) { return !cars().isEmpty(); }
	/** Si puede recoger eso del suelo. */
	public boolean mayTake(net.minecraft.world.entity.player.Player p, ItemStack s) { return true; }
	/** Si tiene prisa: no se para a pelear. */
	public boolean rush(ServerPlayer b) { return false; }
	/** Si se queda en su destino al llegar. */
	public boolean wait(ServerPlayer b, com.armas.Bots.Mind m) { return false; }
	/** Una vez por tick, antes de moverse. */
	public void think(ServerPlayer b, com.armas.Bots.Mind m) {}
	/** A dónde va cuando no tiene a nadie delante. */
	public Vec3 goal(ServerPlayer b, com.armas.Bots.Mind m) { return null; }
	/** true si en este momento lo mueve el modo: cayendo del avión, quieto escondido... */
	public boolean drives(ServerPlayer b, com.armas.Bots.Mind m) { return false; }
	/** Si ahora pueden entrar y salir bots. */
	boolean fits() { return true; }
	/** Qué bot sobra cuando entra gente; null, cualquiera. */
	ServerPlayer spare() { return null; }
	List<ServerPlayer> people() { return server.getPlayerList().getPlayers().stream().filter(p -> !com.armas.Bots.is(p)).toList(); }

	// ---- tecla de acción ----
	private final Set<UUID> acting = new java.util.HashSet<>();
	/** Lo que está vivo en el mapa, si lo hay. */
	/** Cuánto daño reciben los vehículos en este modo. */
	public float wreck(com.armas.Vehicle v) { return 1; }
	public Scene scene() { return null; }
	private final Set<UUID> lamps = new java.util.HashSet<>();
	public void lamp(ServerPlayer p, boolean on) { if (on ? lamps.add(p.getUUID()) : lamps.remove(p.getUUID())) lamps(); }
	public boolean lit(LivingEntity e) { return lamps.contains(e.getUUID()); }
	private void lamps() { var on = server.getPlayerList().getPlayers().stream().filter(p -> lamps.contains(p.getUUID()) && p.isAlive() && !p.isSpectator()).map(p -> p.getId()).limit(64).toList(); for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, new Net.Lamps(on)); }
	public void act(ServerPlayer p, boolean on) { if (on && scene() != null && p.isAlive() && !p.isSpectator()) scene().use(p); if (on) acting.add(p.getUUID()); else acting.remove(p.getUUID()); }
	boolean acting(ServerPlayer p) { return acting.contains(p.getUUID()) && p.getDeltaMovement().horizontalDistance() < .09; }
	/** Ha disparado; sirve para grabar la repetición. */
	public void fired(ServerPlayer p, Net.Trace t, String cls) {}
	static void send(ServerPlayer p, net.minecraft.network.protocol.common.custom.CustomPacketPayload msg) { if (ServerPlayNetworking.canSend(p, msg.type())) ServerPlayNetworking.send(p, msg); }

	// ---- señalar ----
	private record Pointer(int kind, Entity who, Vec3 at, String label, int until) {}
	private final Map<UUID, Pointer> pointers = new HashMap<>();
	private final Set<UUID> pinned = new java.util.HashSet<>();
	/** Puntos del modo que ese jugador ve en pantalla. */
	List<Net.Pin> pins(ServerPlayer p) { return List.of(); }
	public void point(ServerPlayer p) {
		if (!p.isAlive() || p.isSpectator()) return;
		int now = server.getTickCount(); Pointer was = pointers.get(p.getUUID());
		if (was != null && was.until - now > 112) return; // nada de repetir sin parar
		Vec3 eye = p.getEyePosition(), to = eye.add(p.getLookAngle().scale(140));
		var block = level.clip(new net.minecraft.world.level.ClipContext(eye, to, net.minecraft.world.level.ClipContext.Block.VISUAL, net.minecraft.world.level.ClipContext.Fluid.ANY, p));
		Vec3 end = block.getLocation(); Entity best = null; double close = 2;
		// Con apuntar cerca basta: nadie señala con precisión en mitad de un tiroteo
		for (Entity e : level.getEntities(p, new net.minecraft.world.phys.AABB(eye, end).inflate(2), e -> e.isAlive() && !e.isSpectator() && (e instanceof LivingEntity || e instanceof net.minecraft.world.entity.item.ItemEntity))) {
			if (e instanceof ServerPlayer o && (mates(p).contains(o) || !spots(p, o)) || e instanceof net.minecraft.world.entity.decoration.ArmorStand) continue;
			Vec3 c = e.getBoundingBox().getCenter(), d = end.subtract(eye).normalize(); double along = c.subtract(eye).dot(d), off = eye.add(d.scale(along)).distanceTo(c) - (e instanceof LivingEntity ? .5 : 0) - along * .01;
			if (along > 0 && off < Math.min(close, .7)) { close = off; best = e; }
		}
		Pointer q = best instanceof LivingEntity ? new Pointer(Net.PIN_ENEMY, best, best.position(), "Enemigo", now + 120) : best instanceof net.minecraft.world.entity.item.ItemEntity i ? new Pointer(Net.PIN_ITEM, best, best.position(), i.getItem().getHoverName().getString(), now + 200) : new Pointer(Net.PIN_PLACE, null, end, "Aquí", now + 160);
		if (best == null && block.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return;
		pointers.put(p.getUUID(), q);
		for (ServerPlayer o : audience(p)) { o.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL, net.minecraft.sounds.SoundSource.PLAYERS, o.getX(), o.getY(), o.getZ(), .6f, q.kind == Net.PIN_ENEMY ? .8f : 1.4f, 0)); if (o != p) o.sendOverlayMessage(Component.literal(p.getScoreboardName() + ": " + q.label)); }
	}
	private List<ServerPlayer> audience(ServerPlayer p) { var l = new ArrayList<>(mates(p)); if (!l.contains(p)) l.add(p); return l; }
	private void sendPins(int now) {
		if (now % 4 != 0) return;
		pointers.values().removeIf(q -> now >= q.until || q.who != null && !q.who.isAlive());
		for (ServerPlayer p : people()) {
			var l = new ArrayList<>(pins(p));
			for (ServerPlayer o : audience(p)) { Pointer q = pointers.get(o.getUUID()); if (q == null) continue; Vec3 v = q.kind == Net.PIN_ENEMY && now < q.until - 40 ? q.who.position() : q.at; l.add(new Net.Pin(q.kind, -1, (float) v.x, (float) v.y + (q.kind == Net.PIN_ENEMY ? 2.2f : .6f), (float) v.z, 0, q.label + (o == p ? "" : " · " + o.getScoreboardName()))); }
			if (l.isEmpty() ? pinned.remove(p.getUUID()) : pinned.add(p.getUUID()) || true) send(p, new Net.Pins(l.size() > 60 ? l.subList(0, 60) : l));
		}
	}

	// ---- volver tras un corte ----
	private record Away(int match, List<ItemStack> items, int slot, Vec3 at, float yaw, float health, boolean up, int until, java.util.function.Consumer<ServerPlayer> restore) {}
	private static final Map<UUID, Away> AWAY = new HashMap<>();
	private static int match;
	/** Lo que el modo tiene que devolverle si vuelve; se pide justo antes de que salga. */
	java.util.function.Consumer<ServerPlayer> memory(ServerPlayer p) { return q -> {}; }
	private void keep(ServerPlayer p) {
		if (mode.equals("lobby") || com.armas.Bots.is(p) || p.level() != level) return;
		List<ItemStack> items = new ArrayList<>(); for (int i = 0; i < p.getInventory().getContainerSize(); i++) items.add(p.getInventory().getItem(i).copy());
		AWAY.put(p.getUUID(), new Away(match, items, p.getInventory().getSelectedSlot(), p.position(), p.getYRot(), p.getHealth(), p.isAlive() && !p.isSpectator(), server.getTickCount() + 6000, memory(p)));
	}
	private void back(ServerPlayer p) {
		Away a = AWAY.remove(p.getUUID());
		if (a == null || a.match != match || server.getTickCount() > a.until) return;
		a.restore.accept(p);
		if (a.up && !p.isSpectator()) {
			for (int i = 0; i < a.items.size(); i++) p.getInventory().setItem(i, a.items.get(i));
			Inv.select(p, a.slot); put(p, a.at.x, a.at.y, a.at.z); p.setHealth(Math.max(1, a.health));
		}
		title(p, "", "Has vuelto a tu partida");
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
		sendMaps(now); sendPins(now);
		tally(now);
		if (scene() != null) scene().tick();
		if (now % 40 == 0) { lamps(); for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, new Net.Sky(Scene.sky())); }
		if (now % 4 == 0 && next == null && fits()) com.armas.Bots.fit(server, com.armas.Match.want(mode, people().size()), this::spare);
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
		t.setNameTagVisibility(red || blue || name.endsWith("juntos") ? Team.Visibility.HIDE_FOR_OTHER_TEAMS : showNames() ? Team.Visibility.ALWAYS : Team.Visibility.NEVER);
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
		if (a.isEmpty() && b.length() > 32) { p.sendOverlayMessage(Component.literal(b)); return; } // tan largo no cabe en grande
		p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 30, 10));
		p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(b)));
		p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(a)));
	}
}
