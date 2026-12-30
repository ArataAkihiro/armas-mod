package com.armas.client;

import com.armas.game.Game;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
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
public class MenuScreen extends Screen {
	public MenuScreen() { super(Component.literal("Armas")); }

	private Button update;
	private boolean updateShown;

	@Override
	public void tick() {
		if (Updater.available == null || updateShown) return;
		update.setMessage(Component.literal("Actualizar a la v" + Updater.available));
		updateShown = true;
		addRenderableWidget(update);
	}

	@Override
	protected void init() {
		int x = Math.max(24, width / 10), y = height / 2 - 40;
		Updater.check();
		update = Button.builder(Component.empty(), b -> Updater.run()).bounds(width - 220, height - 30, 200, 20).build();
		updateShown = false;
		add(x, y, "Todos contra todos", () -> play("ffa")).active = true;
		add(x, y + 24, "Zombies", () -> play("zombies"));
		add(x, y + 48, "Battle royale (en construcción)", () -> {}).active = false;
		add(x, y + 78, "Unirse a un amigo", () -> minecraft.gui.setScreen(new JoinMultiplayerScreen(this)));
		addRenderableWidget(Button.builder(Component.literal("Opciones"), b -> minecraft.gui.setScreen(new OptionsScreen(this, minecraft.options))).bounds(x, y + 102, 98, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Salir"), b -> minecraft.stop()).bounds(x + 102, y + 102, 98, 20).build());
	}

	private Button add(int x, int y, String text, Runnable run) {
		return addRenderableWidget(Button.builder(Component.literal(text), b -> run.run()).bounds(x, y, 200, 20).build());
	}

	public void play(String mode) {
		deleteOldMatches();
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

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		extractPanorama(g, delta);
		int x = Math.max(24, width / 10), y = height / 2 - 40;
		g.fill(0, 0, x + 224, height, 0xA0101216);
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.pose().pushMatrix();
		g.pose().translate(x, y - 52);
		g.pose().scale(4, 4);
		g.text(font, "ARMAS", 0, 0, 0xFFF2A93B);
		g.pose().popMatrix();
		g.text(font, "v" + FabricLoader.getInstance().getModContainer("armas").orElseThrow().getMetadata().getVersion().getFriendlyString(), x, height - 14, 0xFF9098A0);
	}
}
