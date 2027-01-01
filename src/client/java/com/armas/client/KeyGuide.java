package com.armas.client;

import com.armas.GunItem;
import com.armas.HealItem;
import com.armas.MeleeItem;
import com.armas.Net;
import com.armas.ThrowItem;
import com.armas.game.Game;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;

/** Leyenda translúcida con las teclas útiles en cada momento. Se oculta con su propia tecla y se recuerda. */
public final class KeyGuide {
	private record Row(String key, String what) {}
	private static final Path HIDDEN = FabricLoader.getInstance().getConfigDir().resolve("armas-sin-ayuda");
	private static boolean shown = !Files.exists(HIDDEN);
	private static long toggled;
	private static List<Row> last = List.of();

	// Para las pruebas
	public static boolean shown() { return shown; }
	public static String text() { return String.join(", ", last.stream().map(Row::what).toList()); }

	static void toggle() {
		shown = !shown; toggled = System.currentTimeMillis();
		try { if (shown) Files.deleteIfExists(HIDDEN); else if (!Files.exists(HIDDEN)) Files.createFile(HIDDEN); }
		catch (IOException e) { ArmasClient.LOG.warn("No se pudo guardar la preferencia de la ayuda", e); }
	}

	static String name(KeyMapping k) {
		return switch (k.saveString()) { case "key.mouse.left" -> "Clic izq."; case "key.mouse.right" -> "Clic der."; case "key.mouse.middle" -> "Rueda"; case "key.keyboard.left.shift" -> "Mayús"; case "key.keyboard.left.control" -> "Ctrl"; case "key.keyboard.space" -> "Espacio"; default -> k.getTranslatedKeyMessage().getString(); };
	}

