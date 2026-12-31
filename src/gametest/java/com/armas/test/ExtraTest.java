package com.armas.test;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.client.GunClient;
import com.armas.client.KeyGuide;
import com.armas.client.MenuScreen;
import com.armas.game.Game;
import com.armas.game.Zombies;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Novedades de la 0.7: granadas, golpes, ráfagas, reanimar, potenciadores, enemigos y objetivo final. */
public class ExtraTest implements FabricClientGameTest {
	private final List<String> failures = new ArrayList<>();
	private ClientGameTestContext ctx;

	private void check(String name, boolean ok, Object got) {
		System.out.println("[ARMAS-TEST] " + (ok ? "OK    " : "FALLO ") + name + " -> " + got);
		if (!ok) failures.add(name + " -> " + got);
	}

	private void pause(int ticks) {
		for (int i = 0; i < ticks; i++) {
			long start = System.nanoTime();
			ctx.waitTick();
			long left = 50 - (System.nanoTime() - start) / 1_000_000;
			if (Boolean.getBoolean("armas.watch") && left > 0) try { Thread.sleep(left); } catch (InterruptedException e) { throw new RuntimeException(e); }
		}
	}

	private <T> T server(Function<ServerPlayer, T> run) {
		var done = ctx.computeOnClient(mc -> { var s = mc.getSingleplayerServer(); return s.submit(() -> run.apply(s.getPlayerList().getPlayers().stream().filter(o -> s.isSingleplayerOwner(o.nameAndId())).findFirst().orElseThrow())); });
		ctx.waitFor(mc -> done.isDone(), 100);
		return done.join();
	}

	private void look(float yaw, float pitch) { ctx.runOnClient(mc -> { mc.player.setYRot(yaw); mc.player.setXRot(pitch); }); }

