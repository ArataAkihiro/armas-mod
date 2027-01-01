package com.armas.client;

import com.armas.Match;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Ajustes propios de cada jugador. Se guardan en config/armas-ajustes.json. */
public final class Prefs {
	static final int[] COLORS = {0xF4F6F8, 0x52F27A, 0x4FD8FF, 0xFF4B4B, 0xFFE14D, 0xFF6BE8};
	static final String[] COLOR_NAMES = {"Blanco", "Verde", "Azul", "Rojo", "Amarillo", "Rosa"};
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("armas-ajustes.json");
	/** Porcentajes: sensibilidad al apuntar y con miras de aumento, tamaño de la interfaz y de la mira. */
	int aim = 100, scope = 100, hud = 100, cross = 100, color = 0;
	boolean dot = false, shake = true, tracers = true;
	String address = ""; long leftAt;
	int bots = -1, level = 1, length = 1, sky = -1; boolean together = true;

	static Prefs me = load();
	private static Prefs load() {
		try { if (Files.exists(FILE)) { Prefs p = GSON.fromJson(Files.readString(FILE), Prefs.class); if (p != null) { p.fix(); return p; } } }
		catch (IOException | RuntimeException e) { ArmasClient.LOG.warn("Ajustes ilegibles: se usan los de siempre", e); }
		return new Prefs();
	}
	private void fix() { aim = Math.clamp(aim, 20, 200); scope = Math.clamp(scope, 20, 200); hud = Math.clamp(hud, 70, 140); cross = Math.clamp(cross, 50, 200); color = Math.clamp(color, 0, COLORS.length - 1); bots = Math.clamp(bots, -1, Match.MAX); level = Math.clamp(level, 0, 3); length = Math.clamp(length, 0, 2); sky = Math.clamp(sky, -1, 4); if (address == null) address = ""; }
	static void save() { me.fix(); try { Files.writeString(FILE, GSON.toJson(me)); } catch (IOException e) { ArmasClient.LOG.warn("No se pudieron guardar los ajustes", e); } }
	/** Lleva al servidor propio lo que eligió el anfitrión. Las pruebas fijan los bots aparte. */
	static void match() { if (System.getProperty("armas.bots") == null) Match.bots = me.bots; if (System.getProperty("armas.sky") == null) Match.sky = me.sky; Match.level = me.level; Match.length = me.length; Match.together = me.together; }
	static int color() { return 0xE0000000 | COLORS[me.color]; }
	/** Si se cortó una partida ajena hace poco. */
	static boolean canReturn() { return !me.address.isEmpty() && System.currentTimeMillis() - me.leftAt < 300_000; }
	// Para las pruebas
	public static void set(String what, int v) { switch (what) { case "hud" -> me.hud = v; case "color" -> me.color = v; case "aim" -> me.aim = v; default -> throw new IllegalArgumentException(what); } me.fix(); }
}
