package com.armas.test;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.client.GunClient;
import com.armas.client.MenuScreen;
import com.armas.game.Game;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;

public class GunTest implements FabricClientGameTest {
	private final List<String> failures = new ArrayList<>();
	private ClientGameTestContext ctx;
	private Husk dummy;

	/** Con -Darmas.watch=true va a velocidad real para poder verlo. */
	private void pause(int ticks) {
		for (int i = 0; i < ticks; i++) {
			long start = System.nanoTime();
			ctx.waitTick();
			long left = 50 - (System.nanoTime() - start) / 1_000_000;
			if (Boolean.getBoolean("armas.watch") && left > 0) try { Thread.sleep(left); } catch (InterruptedException e) { throw new RuntimeException(e); }
		}
	}

	private void hold(net.fabricmc.fabric.api.client.gametest.v1.TestInput in, int ticks) {
		in.holdKey(op -> op.keyAttack);
		pause(ticks);
		in.releaseKey(op -> op.keyAttack);
	}

	private void check(String name, boolean ok, Object got) {
		System.out.println("[ARMAS-TEST] " + (ok ? "OK    " : "FALLO ") + name + " -> " + got);
		ctx.runOnClient(mc -> { if (mc.player != null) mc.gui.hud.getChat().addClientSystemMessage(Component.literal((ok ? "§a[OK] " : "§c[FALLO] ") + name + " -> " + got)); });
		if (!ok) failures.add(name + " -> " + got);
	}

	private void server(Consumer<ServerPlayer> run) {
		var done = ctx.computeOnClient(mc -> { var s = mc.getSingleplayerServer(); return s.submit(() -> run.accept(s.getPlayerList().getPlayers().getFirst())); });
		ctx.waitFor(mc -> done.isDone(), 100);
		done.join();
		pause(3);
	}

	private void hold(String gun, String... attachments) {
		server(p -> {
			p.getInventory().clearContent();
			ItemStack s = Armas.loaded((GunItem) Armas.ITEMS.get(gun));
			for (int i = 0; i < attachments.length; i++) if (!attachments[i].isEmpty()) GunItem.setAttachment(s, GunItem.SLOTS.charAt(i), attachments[i]);
			p.getInventory().setItem(p.getInventory().getSelectedSlot(), s);
			p.getInventory().setItem(20, new ItemStack(Armas.ITEMS.get("ammo_" + ((GunItem) s.getItem()).stats.ammo()), 50));
		});
		pause(16);
	}

	private void target(double aimHeight) {
		server(p -> {
			if (dummy != null) dummy.discard();
			p.teleportTo(0.5, 64, 9.5);
			dummy = EntityTypes.HUSK.create(p.level(), EntitySpawnReason.EVENT);
			dummy.snapTo(0.5, 64, -0.5, 0, 0);
			dummy.setNoAi(true); dummy.setBaby(false);
			p.level().addFreshEntity(dummy);
		});
		look(aimHeight);
	}

	private void look(double h) {
		ctx.runOnClient(mc -> { mc.player.setYRot(180); mc.player.setXRot((float) Math.toDegrees(Math.atan2(mc.player.getEyeY() - 64 - h, 10))); });
		pause(2);
	}

	private void view(String name, double x, double y, double z, float yaw, float pitch) {
		server(p -> p.teleportTo(x, y, z));
		ctx.runOnClient(mc -> { mc.player.setYRot(yaw); mc.player.setXRot(pitch); });
		pause(30);
		ctx.takeScreenshot(name);
	}

	private String screen() { return ctx.computeOnClient(mc -> mc.gui.screen() == null ? "ninguna" : mc.gui.screen().getClass().getSimpleName()); }

	/** Sale como el botón del menú de pausa y comprueba que se vuelve al menú propio. */
	private void exit() {
		ctx.runOnClient(mc -> mc.disconnectFromWorld(Component.literal("fin")));
		String now = screen(); // el arnés aplaza disconnect() y luego repone su pantalla: cuenta la inmediata
		pause(20);
		check("al salir vuelve al menu", now.equals("MenuScreen"), now);
		System.setProperty("armas.menuOriginal", "true");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
		pause(2);
		System.out.println("[ARMAS-TEST] pantalla final: " + screen());
	}

	private int ammo() { return ctx.computeOnClient(mc -> GunItem.ammo(mc.player.getMainHandItem())); }

