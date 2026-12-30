package com.armas.game;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.Net;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

/** Lo común a todos los modos: reglas, vida, marcador y eventos. */
public abstract class Game {
	/** Las partidas viven en mundos "armas-partida-modo-fecha"; cualquier otro mundo no se toca. */
	public static final String PREFIX = "armas-partida-";
	public static final String FFA_TITLE = "TODOS CONTRA TODOS";
	private static Game current;

	protected final MinecraftServer server;
	protected final ServerLevel level;
	protected final RandomSource rnd = RandomSource.create();
	private final Map<UUID, Integer> lastHurt = new HashMap<>();

	Game(MinecraftServer server) {
		this.server = server;
		this.level = server.overworld();
		GameRules r = level.getGameRules();
		for (var rule : List.of(GameRules.ADVANCE_TIME, GameRules.ADVANCE_WEATHER, GameRules.SPAWN_MOBS, GameRules.SPAWN_MONSTERS, GameRules.SPAWN_PATROLS, GameRules.SPAWN_PHANTOMS,
			GameRules.SPAWN_WANDERING_TRADERS, GameRules.NATURAL_HEALTH_REGENERATION, GameRules.SHOW_ADVANCEMENT_MESSAGES, GameRules.MOB_DROPS, GameRules.MOB_GRIEFING, GameRules.LOCATOR_BAR)) r.set(rule, false, server);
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
	public void loadout(ServerPlayer p, Net.Loadout choice) {}
	/** Clic derecho en un bloque o marco. Devuelve true si el modo lo ha usado. */
	boolean use(ServerPlayer p, BlockPos pos) { return false; }

	public static boolean active() { return current != null; }
	public static Game current() { return current; }

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			String name = s.getWorldData().getLevelName();
			if (name.startsWith(PREFIX)) current = name.startsWith(PREFIX + "zombies") ? new Zombies(s) : name.startsWith(PREFIX + "royale") ? new Royale(s) : new Ffa(s);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> current = null);
		ServerTickEvents.END_SERVER_TICK.register(s -> { if (current != null) { current.upkeep(); current.tick(); } });
		ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> { if (current != null) { current.hideName(h.player); current.join(h.player); } });
		ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> { if (current != null) current.leave(h.player); });
		ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> { if (current != null) current.spawn(p); });
		ServerLivingEntityEvents.AFTER_DEATH.register((e, src) -> { if (current != null) current.death(e, player(src)); });
		ServerLivingEntityEvents.AFTER_DAMAGE.register((e, src, base, taken, blocked) -> { if (current != null) current.damaged(e, player(src)); });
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

	private void upkeep() {
		int now = server.getTickCount();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			p.getFoodData().setFoodLevel(18); // permite correr sin hambre
			p.getFoodData().setSaturation(0);
			p.removeEffect(MobEffects.HUNGER);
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
