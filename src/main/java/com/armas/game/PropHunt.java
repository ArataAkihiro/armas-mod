package com.armas.game;

import com.armas.Armas;
import com.armas.Inv;
import com.armas.Net;
import com.armas.Sounds;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Prop hunt: unos se disfrazan de bloques del mapa y otros los buscan. Cada tiro fallado le cuesta vida al cazador. */
public final class PropHunt extends Game {
	public static final String TITLE = "PROP HUNT";
	private enum State { WAIT, HIDE, SEEK, END }
	private static final int HIDE = 30 * 20, SEEK = 210 * 20;
	private static final Identifier STILL = Armas.id("quieto");
	private static String lastMap = "";

	private Field arena;
	private State state = State.WAIT;
	private int timer, round, rounds;
	private Vec3 den = Vec3.ZERO; // de donde salen los cazadores
	private final Set<UUID> hunters = new HashSet<>();
	private final Map<UUID, BlockState> props = new HashMap<>();
	private final Map<UUID, BlockPos> locked = new HashMap<>();
	private final Map<UUID, Integer> points = new HashMap<>(), hunted = new HashMap<>(), changeAt = new HashMap<>(), whistleAt = new HashMap<>(), decoys = new HashMap<>();
	/** Señuelos y lo que había en su sitio. */
	private final Map<BlockPos, BlockState> fake = new HashMap<>();

	PropHunt(MinecraftServer server) { super(server, "ffa"); pickMap(); }

	private void pickMap() {
		var ids = new ArrayList<>(Field.IDS); ids.remove(lastMap);
		String id = Field.IDS.contains(Ffa.wanted) ? Ffa.wanted : ids.get(rnd.nextInt(ids.size()));
		lastMap = id;
		if (arena != null) arena.hold(false);
		arena = map("campo-" + id, () -> Field.build(id, level, rnd));
		arena.hold(true); redraw(); drawMap();
		server.setRespawnData(net.minecraft.world.level.storage.LevelData.RespawnData.of(level.dimension(), BlockPos.containing(arena.spawns.getFirst()), 0, 0));
		den = arena.spawns.get(rnd.nextInt(arena.spawns.size()));
		border(wide());
	}
	private double wide() { return 2 * Math.max(arena.halfX, arena.halfZ) + 10; }
	private void border(double size) { var b = level.getWorldBorder(); b.setCenter(arena.cx, 0); b.setSize(size); b.setSafeZone(0); b.setDamagePerBlock(0); b.setWarningBlocks(5); }

	// Consultas para las pruebas
	public String state() { return state.name(); }
	public Field field() { return arena; }
	public boolean hunter(ServerPlayer p) { return hunters.contains(p.getUUID()); }
	public BlockState disguise(ServerPlayer p) { return props.get(p.getUUID()); }
	public boolean still(ServerPlayer p) { return locked.containsKey(p.getUUID()); }
	public int points(ServerPlayer p) { return points.getOrDefault(p.getUUID(), 0); }
	public int fakes() { return fake.size(); }
	public int round() { return round; }
	public void skip() { timer = 1; }
	/** Para que las pruebas no dependan del sorteo. */
	public void force(ServerPlayer hunter) { all().forEach(p -> hunted.put(p.getUUID(), p == hunter ? -1 : 0)); round = 0; begin(); }

	private List<ServerPlayer> all() { return server.getPlayerList().getPlayers(); }
	private void score(ServerPlayer p, int n) { points.merge(p.getUUID(), n, Integer::sum); }