	@Override
	public void runTest(ClientGameTestContext context) {
		if ("zombies".equals(System.getProperty("armas.modo"))) { new ZombiesTest().runTest(context); return; }
		ctx = context;
		ctx.runOnClient(mc -> org.lwjgl.sdl.SDLVideo.SDL_RaiseWindow(mc.getWindow().handle()));
		ctx.waitForScreen(MenuScreen.class);
		pause(20);
		ctx.takeScreenshot("01_menu");
		if (System.getProperty("armas.manifest") != null) try {
			String v = com.armas.client.Updater.newer();
			check("detecta version nueva", "9.9.9".equals(v), v);
			var exe = com.armas.client.Updater.installer();
			check("baja y verifica el instalador", java.nio.file.Files.size(exe) > 10000, java.nio.file.Files.size(exe) + " bytes");
		} catch (Exception e) { check("actualizador", false, e); }
		ctx.runOnClient(mc -> new MenuScreen() {{ init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()); }}.play("ffa"));
		ctx.waitFor(mc -> mc.player != null && mc.level != null && Game.active() && mc.gui.screen() == null, 1200);
		pause(80);
		ctx.takeScreenshot("03_partida");
		ctx.setScreen(() -> new Screen(Component.literal("galeria")) {
			@Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
				g.fill(0, 0, width, height, 0xFF7A8088);
				int i = 0; float s = width / 8f / 20;
				for (GunItem gun : Armas.GUNS) {
					g.pose().pushMatrix(); g.pose().translate((i % 8) * width / 8f + 3, (i / 8) * height / 6f + 1); g.pose().scale(s, s);
					ItemStack st = Armas.loaded(gun);
					if (i % 2 == 1) for (char c : gun.stats.slots().toCharArray()) GunItem.setAttachment(st, c, switch (c) { case 'S' -> "x4"; case 'M' -> "silencer"; case 'G' -> "vertical"; case 'C' -> "extmag"; default -> "tacstock"; });
					g.item(st, 0, 0); g.pose().popMatrix(); i++;
				}
			}
		});
		pause(30);
		ctx.takeScreenshot("02_galeria");
		ctx.setScreen(() -> null);
		pause(3);
		check("LAN abierta", ctx.computeOnClient(mc -> mc.getSingleplayerServer().isPublished()), "publicada");
		check("aparece armado", ctx.computeOnClient(mc -> !GunClient.gun().isEmpty()), "arma en mano");

		if (Boolean.getBoolean("armas.corta")) { pause(60);
			ctx.waitFor(mc -> com.armas.client.Invite.address() != null, 400);
			ctx.takeScreenshot("20_aviso");
			ctx.setScreen(() -> new net.minecraft.client.gui.screens.PauseScreen(true));
			pause(10); ctx.takeScreenshot("21_pausa");
			check("boton de copiar", ctx.computeOnClient(mc -> net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(mc.gui.screen()).stream().anyMatch(w -> w.getMessage().getString().startsWith("Copiar dirección: ") && w.getMessage().getString().endsWith(".e4mc.link"))), "visible con dirección");
			ctx.setScreen(() -> null); exit(); if (!failures.isEmpty()) throw new AssertionError("Fallos: " + failures); return; }
		var in = ctx.getInput();
		hold("akm"); target(1.0);
				in.holdKey(op -> op.keyUse); pause(12);
		ctx.takeScreenshot("04_akm_hierro");
		in.pressKey(op -> op.keyAttack); pause(8);
		float body = 20 - dummy.getHealth();
		check("AKM cuerpo ~9 (husk tiene algo de armadura)", body > 7.5 && body <= 9.5, body);
		check("gasta 1 bala", ammo() == 29, ammo());
		target(1.75);
		in.pressKey(op -> op.keyAttack); pause(8);
		check("AKM cabeza mata", !dummy.isAlive(), dummy.getHealth());
		hold("akm"); look(6);
		hold(in, 20); pause(6);
		check("AKM 600 dpm: 10 balas en 1 s", Math.abs(30 - ammo() - 10) <= 1, 30 - ammo());
		int before = ammo();
		in.releaseKey(op -> op.keyUse);
		in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_R); pause(25);
		ctx.takeScreenshot("05_recarga");
		pause(45);
		check("recarga completa", ammo() == 30, before + " -> " + ammo());
		hold("vector"); look(6);
		hold(in, 11); pause(6);
		check("Vector 1090 dpm: ~10 balas en 0,55 s", Math.abs(19 - ammo() - 10) <= 1, 19 - ammo());
		hold("vector"); target(1.0);
		in.holdKey(op -> op.keyUse); pause(8);
		hold(in, 5); pause(5);
		check("rafaga ignora invulnerabilidad", dummy.getHealth() < 7, dummy.getHealth());

		hold("m416", "reddot", "silencer", "vertical", "extmag", "tacstock"); target(1.0); pause(10);
		ctx.takeScreenshot("06_m416_puntorojo");
		hold("kar98k", "x4"); target(1.75); pause(10);
		ctx.takeScreenshot("07_kar98k_x4");
		in.releaseKey(op -> op.keyUse); pause(8);
		ctx.takeScreenshot("08_kar98k_cadera");
		hold("m416", "holo", "compensator", "angled", "quickmag", "tacstock"); pause(8);
		ctx.takeScreenshot("09_m416_cadera");
		ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); mc.player.setXRot(0); });
		pause(5); ctx.takeScreenshot("10_tercera_persona");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		hold("deagle"); ctx.takeScreenshot("11_deagle");
		server(p -> p.setGameMode(net.minecraft.world.level.GameType.SPECTATOR));
		view("12_mapa", 0.5, 125, 78.5, 180, 45);
		view("13_calle", 0.5, 67, 18.5, 165, 8);
		view("14_fachada", -6.5, 66, 11.5, 140, -5);
		view("15_salon", -11.5, 65.6, 0.5, 130, 12);
		view("17_callejon", -37.5, 68, 19.5, 150, 12);
		view("16_jardin", -33.5, 69, 10.5, 235, 15);
		exit();
		if (!failures.isEmpty()) throw new AssertionError("Fallos: " + failures);
	}
}
