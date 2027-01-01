package com.armas.client;

import com.armas.Match;
import com.armas.Net;
import com.armas.game.Game;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;

/** El anfitrión elige el modo; todos pasan a él sin desconectarse. */
public class ModeScreen extends UiScreen {
	private static final String[][] MODES = {{"ffa", "TODOS CONTRA TODOS", "Gana quien llegue a 20 bajas"}, {"duel", "DUELO POR EQUIPOS", "Rojo contra azul, a 40 bajas"}, {"race", "CARRERA DE ARMAS", "Cada baja, un arma nueva"}, {"zombies", "ZOMBIES", "Cooperativo por rondas"}, {"royale", "BATTLE ROYALE", "Gana el último en pie"}, {"prop", "PROP HUNT", "Disfrázate de bloque o caza"}, {"sd", "BUSCAR Y DESTRUIR", "Bomba, rondas y una vida"}, {"flag", "CAPTURAR LA BANDERA", "Róbala y vuelve a tu base"}, {"dom", "DOMINIO", "Controla A, B y C"}, {"infect", "INFECTADOS", "Quien cae se pasa al otro bando"}, {"shuffle", "ARMAS AL AZAR", "Cambia para todos cada 30 s"}, {"heist", "ATRACO", "Asaltad el banco y huid juntos"}, {"lobby", "LOBBY", "Campo de tiro"}};

	private static int map; // 0 al azar
	private static String mapName() { return map == 0 ? "Al azar" : com.armas.game.Field.title(com.armas.game.Field.IDS.get(map - 1)); }
	private static String mapId() { return map == 0 ? "azar" : com.armas.game.Field.IDS.get(map - 1); }

	public ModeScreen() { super("Elegir modo"); }

	public static boolean canOpen(Minecraft mc) { return mc.getSingleplayerServer() != null && Game.active(); }

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (GunClient.MODE.matches(e)) { onClose(); return true; }
		return super.keyPressed(e);
	}

	private void option(GuiGraphicsExtractor g, String key, String name, String value, int x, int y, int w, Runnable less, Runnable more) {
		g.fill(x, y, x + w, y + 20, 0xB0101318); Ui.text(g, name, x + 6, y + 2, .6f, Ui.GRAY, 0); Ui.text(g, value, x + 6, y + 9, Math.min(1, (w - 42f) / Math.max(1, Ui.font().width(value))), Ui.WHITE, 0);
		button(g, key + ":menos", x + w - 32, y + 3, 14, 14, "<", false, less); button(g, key + ":mas", x + w - 16, y + 3, 14, 14, ">", false, more);
	}
	/** Cambia un ajuste y lo guarda. */
	private void tweak(Runnable r) { r.run(); Prefs.save(); Prefs.match(); }

	@Override
	protected void draw(GuiGraphicsExtractor g, float delta) {
		int n = 5, rows = (MODES.length + n - 1) / n, gap = 5, w = Math.min(122, (width - 20 - (n - 1) * gap) / n), h = Math.min(72, (height - 82 - (rows - 1) * gap) / rows), y = Math.max(26, (height - rows * (h + gap) - 6) / 2), maps = com.armas.game.Field.IDS.size() + 1;
		g.fill(0, 0, width, height, 0x70101318);
		Ui.text(g, "ELIGE MODO", width / 2f, y - 21, 1.6f, Ui.WHITE, 1);
		for (int i = 0; i < MODES.length; i++) {
			int row = i / n, x = width / 2 - (n * w + (n - 1) * gap) / 2 + i % n * (w + gap), cy = y + row * (h + gap);
			String id = MODES[i][0];
			boolean hover = cell("modo:" + id, x, cy, w, h, () -> { ClientPlayNetworking.send(new Net.Mode(List.of("zombies", "royale", "heist", "lobby").contains(id) ? id : id + "@" + mapId())); onClose(); });
			g.blit(Ui.image("mini_" + id), x, cy, x + w, cy + h, 0, 1, 0, 1);
			g.fillGradient(x, cy + (hover ? 20 : 34), x + w, cy + h, 0x000C0E12, 0xF50C0E12);
			if (!hover) g.fill(x, cy, x + w, cy + h, 0x380C0E12);
			g.outline(x, cy, w, h, hover ? Ui.GOLD : Ui.LINE);
			Ui.text(g, MODES[i][1], x + 6, cy + h - 23, Math.min(1.05f, (w - 12f) / Ui.font().width(MODES[i][1])), hover ? Ui.GOLD : Ui.WHITE, 0);
			Ui.text(g, MODES[i][2], x + 6, cy + h - 11, Math.min(.75f, (w - 12f) / Ui.font().width(MODES[i][2])), 0xFFC0C7CF, 0);
		}
		int bw = n * w + (n - 1) * gap, bx = width / 2 - bw / 2, by = y + rows * (h + gap) + 1, ow = (bw - 4 * 5) / 6; var p = Prefs.me; int auto = Match.MAX + 2;
		option(g, "bots", "BOTS", p.bots < 0 ? "Automático" : p.bots == 0 ? "Ninguno" : "" + p.bots, bx, by, ow, () -> tweak(() -> p.bots = p.bots < 0 ? Match.MAX : p.bots - 1), () -> tweak(() -> p.bots = (p.bots + 2) % auto - 1));
		option(g, "nivel", "DIFICULTAD", Match.LEVELS.get(p.level), bx + ow + 4, by, ow, () -> tweak(() -> p.level = (p.level + 3) % 4), () -> tweak(() -> p.level = (p.level + 1) % 4));
		option(g, "largo", "DURACIÓN", Match.LENGTHS.get(p.length), bx + 2 * (ow + 4), by, ow, () -> tweak(() -> p.length = (p.length + 2) % 3), () -> tweak(() -> p.length = (p.length + 1) % 3));
		option(g, "juntos", "PERSONAS", p.together ? "Contra bots" : "Repartidas", bx + 3 * (ow + 4), by, ow, () -> tweak(() -> p.together = !p.together), () -> tweak(() -> p.together = !p.together));
		option(g, "mapa", "MAPA", mapName(), bx + 4 * (ow + 4), by, ow, () -> map = (map + maps - 1) % maps, () -> map = (map + 1) % maps);
		option(g, "cielo", "TIEMPO", Match.SKIES.get(p.sky + 1), bx + 5 * (ow + 4), by, ow, () -> tweak(() -> p.sky = (p.sky + 6) % 6 - 1), () -> tweak(() -> p.sky = (p.sky + 2) % 6 - 1));
		Ui.text(g, "Los ajustes se aplican al elegir modo. El mapa vale para tiroteos y prop hunt; \"Contra bots\", también para battle royale.", width / 2f, by + 24, .65f, Ui.GRAY, 1);
	}
}