	private Zombies game;
	/** Espera sin que los zombies estropeen lo que se está comprobando. */
	private void calm(int ticks) { for (int i = 0; i < ticks; i += 3) { server(p -> { game.alive().forEach(z -> z.discard()); return 0; }); pause(3); } }
	private Vec3 base;
	private int count(String id) { return server(p -> { int n = 0; for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).is(Armas.ITEMS.get(id))) n += p.getInventory().getItem(i).getCount(); return n; }); }
	private void clean() { server(p -> { game.alive().forEach(z -> z.discard()); com.armas.Grenades.clear(); p.setHealth(p.getMaxHealth()); p.teleportTo(base.x, base.y, base.z); return 0; }); }
	/** Un enemigo quieto delante de la cámara. */
	private Mob dummy(double dist) { return server(p -> { Vec3 d = p.getLookAngle().multiply(1, 0, 1).normalize().scale(dist); Mob z = game.spawn("normal", p.position().add(d)); z.setNoAi(true); return z; }); }
	private float hp(Mob z) { return server(p -> z.isAlive() ? z.getHealth() : 0f); }
	private void bot(ServerPlayer b, Vec3 at) { server(p -> { b.snapTo(at.x, at.y, at.z, 0, 0); return 0; }); }

	@Override
	public void runTest(ClientGameTestContext context) {
		ctx = context;
		ctx.waitForScreen(MenuScreen.class);
		ctx.runOnClient(mc -> { mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0); });
		ctx.runOnClient(mc -> new MenuScreen() {{ init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()); }}.play("zombies"));
		ctx.waitFor(mc -> mc.player != null && mc.level != null && Game.active() && mc.gui.screen() == null, 1200);
		pause(50);
		game = (Zombies) Game.current(); var in = ctx.getInput();
		base = game.start();
		// La dirección más despejada desde el centro
		float yaw = server(p -> { p.teleportTo(base.x, base.y, base.z); float best = 0; double far = 0; for (int a = 0; a < 360; a += 15) { Vec3 v = Vec3.directionFromRotation(0, a), e = p.getEyePosition().add(0, -1, 0); double d = p.level().clip(new net.minecraft.world.level.ClipContext(e, e.add(v.scale(12)), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getLocation().distanceTo(e); if (d > far) { far = d; best = a; } } System.out.println("[ARMAS-TEST] . despejado " + far); return best; });
		check("empieza con cuchillo y granadas", count("cuchillo") == 1 && count("granada") == 2, count("granada"));

		Mob z; float full;
		if (!"extra_b".equals(System.getProperty("armas.modo"))) {
		check("ayuda con el arma", ctx.computeOnClient(mc -> KeyGuide.text()).contains("disparar") && ctx.computeOnClient(mc -> KeyGuide.text()).contains("comprar"), ctx.computeOnClient(mc -> KeyGuide.text())); ctx.takeScreenshot("49_ayuda");
		in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_H); pause(4); check("H la oculta", !ctx.computeOnClient(mc -> KeyGuide.shown()) && ctx.computeOnClient(mc -> KeyGuide.text()).isEmpty(), ""); ctx.takeScreenshot("49_ayuda_oculta");
		in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_H); pause(4); check("y H la devuelve", ctx.computeOnClient(mc -> KeyGuide.shown()), "");
		in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_7); pause(4); check("la ayuda cambia con la granada en la mano", ctx.computeOnClient(mc -> KeyGuide.text()).startsWith("lanzar"), ctx.computeOnClient(mc -> KeyGuide.text())); in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_3); pause(4);
		look(yaw, 0); pause(4); z = dummy(2); look(yaw, 10); pause(4); full = hp(z);
		in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_V); pause(6);
		check("V golpea", hp(z) < full, full + " -> " + hp(z)); clean();

		look(yaw, 0); pause(4); z = dummy(4); look(yaw, 25); pause(3);
		in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_G); pause(4);
		check("G lanza una granada", server(p -> com.armas.Grenades.flying()) == 1 && count("granada") == 1, server(p -> com.armas.Grenades.flying()) + ", quedan " + count("granada"));
		pause(60); check("la granada explota y mata", hp(z) == 0, hp(z)); clean();
		server(p -> { for (String s : List.of("humo", "molotov", "aturdidora")) p.getInventory().add(new ItemStack(Armas.ITEMS.get(s))); return 0; }); pause(4);
		check("cada granada en su casilla", server(p -> { for (int i = 6; i < 9; i++) if (!(p.getInventory().getItem(i).getItem() instanceof com.armas.ThrowItem)) return false; return true; }), "");
		in.pressKey(o -> o.keyInventory); pause(12); ctx.takeScreenshot("50_equipo"); ctx.setScreen(() -> null); pause(3);
		for (String s : List.of("humo", "molotov", "aturdidora")) {
			clean(); server(p -> { for (int i = 6; i < 9; i++) p.getInventory().setItem(i, ItemStack.EMPTY); p.getInventory().setItem(6, new ItemStack(Armas.ITEMS.get(s))); return 0; });
			look(yaw, 20); pause(4); z = dummy(5); pause(18); full = hp(z);
			in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_G);
			pause(s.equals("aturdidora") ? 34 : 75); ctx.takeScreenshot("51_" + s); Mob q = z;
			if (s.equals("aturdidora")) check("la aturdidora ciega y frena", ctx.computeOnClient(mc -> GunClient.flashLeft(0)) > 0 && server(p -> q.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS)), ctx.computeOnClient(mc -> GunClient.flashLeft(0)));
			else check(s + " deja una zona", server(p -> com.armas.Grenades.areas()) == 1, "");
			if (s.equals("molotov")) { float f = hp(z); pause(40); check("el molotov quema", hp(z) < full, full + " -> " + f + " -> " + hp(z)); }
		}
		pause(60); clean();

		server(p -> { p.getInventory().setItem(0, Armas.loaded((GunItem) Armas.ITEMS.get("m416"))); com.armas.Inv.select(p, 0); return 0; }); pause(15);
		look(yaw, 0); int before = server(p -> GunItem.ammo(p.getMainHandItem()));
		in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_X); pause(3); String mode = ctx.computeOnClient(mc -> GunClient.modeName());
		in.pressKey(o -> o.keyAttack); pause(20);
		check("X pone ráfaga de tres", mode.equals("RÁFAGA") && before - server(p -> GunItem.ammo(p.getMainHandItem())) == 3, mode + ", " + (before - server(p -> GunItem.ammo(p.getMainHandItem()))));
		in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_X); pause(3); in.holdKey(o -> o.keyAttack); pause(15); in.releaseKey(o -> o.keyAttack); pause(3);
		check("tiro a tiro aunque se mantenga", before - server(p -> GunItem.ammo(p.getMainHandItem())) == 4, before - server(p -> GunItem.ammo(p.getMainHandItem())));

		// Estelas
		clean(); pause(12); look(yaw, 2); in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_X); pause(3); int lines = ctx.computeOnClient(mc -> com.armas.client.Tracers.drawn());
		in.holdKey(o -> o.keyAttack); ctx.waitTicks(3); ctx.takeScreenshot("51_trazadora_a"); ctx.waitTicks(2); ctx.takeScreenshot("51_trazadora_b"); in.releaseKey(o -> o.keyAttack); pause(5);
		check("las balas dejan estela", ctx.computeOnClient(mc -> com.armas.client.Tracers.drawn()) > lines, "");
		end(); return;
		}
		server(p -> { p.getInventory().setItem(0, Armas.loaded((GunItem) Armas.ITEMS.get("m416"))); com.armas.Inv.select(p, 0); return 0; }); pause(8);
		// Compañeros
		var ana = server(p -> Bots.join(p.level().getServer(), "Ana")); pause(10);
		bot(ana, base); clean(); server(p -> { Bots.loaded(ana); return 0; }); calm(45);
		check("se ve al que entra a media partida", ctx.computeOnClient(mc -> mc.level.players().size()) == 2, ctx.computeOnClient(mc -> mc.level.players().size()));
		check("los compañeros entran en la partida", server(p -> ana.level() == p.level() && !ana.isSpectator()), server(p -> ana.level().dimension().identifier()));
		server(p -> { p.hurtServer(p.level(), p.level().damageSources().generic(), 500); return 0; }); pause(8);
		check("con compañeros caes derribado", server(p -> p.isAlive() && game.isDown(p) && p.getPose() == net.minecraft.world.entity.Pose.SWIMMING), server(p -> p.getHealth() + " " + p.getPose()));
		int ammo = server(p -> GunItem.ammo(p.getMainHandItem())); in.pressKey(o -> o.keyAttack); pause(6);
		check("derribado no disparas", server(p -> GunItem.ammo(p.getMainHandItem())) == ammo, "");
		ctx.takeScreenshot("52_derribado");
		server(p -> { ana.setShiftKeyDown(true); ana.snapTo(p.getX() + 1, p.getY(), p.getZ(), 90, 0); return 0; });
		for (int i = 0; i < 90 && server(p -> game.isDown(p)); i += 5) { server(p -> { game.alive().forEach(k -> k.discard()); ana.setPose(net.minecraft.world.entity.Pose.CROUCHING); return 0; }); pause(5); }
		check("un compañero agachado te reanima", server(p -> !game.isDown(p) && p.getHealth() >= 9), server(p -> p.getHealth())); pause(5);
		check("te vuelves a poner en pie", server(p -> p.getPose()) == net.minecraft.world.entity.Pose.STANDING, server(p -> p.getPose()));
		server(p -> { ana.setShiftKeyDown(false); ana.setHealth(ana.getMaxHealth()); ana.hurtServer(p.level(), p.level().damageSources().generic(), 500); return 0; }); pause(4);
		check("y al revés, cae Ana", server(p -> game.isDown(ana)), server(p -> ana.getHealth()));
		server(p -> { ana.snapTo(base.x + 1.3, base.y, base.z, 0, 0); p.teleportTo(base.x, base.y, base.z); return 0; }); pause(3);
		look(server(p -> (float) Math.toDegrees(Math.atan2(-(ana.getX() - p.getX()), ana.getZ() - p.getZ()))), 40); in.holdKey(o -> o.keyShift); calm(30); ctx.takeScreenshot("53_reanimando"); calm(66); in.releaseKey(o -> o.keyShift);
		check("la reanimas agachándote", server(p -> !game.isDown(ana) && ana.isAlive()), server(p -> ana.getHealth()));

		clean(); server(p -> { Vec3 d = Vec3.directionFromRotation(0, yaw), r = new Vec3(-d.z, 0, d.x); Vec3 at = base.add(d.scale(3)).subtract(r.scale(2.5)); float ry = (float) Math.toDegrees(Math.atan2(-r.x, r.z)); ana.snapTo(at.x, at.y, at.z, ry, 0); ana.setYHeadRot(ry); ana.getInventory().setItem(0, Armas.loaded((GunItem) Armas.ITEMS.get("vector"))); ana.getInventory().setSelectedSlot(0); return 0; }); look(yaw, 5); pause(10);
		for (int i = 0; i < 6; i++) { server(p -> { try { var f = com.armas.Combat.class.getDeclaredMethod("fire", ServerPlayer.class, com.armas.Net.Fire.class); f.setAccessible(true); f.invoke(null, ana, new com.armas.Net.Fire(ana.getYRot(), 0, true)); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } return 0; }); ctx.takeScreenshot("53_rafaga_" + i); ctx.waitTick(); }
		// Potenciadores
		clean(); server(p -> { p.getMainHandItem().set(Armas.AMMO, 1); game.drop("municion", p.position()); return 0; }); pause(8);
		check("munición máxima", server(p -> GunItem.ammo(p.getMainHandItem())) == 30, server(p -> GunItem.ammo(p.getMainHandItem())));
		int had = server(game::points); server(p -> { game.drop("dobles", p.position()); return 0; }); pause(6); server(p -> { game.addPoints(p, 10); return 0; });
		check("puntos dobles", server(game::points) == had + 20, server(game::points) - had);
		clean(); look(yaw, 0); pause(4); z = dummy(2.2); look(yaw, 10); Mob big = z; server(p -> { big.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(300); big.setHealth(300); game.drop("instantanea", p.position()); return 0; }); pause(8);
		in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_V); pause(8); check("baja instantánea", hp(z) == 0, hp(z));
		server(p -> { game.drop("dobles", p.position().add(Vec3.directionFromRotation(0, yaw).scale(4))); return 0; }); pause(6); ctx.takeScreenshot("54_potenciador");

		// Enemigos nuevos
		clean(); Mob dog = server(p -> game.spawn("perro", p.position().add(Vec3.directionFromRotation(0, yaw).scale(6)))); float life = server(p -> p.getHealth()); pause(12); ctx.takeScreenshot("55_perro"); pause(60);
		check("el perro ataca", server(p -> p.getHealth() < p.getMaxHealth() || ana.getHealth() < ana.getMaxHealth()), life + " -> " + server(p -> p.getHealth()) + ", a " + server(p -> dog.distanceTo(p)));
		clean(); server(p -> { ana.setHealth(20); Mob s = game.spawn("escupidor", p.position().add(Vec3.directionFromRotation(0, yaw).scale(7))); s.setNoAi(true); return 0; }); pause(95);
		check("el escupidor hiere de lejos", server(p -> p.getHealth() < p.getMaxHealth() || ana.getHealth() < ana.getMaxHealth()), server(p -> p.getHealth())); ctx.takeScreenshot("56_escupidor");
		clean(); Mob boom = server(p -> game.spawn("explosivo", p.position().add(Vec3.directionFromRotation(0, yaw).scale(5)))); pause(90);
		check("el explosivo revienta al llegar", server(p -> !boom.isAlive() && (p.getHealth() < p.getMaxHealth() || ana.getHealth() < ana.getMaxHealth())), server(p -> p.getHealth())); clean();

		// Objetivo
		check("sin energía no hay ventajas", server(p -> { game.addPoints(p, 9000); double[] v = game.find("vida", ""); return v != null; }) && press("vida") && server(p -> p.getMaxHealth()) == 20, server(p -> p.getMaxHealth()));
		press("energia"); check("energía", server(p -> game.goal()).startsWith("Piezas de radio: 0"), server(p -> game.goal()));
		press("vida"); check("con energía sí", server(p -> p.getMaxHealth()) > 20, server(p -> p.getMaxHealth()));
		for (int i = 0; i < 3; i++) press("pieza"); check("tres piezas", server(p -> game.goal()).startsWith("Usad la radio"), server(p -> game.goal()));
		press("radio"); check("rescate en marcha", server(p -> game.goal()).startsWith("Resistid"), server(p -> game.goal())); ctx.takeScreenshot("57_rescate");
		server(p -> { game.soon(); return 0; }); pause(60);
		check("aparece el Titán con su barra", server(p -> game.titan() != null && game.titan().isAlive()) && ctx.computeOnClient(mc -> GunClient.boss().name()).equals("TITÁN"), server(p -> game.goal())); ctx.takeScreenshot("57b_titan");
		server(p -> { p.setHealth(p.getMaxHealth()); game.titan().kill(p.level()); return 0; }); pause(10);
		check("al caer hay que huir", server(p -> game.finale() == 2 && game.goal().startsWith("¡A la salida")) && ctx.computeOnClient(mc -> GunClient.pins().stream().anyMatch(q -> q.label().equals("SALIDA"))), server(p -> game.goal())); ctx.takeScreenshot("57c_huida");
		server(p -> { game.alive().forEach(k -> k.discard()); var e = game.exit(); p.teleportTo(e.x, e.y, e.z); ana.setHealth(20); ana.teleportTo(e.x + 1, e.y, e.z); return 0; }); pause(8);
		check("victoria con resumen", ctx.computeOnClient(mc -> GunClient.summaryShown()), ""); pause(40); ctx.takeScreenshot("58_resumen");
		pause(240); check("empieza otra partida", server(p -> game.goal()).equals("Encended la energía"), server(p -> game.goal()));
		server(p -> { p.hurtServer(p.level(), p.level().damageSources().generic(), 500); return 0; }); pause(5); boolean ko = server(p -> game.isDown(p));
		server(p -> { p.level().getServer().getPlayerList().remove(ana); return 0; }); pause(15);
		check("si no queda nadie en pie, se acaba", ko && server(p -> !game.isDown(p)), ko);
		end();
	}

	/** Va hasta un puesto y lo usa con clic derecho. */
	private boolean press(String kind) {
		double[] v = server(p -> { game.alive().forEach(k -> k.discard()); p.setHealth(p.getMaxHealth()); double[] q = game.find(kind, ""); if (q != null) p.teleportTo(q[0] + q[3] * 1.7, 64, q[2] + q[4] * 1.7); return q; });
		if (v == null) { check("existe " + kind, false, ""); return false; }
		pause(4); aim(v[0], v[1], v[2]); calm(12); String was = server(p -> game.goal());
		String sees = ctx.computeOnClient(mc -> { var h = mc.hitResult; return h == null ? "nada" : h instanceof net.minecraft.world.phys.BlockHitResult b ? mc.level.getBlockState(b.getBlockPos()).getBlock() + " en " + b.getBlockPos().toShortString() : h instanceof net.minecraft.world.phys.EntityHitResult e ? e.getEntity().getName().getString() : "?"; });
		ctx.getInput().pressKey(o -> o.keyUse); pause(34);
		System.out.println("[ARMAS-TEST] . " + kind + " en " + v[0] + "," + v[1] + "," + v[2] + " lado " + v[3] + "," + v[4] + " jugador " + server(p -> p.position()) + " mira " + sees + ": " + was + " -> " + server(p -> game.goal())); if (kind.equals("pieza") && was.equals(server(p -> game.goal()))) ctx.takeScreenshot("59_pieza");
		return true;
	}

	private void end() {
		ctx.runOnClient(mc -> mc.disconnectFromWorld(Component.literal("fin")));
		pause(20);
		System.setProperty("armas.menuOriginal", "true");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
		if (!failures.isEmpty()) throw new AssertionError("Fallos: " + failures);
	}

	private void aim(double x, double y, double z) { float[] a = server(p -> { double dx = x - p.getX(), dy = y - p.getEyeY(), dz = z - p.getZ(); return new float[] {(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))}; }); look(a[0], a[1]); }
}
