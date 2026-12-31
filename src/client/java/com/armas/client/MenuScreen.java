package com.armas.client;

import com.armas.game.Game;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Sustituye al menú de Minecraft: aquí solo se juega a los modos del mod. */
public class MenuScreen extends UiScreen {
	private static final String[] MAPS = {"fondo_ffa", "fondo_royale", "fondo_zombies"};
	public MenuScreen() { super("Armas"); }

	@Override protected void init() { Updater.check(); }

	/** Nuestros mapas, uno cada 9 segundos, con fundido. */
	static void backdrop(GuiGraphicsExtractor g, int w, int h, float light) {
		float t = (System.currentTimeMillis() % 1_000_000) / 1000f, k = t % 9;
		float fade = Math.min(1, Math.min(k, 9 - k) / .8f);
		Ui.cover(g, MAPS[(int) (t / 9) % MAPS.length], w, h, t, fade * light);
	}

	@Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) { backdrop(g, width, height, .85f); }

	@Override
	protected void draw(GuiGraphicsExtractor g, float delta) {
		int x = Math.max(28, width / 12), y = Math.max(14, height / 2 - 100);
		for (int i = 0; i < 12; i++) g.fill(0, 0, x + 120 + i * 18, height, 0x1A0C0E12); // sombra hacia la izquierda, para leer bien
		Ui.text(g, "ARMAS", x - 2, y, 5, Ui.GOLD, 0);
		Ui.text(g, "Shooter con amigos", x, y + 50, 1, 0xFFD5DAE0, 0);
		y += Prefs.canReturn() ? 62 : 74;
		if (Prefs.canReturn()) { entry(g, "menu:volver", x, y, "VOLVER A LA PARTIDA", "Se cortó hace poco: recuperas armas y puntos", () -> JoinScreen.connect(this, Prefs.me.address)); y += 30; }
		entry(g, "menu:crear", x, y, "CREAR PARTIDA", "Abre un lobby e invita a tus amigos", () -> play("lobby"));
		entry(g, "menu:unirse", x, y + 30, "UNIRSE A UN AMIGO", "Entra con su dirección", () -> minecraft.gui.setScreen(new JoinScreen(this)));
		entry(g, "menu:opciones", x, y + 60, "AJUSTES", "Mira, sensibilidad, controles y sonido", () -> minecraft.gui.setScreen(new PrefsScreen(this)));
		entry(g, "menu:salir", x, y + 90, "SALIR", "Hasta la próxima", () -> minecraft.stop());
		String v = "v" + FabricLoader.getInstance().getModContainer("armas").orElseThrow().getMetadata().getVersion().getFriendlyString();
		Ui.text(g, v, width - 10, height - 14, .85f, 0xFFC0C7CF, 2);
		Ui.text(g, minecraft.getUser().getName(), width - 10, 10, 1, Ui.WHITE, 2);
		if (Updater.available != null) {
			Ui.panel(g, width - 180, height - 66, 170, 46);
			Ui.text(g, "Hay una versión nueva", width - 172, height - 60, .95f, Ui.WHITE, 0);
			button(g, "menu:actualizar", width - 172, height - 44, 154, 18, "ACTUALIZAR A LA v" + Updater.available, true, Updater::run);
		}
	}

	public void play(String mode) {
		deleteOldMatches(); Prefs.match(); Prefs.me.address = "";
		String id = Game.PREFIX + mode + "-" + System.currentTimeMillis();
		var settings = new LevelSettings(id, GameType.ADVENTURE, new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), false, WorldDataConfiguration.DEFAULT);
		minecraft.createWorldOpenFlows().createFreshLevel(id, settings, new WorldOptions(0, false, false), reg -> {
			var flat = new FlatLevelGeneratorSettings(Optional.empty(), reg.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS), List.of());
			flat.updateLayers();
			return WorldPresets.createNormalWorldDimensions(reg).replaceOverworldGenerator(reg, new FlatLevelSource(flat));
		}, this);
	}

	/** Borra solo mundos creados por este menú (prefijo propio). */
	private void deleteOldMatches() {
		Path saves = minecraft.getLevelSource().getBaseDir();
		if (!Files.isDirectory(saves)) return;
		try (var worlds = Files.newDirectoryStream(saves, Game.PREFIX + "*")) {
			for (Path world : worlds) try (var files = Files.walk(world)) {
				for (Path f : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
			}
		} catch (IOException e) {
			ArmasClient.LOG.warn("No se pudo borrar una partida antigua", e);
		}
	}

	@Override public boolean shouldCloseOnEsc() { return false; }
}
