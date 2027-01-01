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

	private Field arena; private Scene scene;
	@Override public Scene scene() { return scene; }
	private State state = State.WAIT;
	private int timer, round, rounds;
	private Vec3 den = Vec3.ZERO; // de donde salen los cazadores
	private final Set<UUID> hunters = new HashSet<>();
	/** Disfraz de cada presa, como número de Props. */
	private final Map<UUID, Integer> props = new HashMap<>();
	private final Map<UUID, BlockPos> locked = new HashMap<>();
	private final Map<UUID, Integer> points = new HashMap<>(), hunted = new HashMap<>(), changeAt = new HashMap<>(), whistleAt = new HashMap<>(), decoys = new HashMap<>();
	/** Señuelos y lo que había en su sitio. */
	private final Map<BlockPos, BlockState> fake = new HashMap<>();
	private final Map<BlockPos, List<BlockPos>> whole = new HashMap<>();

	PropHunt(MinecraftServer server) { super(server, "ffa"); pickMap(); }

	private void pickMap() {
		var ids = new ArrayList<>(Field.IDS); ids.remove(lastMap);
		String id = Field.IDS.contains(Ffa.wanted) ? Ffa.wanted : ids.get(rnd.nextInt(ids.size()));
		lastMap = id;
		if (arena != null) { strip(); scene.close(); arena.hold(false); }
		arena = map("campo-" + id, () -> Field.build(id, level, rnd));
		arena.hold(true); scene = new Scene(level, arena, rnd, false); redraw(); drawMap(); furnish();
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
	public BlockState disguise(ServerPlayer p) { Integer c = props.get(p.getUUID()); return c == null ? null : Props.cells(c).values().iterator().next(); }
	public int look(ServerPlayer p) { return props.getOrDefault(p.getUUID(), 0); }
	public List<BlockPos> objects() { return decor.keySet().stream().toList(); }
	public int scans(ServerPlayer p) { return SCANS - scanned.getOrDefault(p.getUUID(), 0); }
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
	@Override public AABB body(ServerPlayer p) { return props.containsKey(p.getUUID()) ? Props.box(props.get(p.getUUID()), p.getX(), p.getY(), p.getZ()) : null; }

	private void send() {
		var msg = new Net.Disguises(props.entrySet().stream().map(e -> new Net.Disguise(e.getKey(), e.getValue())).toList());
		for (ServerPlayer p : all()) if (ServerPlayNetworking.canSend(p, Net.Disguises.TYPE)) ServerPlayNetworking.send(p, msg);
	}

	/** Un bloque que pegue con el mapa para empezar. */
	private int starter() {
		if (rnd.nextInt(3) == 0 && !decor.isEmpty()) return -1 - rnd.nextInt(Props.ALL.size());
		for (int i = 0; i < 400; i++) {
			Vec3 v = arena.spawns.get(rnd.nextInt(arena.spawns.size()));
			BlockPos p = BlockPos.containing(v).offset(rnd.nextInt(9) - 4, 0, rnd.nextInt(9) - 4);
			BlockState s = level.getBlockState(p);
			if (valid(s, p) && s.isCollisionShapeFullBlock(level, p)) return Block.getId(s);
		}
		return Block.getId(Blocks.BARREL.defaultBlockState());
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
		hunters.clear(); props.clear(); locked.clear(); decoys.clear(); changeAt.clear(); clues.clear(); scanned.clear(); scanAt.clear(); echoes.clear(); com.armas.Bots.all().forEach(b -> { com.armas.Bots.mind(b).forget(); com.armas.Bots.mind(b).jobAt = server.getTickCount(); });
		den = arena.spawns.get(rnd.nextInt(arena.spawns.size()));
		state = State.HIDE; timer = HIDE; border(wide());
		for (int i = 0; i < order.size(); i++) { var id = order.get(i).getUUID(); if (i < n) { hunters.add(id); hunted.merge(id, 1, Integer::sum); } else props.put(id, starter()); }
		for (ServerPlayer p : order) {
			p.setGameMode(GameType.ADVENTURE); if (p.isAlive()) spawn(p);
			if (hunters.contains(p.getUUID())) title(p, "Eres cazador", "Espera a que se escondan"); else title(p, "Escóndete", "Clic derecho en un bloque para copiarlo");
		}
		send();
	}
	private void clean() { fake.forEach((p, s) -> level.setBlock(p, s, 18)); fake.clear(); whole.clear(); com.armas.Nav.forget(); }

	// ---- objetos de varios bloques repartidos por el mapa ----
	private final Map<BlockPos, BlockState> decor = new HashMap<>();
	private void strip() { decor.forEach((p, s) -> level.setBlock(p, s, 18)); decor.clear(); com.armas.Nav.forget(); }
	private void furnish() {
		for (int k = 0; k < Props.ALL.size(); k++) for (int n = 0, tries = 0; n < 4 && tries < 160; tries++) {
			Vec3 v = arena.spawns.get(rnd.nextInt(arena.spawns.size())); BlockPos o = BlockPos.containing(v).offset(rnd.nextInt(19) - 9, 0, rnd.nextInt(19) - 9);
			List<BlockPos> cells = Props.at(-1 - k, o);
			boolean free = arena.spawns.stream().noneMatch(q -> q.distanceToSqr(Vec3.atBottomCenterOf(o)) < 9) && cells.stream().allMatch(c -> (c.getY() > o.getY() || !level.getBlockState(c.below()).getCollisionShape(level, c.below()).isEmpty()) && BlockPos.betweenClosedStream(c.offset(-1, 0, -1), c.offset(1, 1, 1)).allMatch(q -> level.getBlockState(q).isAir()));
			if (!free) continue;
			Props.cells(-1 - k).forEach((c, s) -> { decor.put(o.offset(c), level.getBlockState(o.offset(c))); level.setBlock(o.offset(c), s, 18); }); n++;
		}
	}

	// ---- burlas ----
	public record Taunt(String name, String sound, int points) {}
	public static final List<Taunt> TAUNTS = List.of(new Taunt("Silbido", "", 3), new Taunt("Aldeano", "entity.villager.celebrate", 4), new Taunt("Bruja", "entity.witch.celebrate", 5), new Taunt("Burro", "entity.donkey.ambient", 5), new Taunt("Campana", "block.bell.use", 6), new Taunt("Cuerno", "item.goat_horn.sound.0", 8));
	private void taunt(ServerPlayer p, int i) {
		int now = server.getTickCount(); var id = p.getUUID();
		if (i < 0 || i >= TAUNTS.size() || state != State.SEEK || whistleAt.getOrDefault(id, 0) > now) return;
		Taunt t = TAUNTS.get(i); whistleAt.put(id, now + 160); score(p, t.points); clue(p, t.points >= 6);
		if (t.sound.isEmpty()) level.playSound(null, p.getX(), p.getY() + .5, p.getZ(), Sounds.get("whistle" + (1 + rnd.nextInt(3))), SoundSource.PLAYERS, 2.6f, .9f + rnd.nextFloat() * .2f);
		else level.playSound(null, p.getX(), p.getY() + .5, p.getZ(), net.minecraft.sounds.SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace(t.sound)), SoundSource.PLAYERS, 2.6f, 1);
		p.sendOverlayMessage(Component.literal(t.name + ": +" + t.points + " puntos"));
	}

	// ---- escáner ----
	private static final int SCANS = 3, REACH = 13;
	private final Map<UUID, Integer> scanned = new HashMap<>(), scanAt = new HashMap<>();
	private record Echo(UUID by, Vec3 at, int until) {}
	private final List<Echo> echoes = new ArrayList<>();
	/** F: avisa de las presas cercanas y enseña por dónde andan, con algo de error. */
	@Override public void act(ServerPlayer p, boolean on) {
		super.act(p, on); var id = p.getUUID(); int now = server.getTickCount();
		if (!on || !canFight(p) || !p.isAlive() || scanAt.getOrDefault(id, 0) > now) return;
		if (scans(p) <= 0) { p.sendOverlayMessage(Component.literal("Ya no te quedan escaneos en esta ronda")); return; }
		scanned.merge(id, 1, Integer::sum); scanAt.put(id, now + 100);
		var near = all().stream().filter(o -> props.containsKey(o.getUUID()) && o.isAlive() && o.distanceTo(p) < REACH).toList();
		for (ServerPlayer o : near) { echoes.add(new Echo(id, o.position().add(rnd.nextDouble() * 4 - 2, .8, rnd.nextDouble() * 4 - 2), now + 90)); o.sendOverlayMessage(Component.literal("¡Te ha rozado un escáner!")); }
		for (int i = 0; i < 48; i++) { double a = i * Math.PI / 24; for (double r : new double[] {4, 8, REACH}) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX() + Math.cos(a) * r, p.getY() + .3, p.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0); }
		level.playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1, near.isEmpty() ? .8f : 1.8f);
		p.sendOverlayMessage(Component.literal((near.isEmpty() ? "Nada a menos de " + REACH + " m" : near.size() == 1 ? "Hay una presa muy cerca" : "Hay " + near.size() + " presas muy cerca") + " · escaneos: " + scans(p)));
	}
	@Override List<Net.Pin> pins(ServerPlayer p) { echoes.removeIf(e -> e.until < server.getTickCount()); return echoes.stream().filter(e -> e.by.equals(p.getUUID())).map(e -> new Net.Pin(Net.PIN_ENEMY, -1, (float) e.at.x, (float) e.at.y, (float) e.at.z, 0, "Presa cerca")).toList(); }

	// ---- bots ----
	@Override boolean fits() { return state == State.WAIT || state == State.END && round >= rounds; }
	@Override public boolean hostile(ServerPlayer a, ServerPlayer b) { return state == State.SEEK && hunters.contains(a.getUUID()) && props.containsKey(b.getUUID()); }
	/** Un bloque quieto pasa desapercibido salvo muy de cerca o recién silbado; uno que anda, no. */
	@Override public boolean spots(ServerPlayer b, LivingEntity e) {
		if (!(e instanceof ServerPlayer o) || !props.containsKey(o.getUUID()) || !com.armas.Bots.is(b)) return !(e instanceof ServerPlayer q) || !props.containsKey(q.getUUID());
		var m = com.armas.Bots.mind(b); if (m.target == e) return true;
		double d = b.distanceTo(o), k = 1 + com.armas.Match.level * .5; int now = server.getTickCount();
		boolean moving = o.position().subtract(o.xo, o.yo, o.zo).horizontalDistance() > .05; Clue c = clues.get(o.getUUID());
		double chance = moving ? d < 22 ? .25 : .06 : d < 3 ? .05 : d < 6 ? .015 : d < 10 && c != null && c.until > now ? .02 : 0;
		return rnd.nextDouble() < chance * k;
	}
	@Override public boolean rush(ServerPlayer b) { return props.containsKey(b.getUUID()); }
	@Override public Vec3 goal(ServerPlayer b, com.armas.Bots.Mind m) {
		if (hunters.contains(b.getUUID())) {
			if (state != State.SEEK) return null;
			var fresh = clues.entrySet().stream().filter(e -> props.containsKey(e.getKey()) && e.getValue().until > server.getTickCount() - 100).map(e -> e.getValue()).toList();
			if (!fresh.isEmpty() && rnd.nextInt(10) < 6) { Clue c = fresh.get(rnd.nextInt(fresh.size())); var cell = com.armas.Nav.of(level).cell(new Vec3(c.x, Field.Y + 1, c.z)); if (cell != null) return Vec3.atBottomCenterOf(cell); }
		}
		var w = level.getWorldBorder(); var in = arena.spawns.stream().filter(v -> w.isWithinBounds(v) && (hunters.contains(b.getUUID()) || v.distanceTo(den) > 22 || state == State.SEEK)).toList();
		return in.isEmpty() ? null : in.get(rnd.nextInt(in.size()));
	}
	/** Presa: va a un sitio, copia algo de alrededor y se planta. job: 0 de camino, 1 plantada. */
	@Override public boolean drives(ServerPlayer b, com.armas.Bots.Mind m) {
		var id = b.getUUID(); int now = server.getTickCount();
		if (!props.containsKey(id)) return state == State.HIDE || state == State.WAIT;
		if (state != State.HIDE && state != State.SEEK) return true;
		if (locked.containsKey(id)) {
			boolean near = all().stream().anyMatch(h -> hunters.contains(h.getUUID()) && h.distanceTo(b) < 16);
			boolean hurt = b.hurtTime > 0, out = level.getWorldBorder().getDistanceToBorder(b) < 1;
			if (state == State.SEEK && !near && rnd.nextInt(700) == 0) taunt(b, rnd.nextInt(TAUNTS.size()));
			if (hurt || out || !near && now - m.jobAt > 900 && rnd.nextInt(400) == 0) { prop(b, 0); m.forget(); m.jobAt = now; if (hurt) m.go(goal(b, m) == null ? b.position() : goal(b, m)); }
			return true;
		}
		m.target = null;
		if (m.goal != null && b.position().distanceTo(m.goal) > 2 && now - m.jobAt < 500 && !(state == State.HIDE && timer < 60)) return false;
		if (m.goal == null && now - m.jobAt > 20 && m.job == 0) { m.job = 1; m.jobAt = now; return false; }
		// Ha llegado: se parece a lo que tenga cerca y busca una casilla libre
		if (now % 5 != 0) return true;
		if (b.onGround()) {
			List<Integer> looks = new ArrayList<>();
			for (BlockPos q : BlockPos.betweenClosed(b.blockPosition().offset(-5, 0, -5), b.blockPosition().offset(5, 1, 5))) { BlockState s = level.getBlockState(q); int k = Props.match(level, q); if (k >= 0) looks.add(-1 - k); else if (valid(s, q) && s.isCollisionShapeFullBlock(level, q) && level.getBlockState(q.above()).isAir()) looks.add(Block.getId(s)); }
			if (!looks.isEmpty()) { props.put(id, looks.get(rnd.nextInt(looks.size()))); send(); }
			if (!room(b)) props.put(id, looks.stream().filter(c -> c >= 0).findFirst().orElse(Block.getId(Blocks.BARREL.defaultBlockState())));
			prop(b, 0); m.jobAt = now; m.job = 0; if (!locked.containsKey(id)) { m.goal = null; return false; }
		}
		return true;
	}
	private boolean room(ServerPlayer p) { return Props.at(props.get(p.getUUID()), BlockPos.containing(p.getX(), p.getY() + .1, p.getZ())).stream().allMatch(c -> level.getBlockState(c).getCollisionShape(level, c).isEmpty()); }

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
		clean(); strip(); props.clear(); send(); scene.close(); arena.hold(false);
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
				if (!room(p)) { p.sendOverlayMessage(Component.literal("Aquí no cabes: busca un hueco libre")); return; }
				locked.put(id, cell); freeze(p, true); p.setDeltaMovement(0, 0, 0); p.teleportTo(cell.getX() + .5, p.getY(), cell.getZ() + .5);
				p.sendOverlayMessage(Component.literal("Fijado: puedes mirar alrededor sin moverte"));
			}
			case 1 -> {
				if (changeAt.getOrDefault(id, 0) > now) return;
				Vec3 eye = view(p);
				var hit = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(9)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
				if (hit.getType() == HitResult.Type.MISS) return;
				BlockState s = level.getBlockState(hit.getBlockPos()); int big = Props.match(level, hit.getBlockPos()), code = big >= 0 ? -1 - big : Block.getId(s);
				if (big < 0 && !valid(s, hit.getBlockPos()) || code == props.get(id)) return;
				if (locked.remove(id) != null) freeze(p, false); // el nuevo puede no caber donde estabas
				props.put(id, code); changeAt.put(id, now + 20); send();
				level.sendParticles(ParticleTypes.POOF, p.getX(), p.getY() + .5, p.getZ(), 8, .3, .3, .3, .02);
			}
			case 2 -> taunt(p, 0);
			case 10, 11, 12, 13, 14, 15 -> taunt(p, action - 10);
			case 3 -> {
				if (decoys.getOrDefault(id, 0) >= 2) { p.sendOverlayMessage(Component.literal("Ya no te quedan señuelos")); return; }
				int code = props.get(id); Vec3 d = p.getLookAngle().multiply(1, 0, 1).normalize().scale(code < 0 ? 3.2 : 1.4);
				BlockPos at = BlockPos.containing(p.getX() + d.x, p.getY() + .1, p.getZ() + d.z);
				var cells = Props.at(code, at);
				if (level.getBlockState(at.below()).isAir() || cells.stream().anyMatch(c -> !level.getBlockState(c).isAir() || all().stream().anyMatch(o -> !o.isSpectator() && o.getBoundingBox().intersects(new AABB(c))))) { p.sendOverlayMessage(Component.literal("Ahí no cabe un señuelo")); return; }
				for (BlockPos c : cells) { fake.put(c, level.getBlockState(c)); whole.put(c, cells); } Props.cells(code).forEach((c, s) -> level.setBlock(at.offset(c), s, 18)); decoys.merge(id, 1, Integer::sum);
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
		clue(p, false);
		level.playSound(null, p.getX(), p.getY() + .5, p.getZ(), Sounds.get("whistle" + (1 + rnd.nextInt(3))), SoundSource.PLAYERS, 2.6f, .9f + rnd.nextFloat() * .2f);
	}
	private void clue(ServerPlayer p, boolean loud) {
		boolean exact = loud || timer < 45 * 20; double off = exact ? 0 : 7;
		clues.put(p.getUUID(), new Clue((float) (p.getX() + (rnd.nextDouble() * 2 - 1) * off), (float) (p.getZ() + (rnd.nextDouble() * 2 - 1) * off), server.getTickCount() + 100, exact));
	}

	// ---- cazadores ----
	@Override public void missed(ServerPlayer p, BlockPos at) {
		if (!canFight(p) || !p.isAlive()) return;
		float cost = .4f;
		if (fake.containsKey(at)) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(at)), at.getX() + .5, at.getY() + .5, at.getZ() + .5, 40, .3, .3, .3, .05);
			for (BlockPos c : whole.getOrDefault(at, List.of(at))) { level.setBlock(c, fake.remove(c), 18); whole.remove(c); } cost = 3; p.sendOverlayMessage(Component.literal("Era un señuelo"));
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
				state = State.SEEK; timer = com.armas.Match.scale(SEEK); var b = level.getWorldBorder(); b.lerpSizeBetween(b.getSize(), 34, timer, level.getGameTime());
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