	// ---- papeles ----
	/** Deja al jugador con su tamaño, su velocidad y su aspecto de siempre. */
	static void human(ServerPlayer p) {
		p.getAttribute(Attributes.SCALE).setBaseValue(1); p.getAttribute(Attributes.STEP_HEIGHT).setBaseValue(.6); p.getAttribute(Attributes.CAMERA_DISTANCE).setBaseValue(4);
		p.removeEffect(MobEffects.INVISIBILITY); p.removeEffect(MobEffects.BLINDNESS); freeze(p, false);
	}
	private static void freeze(ServerPlayer p, boolean on) {
		for (var a : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) { var i = p.getAttribute(a); i.removeModifier(STILL); if (on) i.addTransientModifier(new AttributeModifier(STILL, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)); }
	}
	@Override String teamName(ServerPlayer p) { return props.containsKey(p.getUUID()) ? "armas_presas" : "armas_caza"; }
	@Override List<ServerPlayer> mates(ServerPlayer p) { boolean prey = props.containsKey(p.getUUID()); return all().stream().filter(o -> props.containsKey(o.getUUID()) == prey).toList(); }
	@Override public boolean canFight(ServerPlayer p) { return state == State.SEEK && hunters.contains(p.getUUID()); }
	@Override int regenDelay(ServerPlayer p) { return Integer.MAX_VALUE; }
	@Override boolean allowDamage(ServerPlayer p, ServerPlayer by) { return state == State.SEEK && (by == null || by != p && hunters.contains(by.getUUID()) && props.containsKey(p.getUUID())); }
	@Override public AABB body(ServerPlayer p) { return props.containsKey(p.getUUID()) ? new AABB(p.getX() - .5, p.getY(), p.getZ() - .5, p.getX() + .5, p.getY() + 1, p.getZ() + .5) : null; }

	private void send() {
		var msg = new Net.Disguises(props.entrySet().stream().map(e -> new Net.Disguise(e.getKey(), Block.getId(e.getValue()))).toList());
		for (ServerPlayer p : all()) if (ServerPlayNetworking.canSend(p, Net.Disguises.TYPE)) ServerPlayNetworking.send(p, msg);
	}

	/** Un bloque que pegue con el mapa para empezar. */
	private BlockState starter() {
		for (int i = 0; i < 400; i++) {
			Vec3 v = arena.spawns.get(rnd.nextInt(arena.spawns.size()));
			BlockPos p = BlockPos.containing(v).offset(rnd.nextInt(9) - 4, 0, rnd.nextInt(9) - 4);
			BlockState s = level.getBlockState(p);
			if (valid(s, p) && s.isCollisionShapeFullBlock(level, p)) return s;
		}
		return Blocks.BARREL.defaultBlockState();
	}
	private boolean valid(BlockState s, BlockPos p) { return s.getRenderShape() == RenderShape.MODEL && !s.is(Blocks.BARRIER) && !s.is(Blocks.BEDROCK) && !s.getCollisionShape(level, p).isEmpty(); }

	@Override void join(ServerPlayer p) {
		points.putIfAbsent(p.getUUID(), 0); hunted.putIfAbsent(p.getUUID(), 0);
		p.setGameMode(GameType.ADVENTURE);
		hunters.add(p.getUUID()); // si la ronda ha empezado, entra a cazar
		spawn(p);
		title(p, "Prop hunt", Field.title(arena.id) + (state == State.WAIT && all().size() < 2 ? " · faltan jugadores" : ""));
	}
	@Override void leave(ServerPlayer p) { var id = p.getUUID(); hunters.remove(id); props.remove(id); locked.remove(id); points.remove(id); hunted.remove(id); send(); }