	private static List<Row> rows(Minecraft mc, LocalPlayer p) {
		List<Row> r = new ArrayList<>();
		var o = mc.options; String title = GunClient.board.title();
		boolean lobby = title.equals(Game.LOBBY_TITLE), zombies = title.startsWith("ZOMBIES") || title.startsWith("RONDA");
		if (GunClient.last() != null) return r;
		if (p.isSpectator()) { add(r, o.keyUp, "moverte"); add(r, GunClient.MAP, "mapa"); add(r, o.keyPlayerList, "jugadores"); return r; }
		if (GunClient.downed()) { add(r, o.keyUp, "arrastrarte"); add(r, GunClient.MAP, "mapa"); return r; }
		if (p.isFallFlying()) { r.add(new Row("Ratón", "dirigir la caída")); add(r, GunClient.MAP, "mapa"); return r; }
		var car = GunClient.vehicle(); String ride = name(o.keySwapOffhand);
		if (car != null && car.plane()) { add(r, o.keyJump, "saltar"); r.add(new Row("Ratón", "mirar")); add(r, GunClient.MAP, "ver la ruta"); return r; }
		if (Disguise.mine()) {
			add(r, o.keyUse, "copiar el bloque que miras"); add(r, o.keyAttack, "fijarte o soltarte"); r.add(new Row("1 - 6", "burlas: dan puntos y pistas")); add(r, GunClient.MELEE, "poner un señuelo"); add(r, GunClient.MAP, "mapa");
			return r;
		}
		if (car != null && car.getControllingPassenger() == p) {
			r.add(new Row(name(o.keyUp) + " / " + name(o.keyDown), "acelerar y dar marcha atrás")); r.add(new Row(name(o.keyLeft) + " / " + name(o.keyRight), "girar")); add(r, o.keyJump, "freno"); r.add(new Row(ride, "bajarte")); add(r, GunClient.MAP, "mapa");
			return r;
		}
		if (car != null) r.add(new Row(ride, "bajarte"));
		var held = p.getMainHandItem().getItem();
		if (held instanceof GunItem g) {
			add(r, o.keyAttack, "disparar"); add(r, o.keyUse, "apuntar"); add(r, GunClient.RELOAD, "recargar");
			if (GunClient.hasModes(g.stats)) add(r, GunClient.FIRE_MODE, "modo de disparo");
		} else if (held instanceof HealItem) { add(r, o.keyUse, "mantener para curarte"); r.add(new Row("1 - 3", "volver al arma")); }
		else if (held instanceof ThrowItem) { add(r, o.keyAttack, "lanzar"); r.add(new Row("1 - 3", "volver al arma")); }
		else if (held instanceof MeleeItem) { add(r, o.keyAttack, "golpear"); r.add(new Row("1 - 3", "volver al arma")); }
		if (car == null && held instanceof GunItem) r.add(new Row(name(GunClient.LEAN_LEFT) + " / " + name(GunClient.LEAN_RIGHT), "inclinarte"));
		if (car == null) add(r, GunClient.PRONE, GunClient.prone() ? "levantarte" : "tumbarte");
		if (p.isSprinting()) add(r, o.keyShift, "deslizarte");
		boolean grenade = false, melee = false, heal = false;
		for (int i = 3; i < 9; i++) { var s = p.getInventory().getItem(i).getItem(); grenade |= s instanceof ThrowItem; melee |= s instanceof MeleeItem; heal |= s instanceof HealItem; }
		if (grenade && !(held instanceof ThrowItem)) add(r, GunClient.THROW, "granada");
		if (melee && !(held instanceof MeleeItem)) add(r, GunClient.MELEE, "golpe");
		if (heal && !(held instanceof HealItem) && p.getHealth() < p.getMaxHealth()) r.add(new Row("4 / 5", "curarte"));
		if (zombies) add(r, o.keyUse, "comprar y usar");
		if (GunClient.pins().stream().anyMatch(q -> q.kind() == Net.PIN_ZONE) && title.equals("BUSCAR Y DESTRUIR")) add(r, o.keySwapOffhand, GunClient.status().text().startsWith("Ataca") ? "mantener: colocar bomba" : "mantener: desactivar bomba");
		if (title.equals("ATRACO")) add(r, o.keySwapOffhand, "mantener: tarjeta y taladro");
		if (title.equals("PROP HUNT") && held instanceof GunItem) add(r, o.keySwapOffhand, "escáner (3 por ronda)");
		if (Sky.dark() || Sky.lamp() > 0 || title.startsWith("RONDA")) add(r, GunClient.LAMP, Sky.lamp() == 0 ? "linterna" : Sky.lamp() == 1 ? "visión nocturna" : "apagar visión");
		if (door(mc, p)) add(r, o.keySwapOffhand, "abrir o cerrar la puerta");
		if (!lobby) add(r, o.keyPickItem, "señalar a tu equipo");
		add(r, o.keyInventory, "equipo");
		if (lobby) { if (ModeScreen.canOpen(mc)) add(r, GunClient.MODE, "elegir modo"); r.add(new Row("Esc", "invitar")); } else add(r, GunClient.MAP, "mapa");
		return r;
	}
	private static boolean door(Minecraft mc, LocalPlayer p) { var at = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(1.3)); return mc.level.getBlockState(net.minecraft.core.BlockPos.containing(at.x, at.y + .5, at.z)).getBlock() instanceof net.minecraft.world.level.block.DoorBlock; }
	private static void add(List<Row> r, KeyMapping k, String what) { r.add(new Row(name(k), what)); }

	static void draw(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int w, int h) {
		String key = name(GunClient.GUIDE);
		if (!shown) {
			last = List.of();
			if (System.currentTimeMillis() - toggled < 4000) Ui.text(g, "[" + key + "] mostrar ayuda", w - 10, h - 62, .75f, 0xB0F4F6F8, 2);
			return;
		}
		last = rows(mc, p);
		float s = .75f; int line = 9, wide = 0;
		for (Row r : last) wide = Math.max(wide, Math.round((Ui.font().width(r.key) + Ui.font().width(r.what)) * s) + 18);
		wide = Math.max(wide, Math.round(Ui.font().width(key + "ocultar ayuda") * s) + 18);
		int hh = last.size() * line + 17, x = w - 8 - wide, y = h - 56 - hh;
		g.fill(x, y, x + wide, y + hh, 0x58101318);
		int cy = y + 4;
		for (Row r : last) { row(g, r.key, r.what, x, cy, wide, s, 0xD0F2A93B, 0xC0F4F6F8); cy += line; }
		g.fill(x + 5, cy, x + wide - 5, cy + 1, 0x30FFFFFF);
		row(g, key, "ocultar ayuda", x, cy + 3, wide, s, 0x90F2A93B, 0x90F4F6F8);
	}
	private static void row(GuiGraphicsExtractor g, String key, String what, int x, int y, int wide, float s, int a, int b) { Ui.text(g, key, x + 5, y, s, a, 0); Ui.text(g, what, x + wide - 5, y, s, b, 2); }
}