	@Override void spawn(ServerPlayer p) {
		human(p); p.getInventory().clearContent(); p.setHealth(p.getMaxHealth()); hideName(p);
		boolean prey = props.containsKey(p.getUUID());
		List<Vec3> far = !prey ? arena.spawns.stream().filter(v -> v.distanceTo(den) < 8).toList() : arena.spawns.stream().filter(v -> v.distanceTo(den) > 28).toList();
		Vec3 at = far.isEmpty() ? den : far.get(rnd.nextInt(far.size()));
		put(p, at.x, at.y, at.z);
		if (prey) {
			p.getAttribute(Attributes.SCALE).setBaseValue(.55); p.getAttribute(Attributes.STEP_HEIGHT).setBaseValue(1.1); p.getAttribute(Attributes.CAMERA_DISTANCE).setBaseValue(8);
			p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, -1, 0, false, false));
			return;
		}
		Inv.give(p, gun("ump45", 3)); Inv.give(p, gun("p92", 0)); extra(p, "granada");
		for (int i = 0; i < 4; i++) p.getInventory().setItem(9 + i, new ItemStack(Armas.ITEMS.get(i < 3 ? "ammo_45" : "ammo_9"), 99));
		Inv.select(p, 0);
		if (state == State.HIDE) { freeze(p, true); p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, timer, 0, false, false)); }
	}

	// ---- rondas ----
	private void begin() {
		clean(); round++;
		if (round == 1) { rounds = Math.clamp(all().size(), 2, 4); points.replaceAll((k, v) -> 0); com.armas.Stats.clear(); }
		var order = new ArrayList<>(all()); Collections.shuffle(order); order.sort(Comparator.comparingInt(p -> hunted.getOrDefault(p.getUUID(), 0)));
		int n = Math.max(1, Math.round(order.size() / 3f));
		hunters.clear(); props.clear(); locked.clear(); decoys.clear(); changeAt.clear(); clues.clear();
		den = arena.spawns.get(rnd.nextInt(arena.spawns.size()));
		state = State.HIDE; timer = HIDE; border(wide());
		for (int i = 0; i < order.size(); i++) { var id = order.get(i).getUUID(); if (i < n) { hunters.add(id); hunted.merge(id, 1, Integer::sum); } else props.put(id, starter()); }
		for (ServerPlayer p : order) {
			p.setGameMode(GameType.ADVENTURE); if (p.isAlive()) spawn(p);
			if (hunters.contains(p.getUUID())) title(p, "Eres cazador", "Espera a que se escondan"); else title(p, "Escóndete", "Clic derecho en un bloque para copiarlo");
		}
		send();
	}
	private void clean() { fake.forEach((p, s) -> level.setBlock(p, s, 3)); fake.clear(); }

	private void end(boolean caught) {
		if (state != State.SEEK && state != State.HIDE) return;
		state = State.END; timer = 140;
		if (!caught) for (ServerPlayer p : all()) if (props.containsKey(p.getUUID())) score(p, 10);
		for (ServerPlayer p : all()) title(p, caught ? "Ganan los cazadores" : "Ganan las presas", round < rounds ? "Siguiente ronda en unos segundos" : "Fin de la partida");
	}
	private void next() {
		if (round < rounds && all().size() > 1) { begin(); return; }
		var best = all().stream().max(Comparator.comparingInt(this::points)).map(p -> p.getScoreboardName()).orElse("");
		summary("Gana " + best); // abre la votación; si gana este modo, sigue en otro mapa
		clean(); hunters.clear(); props.clear(); locked.clear(); all().forEach(p -> hunters.add(p.getUUID())); send();
		round = 0; state = State.WAIT; timer = 260; border(wide());
		for (ServerPlayer p : all()) if (p.isAlive()) spawn(p);
	}
	@Override void stop() {
		clean(); props.clear(); send(); arena.hold(false);
		for (ServerPlayer p : all()) human(p);
		level.getWorldBorder().setSize(5.9e7);
	}

	// ---- presas ----
	/** Desde dónde mira una presa: por encima de su bloque, para que no le tape; menos si hay techo. */
	public static Vec3 view(net.minecraft.world.entity.player.Player p) {
		Vec3 eye = p.getEyePosition();
		return eye.add(0, Math.max(0, p.level().clip(new ClipContext(eye, eye.add(0, 1.1, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation().y - eye.y - .2), 0);
	}
	@Override boolean use(ServerPlayer p, BlockPos pos) { return true; } // aquí no se abre ni se toca nada
	@Override public void prop(ServerPlayer p, int action) {
		var id = p.getUUID(); int now = server.getTickCount();
		if (!props.containsKey(id) || !p.isAlive() || state != State.HIDE && state != State.SEEK) return;
		switch (action) {
			case 0 -> {
				if (locked.remove(id) != null) { freeze(p, false); p.sendOverlayMessage(Component.literal("Ya puedes moverte")); return; }
				BlockPos cell = BlockPos.containing(p.getX(), p.getY() + .1, p.getZ());
				if (!p.onGround()) return;
				if (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) { p.sendOverlayMessage(Component.literal("Aquí no cabes: busca un hueco libre")); return; }
				locked.put(id, cell); freeze(p, true); p.setDeltaMovement(0, 0, 0); p.teleportTo(cell.getX() + .5, p.getY(), cell.getZ() + .5);
				p.sendOverlayMessage(Component.literal("Fijado: puedes mirar alrededor sin moverte"));
			}
			case 1 -> {
				if (changeAt.getOrDefault(id, 0) > now) return;
				Vec3 eye = view(p);
				var hit = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(9)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
				if (hit.getType() == HitResult.Type.MISS) return;
				BlockState s = level.getBlockState(hit.getBlockPos());
				if (!valid(s, hit.getBlockPos()) || s == props.get(id)) return;
				props.put(id, s); changeAt.put(id, now + 20); send();
				level.sendParticles(ParticleTypes.POOF, p.getX(), p.getY() + .5, p.getZ(), 8, .3, .3, .3, .02);
			}
			case 2 -> { if (state != State.SEEK || whistleAt.getOrDefault(id, 0) > now) return; whistleAt.put(id, now + 160); whistle(p); score(p, 3); p.sendOverlayMessage(Component.literal("Has silbado: +3 puntos")); }
			case 3 -> {
				if (decoys.getOrDefault(id, 0) >= 2) { p.sendOverlayMessage(Component.literal("Ya no te quedan señuelos")); return; }
				Vec3 d = p.getLookAngle().multiply(1, 0, 1).normalize().scale(1.4);
				BlockPos at = BlockPos.containing(p.getX() + d.x, p.getY() + .1, p.getZ() + d.z);
				if (!level.getBlockState(at).isAir() || level.getBlockState(at.below()).isAir() || all().stream().anyMatch(o -> !o.isSpectator() && o.getBoundingBox().intersects(new AABB(at)))) { p.sendOverlayMessage(Component.literal("Ahí no cabe un señuelo")); return; }
				fake.put(at, level.getBlockState(at)); level.setBlock(at, props.get(id), 3); decoys.merge(id, 1, Integer::sum);
				p.sendOverlayMessage(Component.literal("Señuelo colocado. Te quedan " + (2 - decoys.get(id))));
			}
			default -> {}
		}
	}
	/** Dónde ha sonado el último silbido de cada presa y hasta cuándo se marca en el mapa de los cazadores. */
	private record Clue(float x, float z, int until, boolean exact) {}
	private final Map<UUID, Clue> clues = new HashMap<>();
	@Override List<Net.Mark> marks(ServerPlayer p) {
		if (state != State.SEEK || !hunters.contains(p.getUUID())) return List.of();
		return clues.entrySet().stream().filter(e -> props.containsKey(e.getKey()) && e.getValue().until > server.getTickCount()).map(e -> new Net.Mark(e.getValue().exact ? Net.ENEMY : Net.CLUE, e.getValue().x, e.getValue().z, "Silbido")).toList();
	}
	private void whistle(ServerPlayer p) {
		boolean exact = timer < 45 * 20; double off = exact ? 0 : 7;
		clues.put(p.getUUID(), new Clue((float) (p.getX() + (rnd.nextDouble() * 2 - 1) * off), (float) (p.getZ() + (rnd.nextDouble() * 2 - 1) * off), server.getTickCount() + 100, exact));
		level.playSound(null, p.getX(), p.getY() + .5, p.getZ(), Sounds.get("whistle" + (1 + rnd.nextInt(3))), SoundSource.PLAYERS, 2.6f, .9f + rnd.nextFloat() * .2f);
	}

	// ---- cazadores ----
	@Override public void missed(ServerPlayer p, BlockPos at) {
		if (!canFight(p) || !p.isAlive()) return;
		float cost = .4f;
		if (fake.containsKey(at)) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(at)), at.getX() + .5, at.getY() + .5, at.getZ() + .5, 40, .3, .3, .3, .05);
			level.setBlock(at, fake.remove(at), 3); cost = 3; p.sendOverlayMessage(Component.literal("Era un señuelo"));
		}
		if (p.getHealth() > cost) p.setHealth(p.getHealth() - cost); else { title(p, "", "Demasiados tiros fallados"); p.kill(level); }
	}
	@Override void death(LivingEntity victim, ServerPlayer killer) {
		if (!(victim instanceof ServerPlayer p) || props.remove(p.getUUID()) == null) return;
		locked.remove(p.getUUID()); hunters.add(p.getUUID()); send();
		if (killer != null && killer != p) { score(killer, 10); killer.heal(8); }
		if (props.isEmpty()) end(true); else for (ServerPlayer o : all()) o.sendSystemMessage(Component.literal(p.getScoreboardName() + " ha caído y ahora caza. Quedan " + props.size()));
	}

	@Override void tick() {
		int now = server.getTickCount(); timer--;
		if (now % 20 == 0) { board(); if (now % 60 == 0) send(); }
		switch (state) {
			case WAIT -> { if (all().size() < 2) { timer = Math.max(timer, 100); if (now % 40 == 0) all().forEach(p -> p.sendOverlayMessage(Component.literal("Hacen falta al menos 2 jugadores"))); } else if (timer <= 0) { if (round == 0 && !points.values().stream().allMatch(v -> v == 0)) pickMap(); begin(); } }
			case HIDE -> {
				if (props.isEmpty()) { end(true); return; }
				if (hunters.isEmpty()) { end(false); return; }
				if (timer % 20 == 0) for (ServerPlayer p : all()) p.sendOverlayMessage(Component.literal(hunters.contains(p.getUUID()) ? "Se están escondiendo: " + timer / 20 + " s" : "Escóndete: " + timer / 20 + " s"));
				if (timer > 0) break;
				state = State.SEEK; timer = SEEK; var b = level.getWorldBorder(); b.lerpSizeBetween(b.getSize(), 34, SEEK, level.getGameTime());
				for (ServerPlayer p : all()) { if (hunters.contains(p.getUUID())) { freeze(p, false); p.removeEffect(MobEffects.BLINDNESS); title(p, "¡A cazar!", "Cada tiro fallado te quita vida"); } else title(p, "", "Los cazadores han salido"); }
			}
			case SEEK -> {
				if (props.isEmpty()) { end(true); return; }
				if (hunters.isEmpty() || timer <= 0) { end(false); return; }
				// Pistas cada vez más seguidas: sin ellas, buscar un bloque quieto sería cuestión de suerte
				int every = timer > 140 * 20 ? 400 : timer > 45 * 20 ? 240 : 120;
				for (ServerPlayer p : all()) {
					if (!p.isAlive()) continue;
					boolean prey = props.containsKey(p.getUUID());
					if (prey && timer % 200 == 0) score(p, 1);
					if (prey && (timer + (p.getId() * 37 & 63)) % every == 0) whistle(p);
					double out = -level.getWorldBorder().getDistanceToBorder(p);
					if (out > 0 && now % 20 == 0) { p.hurtServer(level, level.damageSources().outOfBorder(), 1); p.sendOverlayMessage(Component.literal("Fuera de la zona: vuelve hacia el centro")); }
				}
			}
			case END -> { if (timer <= 0) next(); }
		}
		for (ServerPlayer p : List.copyOf(all())) {
			if (!p.isAlive() || p.isSpectator()) continue;
			if (p.getY() < Field.Y - 12) { spawn(p); continue; }
			BlockPos c = locked.get(p.getUUID());
			if (c != null && now % 10 == 0 && Math.hypot(p.getX() - c.getX() - .5, p.getZ() - c.getZ() - .5) > .05) p.teleportTo(c.getX() + .5, p.getY(), c.getZ() + .5);
		}
	}

	private void board() {
		List<String> lines = new ArrayList<>();
		if (state == State.WAIT) lines.add(all().size() < 2 ? "Faltan jugadores" : "Empieza en " + Math.max(0, timer / 20));
		else {
			lines.add("Ronda " + round + " de " + rounds + " · " + String.format("%d:%02d", Math.max(0, timer) / 1200, Math.max(0, timer) / 20 % 60));
			lines.add("Presas: " + props.size() + " · Caza: " + hunters.size());
		}
		all().stream().filter(p -> points.containsKey(p.getUUID())).sorted(Comparator.comparingInt(p -> -points(p))).limit(6).forEach(p -> lines.add(points(p) + "  " + p.getScoreboardName()));
		sendBoard(TITLE, lines);
	}

	@Override Net.MapImage drawMap() { return map("plano-" + arena.id, () -> MapDraw.draw(level, Field.title(arena.id), arena.cx - arena.halfX - 8, -arena.halfZ - 8, 2 * arena.halfX + 17, 2 * arena.halfZ + 17, arena.planTop, false)); }
}
