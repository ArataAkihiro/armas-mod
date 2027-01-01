package com.armas.client;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.HealItem;
import com.armas.Net;
import com.armas.game.Game;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Todo lo que se ve durante la partida. */
public final class GunHud implements net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement {
	private record Kill(Net.Kill info, long at) {}
	private record Hurt(double x, double z, long at) {}
	private static final List<Kill> KILLS = new ArrayList<>();
	private static final List<Hurt> HURTS = new ArrayList<>();
	private static final String[] WINDS = {"S", "SO", "O", "NO", "N", "NE", "E", "SE"};
	private float pt;
	private int W, H;

	static void kill(Net.Kill k) { KILLS.addFirst(new Kill(k, System.currentTimeMillis())); while (KILLS.size() > 6) KILLS.removeLast(); }
	static void hurt(Net.Hurt h) { HURTS.add(new Hurt(h.x(), h.z(), System.currentTimeMillis())); }
	static void clear() { KILLS.clear(); HURTS.clear(); }
	// Para las pruebas
	public static int kills() { return KILLS.size(); }
	public static int hurts() { return HURTS.size(); }

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		pt = delta.getGameTimeDeltaPartialTick(true);
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) return;
		float k = Prefs.me.hud / 100f; W = Math.round(g.guiWidth() / k); H = Math.round(g.guiHeight() / k);
		g.pose().pushMatrix(); g.pose().scale(k, k);
		int w = W, h = H, cx = w / 2, cy = h / 2;
		long now = System.currentTimeMillis();
		boolean scoped = false;
		if (!p.isSpectator()) {
			ItemStack stack = GunClient.gun();
			boolean first = mc.options.getCameraType().isFirstPerson();
			danger(g, p, w, h, now);
			if (!stack.isEmpty()) {
				scoped = first && GunClient.overlay(pt);
				if (scoped) scope(g, w, h, cx, cy, GunItem.attachment(stack, 'S')); else sights(g, stack, first, cx, cy);
				weapon(g, stack, w, h);
			} else g.fill(cx, cy, cx + 1, cy + 1, Prefs.color());
			hitMark(g, cx, cy);
			directions(g, p, cx, cy, now);
			vitals(g, p, cx, h);
			ride(g, cx, h);
			if (Disguise.mine()) taunts(g, cx, h); else quick(g, p, cx, h);
			if (mc.gui.screen() == null) { prompts(g, mc, p, cx, cy); bandage(g, p, cx, cy); }
		} else if (GunClient.last() != null) replay(g, w, h, cx);
		else {
			Ui.panel(g, cx - 80, h - 34, 160, 20);
			Ui.text(g, "ESPECTADOR", cx, h - 28, 1, Ui.GRAY, 1);
		}
		if (!scoped && mc.gui.screen() == null && !GunClient.summaryShown() && GunClient.last() == null) KeyGuide.draw(g, mc, p, w, h);
		Sky.draw(g, w, h);
		if (GunClient.last() == null) { pins(g, mc, p, w, h, k); if (!scoped) compass(g, mc, p, cx); status(g, cx); boss(g, cx); minimap(g, p); board(g, p); }
		if (GunClient.last() == null) feed(g, p, w, cx, cy, now);
		if (GunClient.summaryShown() && mc.gui.screen() == null) summary(g, p, cx, cy);
		if (!GunClient.vote.options().isEmpty() && mc.gui.screen() == null) vote(g, cx, h);
		float blind = GunClient.flashLeft(pt);
		if (blind > 0) g.fill(0, 0, w, h, (int) (255 * Math.min(1, blind * 1.8f)) << 24 | 0xFFFFFF);
		g.pose().popMatrix();
		if (mc.options.keyPlayerList.isDown() && mc.gui.screen() == null) TabList.draw(g, mc);
	}

	// ---- mira y arma ----
	private void sights(GuiGraphicsExtractor g, ItemStack stack, boolean first, int cx, int cy) {
		String sight = GunItem.attachment(stack, 'S');
		if (first && GunClient.ads(pt) > .85f) {
			if (sight.equals("reddot")) g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFFFF3020);
			if (sight.equals("holo")) { g.outline(cx - 5, cy - 5, 10, 10, 0xD0FF3020); g.fill(cx, cy, cx + 1, cy + 1, 0xFFFF3020); }
		} else if (GunClient.ads(pt) < .3f) {
			cross(g, cx, cy, 3 + Math.round(((GunItem) stack.getItem()).stats.spread() + GunClient.kick(pt) * 5));
		}
		if (GunClient.reloadStart >= 0) {
			g.fill(cx - 30, cy + 22, cx + 30, cy + 25, 0x90101216);
			g.fill(cx - 30, cy + 22, cx - 30 + Math.round(60 * GunClient.reloadProgress(pt)), cy + 25, Ui.GOLD);
			Ui.text(g, "RECARGANDO", cx, cy + 28, .8f, Ui.WHITE, 1);
		}
	}

	static void cross(GuiGraphicsExtractor g, int cx, int cy, int gap) {
		int c = Prefs.color(), n = Math.max(2, Math.round(4 * Prefs.me.cross / 100f));
		g.fill(cx - gap - n, cy, cx - gap, cy + 1, c); g.fill(cx + gap + 1, cy, cx + gap + 1 + n, cy + 1, c);
		g.fill(cx, cy - gap - n, cx + 1, cy - gap, c); g.fill(cx, cy + gap + 1, cx + 1, cy + gap + 1 + n, c);
		if (Prefs.me.dot) g.fill(cx, cy, cx + 1, cy + 1, c);
	}

	// ---- puntos del mundo ----
	private static int side(int s) { return s == 0 ? 0xFFE5484D : s == 1 ? 0xFF4C9BE8 : 0xFFE4E9EE; }
	private static int drawnPins;
	public static int drawnPins() { return drawnPins; }
	/** Cada punto se dibuja sobre su sitio; si queda fuera de la vista, pegado al borde. */
	private void pins(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int w, int h, float k) {
		drawnPins = 0; int top = GunClient.status.text().isEmpty() && GunClient.boss.name().isEmpty() ? 34 : 72; var cam = mc.gameRenderer.mainCamera(); Vec3 eye = cam.position(), look = p.getViewVector(pt);
		for (Net.Pin q : GunClient.pins) {
			Vec3 at = new Vec3(q.x(), q.y(), q.z()), to = at.subtract(eye), s = mc.gameRenderer.projectPointToScreen(at); double d = to.length();
			float x = (float) (s.x * .5 + .5) * w, y = (float) (.5 - s.y * .5) * h; boolean behind = to.dot(look) <= .1;
			if (behind) { x = w - x; y = h - 40; }
			boolean edge = behind || x < 24 || x > w - 24 || y < top || y > h - 60;
			if (behind) x = x < w / 2f ? 24 : w - 24;
			x = Math.clamp(x, 24, w - 24); y = Math.clamp(y, top, h - 60);
			boolean centre = Math.hypot(x - w / 2f, y - h / 2f) < 26; pin(g, q, x, y, d, edge, centre); drawnPins++;
		}
	}
	private void pin(GuiGraphicsExtractor g, Net.Pin q, float x, float y, double d, boolean edge, boolean centre) {
		int alpha = centre ? 0x70000000 : 0xFF000000, c = q.kind() == Net.PIN_ENEMY ? 0xFF5040 : q.kind() == Net.PIN_PLACE ? 0x4FD8FF : q.kind() == Net.PIN_ITEM ? 0x6CC570 : q.kind() == Net.PIN_HELP ? 0xFFC030 : side(q.side()) & 0xFFFFFF;
		g.pose().pushMatrix(); g.pose().translate(x, y);
		boolean zone = q.kind() == Net.PIN_ZONE && q.label().length() == 1;
		if (zone) {
			g.fill(-9, -9, 9, 9, centre ? 0x50101318 : 0xC0101318);
			if (q.progress() != 0) { int n = Math.round(18 * Math.abs(q.progress())); g.fill(-9, 9 - n, 9, 9, alpha & 0xB0000000 | (q.progress() < 0 ? 0x4C9BE8 : 0xE5484D)); }
			g.outline(-9, -9, 18, 18, alpha | c); Ui.text(g, q.label(), 0, -6, 1.5f, alpha | c, 1);
		} else {
			g.pose().pushMatrix(); g.pose().rotate((float) Math.PI / 4); int r = q.kind() == Net.PIN_ENEMY || q.kind() == Net.PIN_FLAG || q.kind() == Net.PIN_BOMB || q.kind() == Net.PIN_HELP ? 5 : 4;
			g.fill(-r - 1, -r - 1, r + 1, r + 1, centre ? 0x50101318 : 0xC0101318); g.fill(-r, -r, r, r, alpha | c); g.pose().popMatrix();
			String i = switch (q.kind()) { case Net.PIN_ENEMY -> "!"; case Net.PIN_FLAG -> "F"; case Net.PIN_BOMB -> "B"; case Net.PIN_HELP -> "+"; default -> ""; };
			if (!i.isEmpty()) Ui.text(g, i, .5f, -3.5f, .95f, alpha | 0x14171C, 1);
		}
		if (!centre) { if (!zone && !q.label().isEmpty() && !edge) Ui.text(g, q.label(), 0, -17, .7f, 0xFF000000 | c, 1); Ui.text(g, Math.round(d) + " m", 0, 11, .65f, 0xD0F4F6F8, 1); }
		g.pose().popMatrix();
	}
	/** Marcador de los modos por objetivos. */
	private void status(GuiGraphicsExtractor g, int cx) {
		var s = GunClient.status; if (s.text().isEmpty()) return;
		if (s.mine() < 0) { g.fill(cx - 62, 24, cx + 62, 48, 0xC0161A21); Ui.text(g, String.format("%d:%02d", s.seconds() / 60, s.seconds() % 60), cx, 31, 1.3f, s.seconds() < 15 && !s.text().matches("[124]/5.*") ? Ui.RED : Ui.WHITE, 1); Ui.text(g, s.text(), cx, 52, .8f, 0xFFD5DAE0, 1); return; } // sin equipos: solo el reloj
		int y = 24; g.fill(cx - 62, y, cx + 62, y + 24, 0xC0161A21);
		g.fill(cx - 62, y, cx - 26, y + 24, s.mine() == 0 ? 0xE0B2363B : 0x90702428); g.fill(cx + 26, y, cx + 62, y + 24, s.mine() == 1 ? 0xE02F6DB0 : 0x90204A78);
		Ui.text(g, "" + s.red(), cx - 44, y + 5, 1.8f, Ui.WHITE, 1); Ui.text(g, "" + s.blue(), cx + 44, y + 5, 1.8f, Ui.WHITE, 1);
		if (s.seconds() >= 0) Ui.text(g, String.format("%d:%02d", s.seconds() / 60, s.seconds() % 60), cx, y + 7, 1.3f, s.seconds() < 15 ? Ui.RED : Ui.WHITE, 1); else Ui.text(g, "VS", cx, y + 8, 1.1f, Ui.GRAY, 1);
		Ui.text(g, s.text(), cx, y + 28, .8f, s.text().startsWith("BOMBA") ? Ui.RED : 0xFFD5DAE0, 1);
	}
	private void boss(GuiGraphicsExtractor g, int cx) {
		var b = GunClient.boss; if (b.name().isEmpty()) return;
		Ui.text(g, b.name(), cx, 27, 1.1f, Ui.RED, 1); g.fill(cx - 101, 38, cx + 101, 45, 0xC0101318); g.fill(cx - 100, 39, cx - 100 + Math.round(200 * Math.clamp(b.left(), 0, 1)), 44, 0xFFC8322F);
		for (int i = 1; i < 3; i++) g.fill(cx - 100 + i * 200 / 3, 38, cx - 99 + i * 200 / 3, 45, 0xC0101318);
	}
	/** Burlas de la presa: más puntos cuanto más se oyen. */
	private void taunts(GuiGraphicsExtractor g, int cx, int h) {
		var all = com.armas.game.PropHunt.TAUNTS; int w = 44, x = cx - all.size() * (w + 2) / 2, y = h - 46;
		for (int i = 0; i < all.size(); i++, x += w + 2) { g.fillGradient(x, y, x + w, y + 21, 0xB0465160, 0xB02C343F); Ui.text(g, "" + (i + 1), x + 3, y + 2, .65f, Ui.GOLD, 0); Ui.text(g, "+" + all.get(i).points(), x + w - 3, y + 2, .65f, Ui.GRAY, 2); Ui.text(g, all.get(i).name(), x + w / 2f, y + 11, .8f, Ui.WHITE, 1); }
	}
	/** Bandas de cine durante la repetición. */
	private void replay(GuiGraphicsExtractor g, int w, int h, int cx) {
		var f = GunClient.last(); int b = h / 9;
		g.fill(0, 0, w, b, 0xF0050607); g.fill(0, h - b, w, h, 0xF0050607);
		Ui.text(g, "ÚLTIMA BAJA", cx, b / 2f - 7, 1.7f, Ui.GOLD, 1);
		ItemStack gun = Armas.ITEMS.containsKey(f.gun()) ? new ItemStack(Armas.ITEMS.get(f.gun())) : ItemStack.EMPTY; int a = Ui.font().width(f.killer()), v = Ui.font().width(f.victim());
		float x = cx - (a + v + 44) / 2f, y = h - b / 2f - 4; Ui.text(g, f.killer(), x, y, Ui.GOLD); if (gun.isEmpty()) Ui.text(g, "»", x + a + 22, y, 1, Ui.GRAY, 1); else Ui.icon(g, gun, x + a + 9, y - 8, 1.5f); Ui.text(g, f.victim(), x + a + 44, y, Ui.WHITE);
	}

	private void weapon(GuiGraphicsExtractor g, ItemStack stack, int w, int h) {
		GunItem item = (GunItem) stack.getItem();
		int ammo = GunItem.ammo(stack), reserve = GunClient.reserve(), x = w - 142, y = h - 50;
		g.fillGradient(x, y, w - 8, y + 42, 0xD0323A45, 0xE0161A21);
		g.fill(w - 10, y, w - 8, y + 42, Ui.GOLD);
		Ui.icon(g, stack, x + 5, y + 5, 2.4f);
		Ui.text(g, Ui.name(stack), w - 16, y + 5, .85f, Ui.GRAY, 2);
		Ui.text(g, GunClient.modeName(), w - 22 - Ui.font().width(Ui.name(stack)) * .85f, y + 6, .65f, Ui.GOLD, 2);
		boolean low = ammo * 4 <= item.magSize(stack);
		String r = "/ " + reserve;
		int rw = Ui.font().width(r);
		Ui.text(g, r, w - 16, y + 27, 1, reserve == 0 ? Ui.RED : Ui.GRAY, 2);
		Ui.text(g, "" + ammo, w - 20 - rw, y + 15, 2.4f, low ? Ui.RED : Ui.WHITE, 2);
		if (ammo == 0 && reserve == 0) Ui.text(g, "SIN MUNICIÓN", W / 2f, H / 2f + 28, .9f, Ui.RED, 1);
		else if (low && GunClient.reloadStart < 0 && reserve > 0) Ui.text(g, "[" + GunClient.RELOAD.getTranslatedKeyMessage().getString() + "] recargar", W / 2f, H / 2f + 28, .8f, 0xC0FFFFFF, 1);
	}

	/** Resumen de la partida: el mejor arriba y una fila por jugador. */
	private void summary(GuiGraphicsExtractor g, LocalPlayer p, int cx, int cy) {
		var s = GunClient.summary;
		boolean voting = !GunClient.vote.options().isEmpty();
		int n = Math.min(voting && H < 300 ? 4 : 8, s.rows().size()), w = 290, h = 58 + n * 14, x = cx - w / 2, y = voting ? 14 : Math.max(24, cy - h / 2);
		g.fill(x, y, x + w, y + h, 0xF0161A21); g.fill(x, y, x + w, y + 2, Ui.GOLD);
		Ui.text(g, s.title().toUpperCase(), cx, y + 9, 1.3f, Ui.GOLD, 1);
		if (n > 0) Ui.text(g, "Mejor jugador: " + s.rows().getFirst().name(), cx, y + 25, .9f, Ui.WHITE, 1);
		String[] head = {"BAJAS", "MUERTES", "DAÑO", "PRECISIÓN", "CABEZA"};
		for (int i = 0; i < 5; i++) Ui.text(g, head[i], x + 122 + i * 39, y + 41, .6f, Ui.GRAY, 1);
		for (int r = 0; r < n; r++) {
			var q = s.rows().get(r); int ry = y + 51 + r * 14, c = q.name().equals(p.getScoreboardName()) ? Ui.GOLD : Ui.WHITE;
			if (r % 2 == 0) g.fill(x + 6, ry - 2, x + w - 6, ry + 11, 0x30FFFFFF);
			Ui.text(g, Ui.fit(q.name(), 86), x + 11, ry, c);
			String[] v = {"" + q.kills(), "" + q.deaths(), "" + q.damage(), q.accuracy() + "%", "" + q.heads()};
			for (int i = 0; i < 5; i++) Ui.text(g, v[i], x + 122 + i * 39, ry, 1, c, 1);
		}
	}

	/** Tres opciones para la siguiente partida; se vota con 1, 2 y 3. */
	private void vote(GuiGraphicsExtractor g, int cx, int h) {
		var v = GunClient.vote; int w = 94, gap = 6, x = cx - (w * 3 + gap * 2) / 2, y = h - 102;
		g.fill(x - 6, y - 14, x + w * 3 + gap * 2 + 6, y + 48, 0xE0161A21);
		Ui.text(g, "SIGUIENTE PARTIDA · VOTA CON 1, 2 O 3", x, y - 10, .75f, Ui.GOLD, 0); Ui.text(g, v.seconds() + " s", x + w * 3 + gap * 2, y - 10, .75f, Ui.WHITE, 2);
		for (int i = 0; i < 3; i++) {
			String id = v.options().get(i); int bx = x + i * (w + gap); boolean mine = v.mine() == i;
			g.blit(Ui.image("mini_" + id), bx, y, bx + w, y + 44, 0, 1, .15f, .85f);
			g.fillGradient(bx, y, bx + w, y + 44, 0x300C0E12, 0xF00C0E12); g.outline(bx, y, w, 44, mine ? Ui.GOLD : Ui.LINE);
			Ui.text(g, "" + (i + 1), bx + 5, y + 5, 1.1f, Ui.GOLD, 0); Ui.text(g, v.counts().get(i) == 0 ? "" : "" + v.counts().get(i), bx + w - 5, y + 5, 1.2f, Ui.WHITE, 2);
			Ui.text(g, Game.modeName(id), bx + w / 2f, y + 32, .75f, mine ? Ui.GOLD : Ui.WHITE, 1);
		}
	}

	private void hitMark(GuiGraphicsExtractor g, int cx, int cy) {
		if (GunClient.hitUntil <= GunClient.ticks) return;
		int c = GunClient.hitKind == 0 ? 0xFFFFFFFF : GunClient.hitKind == 1 ? 0xFFFFC030 : 0xFFFF4030;
		for (int i = 3; i < 8; i++) for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) g.fill(cx + sx * i, cy + sy * i, cx + sx * i + 1, cy + sy * i + 1, c);
	}

	// ---- vida y barra rápida ----
	private void vitals(GuiGraphicsExtractor g, LocalPlayer p, int cx, int h) {
		float hp = Math.clamp(p.getHealth() / p.getMaxHealth(), 0, 1);
		int x = cx - 90, y = h - 16;
		g.fill(x - 1, y - 1, x + 181, y + 9, 0xC0101318);
		g.fill(x, y, x + Math.round(180 * hp), y + 8, hp < .3f ? Ui.RED : hp < .6f ? Ui.GOLD : 0xFFE4E9EE);
		Ui.text(g, "" + Math.max(p.isAlive() ? 1 : 0, Math.round(p.getHealth() * 5)), x + 5, y, .85f, hp > .1f ? 0xFF14171C : Ui.WHITE, 0);
		int armor = p.getArmorValue();
		if (armor > 0) { g.fill(x - 1, y - 6, x + 181, y - 2, 0xC0101318); g.fill(x, y - 5, x + Math.round(180 * Math.min(1, armor / 20f)), y - 3, Ui.BLUE); }
	}

	/** Velocidad y estado del vehículo. */
	private void ride(GuiGraphicsExtractor g, int cx, int h) {
		var v = GunClient.vehicle();
		if (v == null || v.plane()) return;
		int x = cx - 60, y = h - 84; float hp = v.health();
		Ui.panel(g, x, y, 120, 28);
		Ui.text(g, v.kind.name().toUpperCase(), x + 7, y + 6, .85f, Ui.GRAY, 0);
		Ui.text(g, Math.round(v.pace() * 72) + " km/h", x + 113, y + 5, 1.1f, Ui.WHITE, 2);
		g.fill(x + 7, y + 19, x + 113, y + 22, 0xC0101318); g.fill(x + 7, y + 19, x + 7 + Math.round(106 * hp), y + 22, hp < .3f ? Ui.RED : Ui.GOLD);
	}

	private void quick(GuiGraphicsExtractor g, LocalPlayer p, int cx, int h) {
		var inv = p.getInventory();
		List<Integer> slots = new ArrayList<>();
		for (int i = 0; i < 9; i++) if (!inv.getItem(i).isEmpty() || i == inv.getSelectedSlot()) slots.add(i);
		int x = cx - slots.size() * 12 + 1, y = h - 46;
		for (int i : slots) {
			boolean on = i == inv.getSelectedSlot();
			ItemStack s = inv.getItem(i);
			g.fillGradient(x, y - (on ? 2 : 0), x + 22, y + 21, on ? 0xE0657284 : 0xB0465160, on ? 0xE0465160 : 0xB02C343F);
			if (on) g.fill(x, y + 20, x + 22, y + 21, Ui.GOLD);
			if (!s.isEmpty()) Ui.icon(g, s, x + 2, y + 1 - (on ? 1 : 0), 1.15f);
			Ui.text(g, "" + (i + 1), x + 2, y + (on ? -1 : 1), .6f, on ? Ui.GOLD : Ui.GRAY, 0);
			if (s.getCount() > 1 || i > 5) Ui.text(g, "" + s.getCount(), x + 21, y + 13, .75f, Ui.WHITE, 2);
			x += 24;
		}
	}

	// ---- ayudas en el mundo ----
	/** Objeto del suelo al que se apunta, o el más cercano que no se coge solo. */
	static ItemEntity target;
	private void prompts(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int cx, int cy) {
		String use = mc.options.keyUse.getTranslatedKeyMessage().getString();
		if (GunClient.board.title().equals("BATTLE ROYALE") && mc.hitResult instanceof BlockHitResult hit && mc.level.getBlockState(hit.getBlockPos()).is(Blocks.BARREL)) { prompt(g, "[" + use + "] abrir", cx, cy + 40); return; }
		Vec3 eye = p.getEyePosition(pt), look = p.getViewVector(pt);
		ItemEntity best = null; double dot = .97; target = null;
		for (ItemEntity e : mc.level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(7))) {
			if (e.getItem().has(Armas.LIVE)) continue;
			double d = e.position().add(0, .25, 0).subtract(eye).normalize().dot(look);
			if (d > dot && p.hasLineOfSight(e)) { dot = d; best = e; }
		}
		var car = GunClient.nearby(mc); String grab = mc.options.keySwapOffhand.getTranslatedKeyMessage().getString();
		if (Disguise.mine()) { String b = Disguise.target(mc); if (!b.isEmpty()) prompt(g, "[Clic derecho] ser " + b, cx, cy + 14); return; }
		if (car != null && (best == null || best.distanceTo(p) >= 4)) { prompt(g, "[" + grab + "] " + (car.getPassengers().isEmpty() ? "conducir: " : "subir: ") + car.kind.name(), cx, cy + 40); return; }
		if (best == null) return;
		target = best;
		boolean near = best.distanceTo(p) < 4, swap = !com.armas.Inv.fits(p, best.getItem());
		String name = Ui.name(best.getItem()) + (best.getItem().getCount() > 1 ? " x" + best.getItem().getCount() : "");
		prompt(g, near ? "[" + mc.options.keySwapOffhand.getTranslatedKeyMessage().getString() + "] " + (swap ? "cambiar por " : "coger ") + name : name, cx, cy + 40);
	}
	private void prompt(GuiGraphicsExtractor g, String s, int cx, int y) {
		int tw = Ui.font().width(s);
		g.fill(cx - tw / 2 - 7, y, cx + tw / 2 + 7, y + 15, 0xC0161A21); g.fill(cx - tw / 2 - 7, y, cx - tw / 2 - 5, y + 15, Ui.GOLD);
		Ui.text(g, s, cx, y + 4, 1, Ui.WHITE, 1);
	}
	private void bandage(GuiGraphicsExtractor g, LocalPlayer p, int cx, int cy) {
		if (!(p.getMainHandItem().getItem() instanceof HealItem)) return;
		if (p.isUsingItem()) {
			float k = 1 - (p.getUseItemRemainingTicks() - pt) / p.getMainHandItem().getUseDuration(p);
			g.fill(cx - 40, cy + 22, cx + 40, cy + 26, 0xB0101216); g.fill(cx - 40, cy + 22, cx - 40 + Math.round(80 * Math.clamp(k, 0, 1)), cy + 26, Ui.GREEN);
			Ui.text(g, "CURANDO", cx, cy + 29, .8f, Ui.WHITE, 1);
		} else if (p.getHealth() < p.getMaxHealth()) prompt(g, "Mantén [" + Minecraft.getInstance().options.keyUse.getTranslatedKeyMessage().getString() + "] para curarte", cx, cy + 22);
	}

	// ---- daño ----
	private void danger(GuiGraphicsExtractor g, LocalPlayer p, int w, int h, long now) {
		float hp = p.getHealth() / p.getMaxHealth(), a = hp < .3f && p.isAlive() ? .28f + .12f * Mth.sin(now % 6283 / 170f) : 0;
		for (Hurt x : HURTS) a = Math.max(a, .45f * (1 - (now - x.at) / 500f));
		if (a <= 0) return;
		int c = (int) (Math.min(1, a) * 255) << 24 | 0xC01818, z = 0xC01818, d = h / 4;
		g.fillGradient(0, 0, w, d, c, z); g.fillGradient(0, h - d, w, h, z, c);
		for (int i = 0; i < 12; i++) { int s = (int) (Math.min(1, a) * 255 * (1 - i / 12f) * .6f) << 24 | 0xC01818, q = w / 96; g.fill(i * q, 0, (i + 1) * q, h, s); g.fill(w - (i + 1) * q, 0, w - i * q, h, s); }
	}
	private void directions(GuiGraphicsExtractor g, LocalPlayer p, int cx, int cy, long now) {
		HURTS.removeIf(x -> now - x.at > 1400);
		for (Hurt x : HURTS) {
			float rel = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-(x.x - p.getX()), x.z - p.getZ())) - p.getViewYRot(pt));
			int c = (int) (230 * (1 - (now - x.at) / 1400f)) << 24 | 0xFF3B30;
			for (int i = -5; i <= 5; i++) { g.pose().pushMatrix(); g.pose().translate(cx, cy); g.pose().rotate((float) Math.toRadians(rel + i * 4)); g.fill(-3, -62 - (5 - Math.abs(i)), 3, -58, c); g.pose().popMatrix(); }
		}
	}

	// ---- información ----
	private void compass(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int cx) {
		float yaw = p.getViewYRot(pt);
		int half = 66, y = 6;
		g.fillGradient(cx - half, y, cx + half, y + 15, 0xA0161A21, 0x60161A21);
		for (int d = 0; d < 360; d += 15) {
			float o = Mth.wrapDegrees(d - yaw) * 1.25f;
			if (Math.abs(o) > half - 8) continue;
			int a = (int) (255 * (1 - Math.abs(o) / half * .7f)) << 24;
			if (d % 45 == 0) Ui.text(g, WINDS[d / 45], cx + o, y + 4, d % 90 == 0 ? 1 : .75f, a | 0xF4F6F8, 1);
			else g.fill(Math.round(cx + o), y + 5, Math.round(cx + o) + 1, y + 10, a | 0x9AA3AE);
		}
		var b = mc.level.getWorldBorder();
		if (b.getSize() < 1000) { // en battle royale, hacia dónde queda la zona
			float o = Math.clamp(Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-(b.getCenterX() - p.getX()), b.getCenterZ() - p.getZ())) - yaw) * 1.25f, -half + 6, half - 6);
			Ui.text(g, "◆", cx + o, y + 14, .8f, Ui.GOLD, 1);
		}
		g.fill(cx, y, cx + 1, y + 3, Ui.GOLD);
		if (GunClient.board.title().equals(Game.LOBBY_TITLE)) {
			prompt(g, ModeScreen.canOpen(mc) ? "[" + GunClient.MODE.getTranslatedKeyMessage().getString() + "] modo  ·  [" + mc.options.keyInventory.getTranslatedKeyMessage().getString() + "] equipo  ·  [Esc] invitar" : "El anfitrión está eligiendo modo", cx, 28);
		}
	}

	private static final int MINI = 72;
	private void minimap(GuiGraphicsExtractor g, LocalPlayer p) {
		if (MapView.map == null) return;
		float s = MapView.map.w() > 250 ? .55f : .95f;
		MapView.draw(g, 8, 6, MINI, MINI, Mth.lerp(pt, p.xo, p.getX()), Mth.lerp(pt, p.zo, p.getZ()), s, false, pt, 0, 0);
		Ui.text(g, GunClient.MAP.getTranslatedKeyMessage().getString(), 8 + MINI - 3, 6 + MINI - 8, .7f, Ui.WHITE, 2);
	}

	private void board(GuiGraphicsExtractor g, LocalPlayer p) {
		var b = GunClient.board;
		if (b.title().isEmpty()) return;
		// Con marcador arriba, los puntos de equipo sobran aquí
		var lines = b.lines().stream().filter(s -> GunClient.status.text().isEmpty() || !s.contains("  Equipo ")).limit(H < 300 ? 8 : 12).toList();
		int bw = Math.max(108, Ui.font().width(b.title()) + 20), bh = 20 + lines.size() * 12;
		int top = MapView.map == null ? 6 : 6 + MINI + 4;
		g.fillGradient(8, top, 8 + bw, top + bh, 0xC0161A21, 0x80161A21); g.fill(8, top, 10, top + bh, Ui.GOLD);
		Ui.text(g, b.title(), 16, top + 5, Ui.GOLD);
		for (int i = 0; i < lines.size(); i++) {
			String[] s = lines.get(i).split("  ", 2);
			int y = top + 18 + i * 12;
			if (s.length < 2) { Ui.text(g, s[0], 16, y, Ui.WHITE); continue; }
			boolean me = s[1].startsWith(p.getScoreboardName());
			int team = s[1].endsWith(" · rojo") ? 0 : s[1].endsWith(" · azul") ? 1 : -1; if (team >= 0) { s[1] = s[1].substring(0, s[1].length() - 7); g.fill(11, y, 13, y + 9, side(team)); }
			Ui.text(g, Ui.fit(s[1], bw - 42), 16, y, me ? Ui.GOLD : Ui.WHITE); Ui.text(g, s[0], 2 + bw, y, 1, me ? Ui.GOLD : Ui.WHITE, 2);
		}
	}

	private void feed(GuiGraphicsExtractor g, LocalPlayer p, int w, int cx, int cy, long now) {
		KILLS.removeIf(k -> now - k.at > 7000);
		String me = p.getScoreboardName();
		g.pose().pushMatrix(); g.pose().translate(w, 0); g.pose().scale(.8f, .8f); g.pose().translate(-w, 0); // más pequeño, para no tapar el marcador
		int y = 7;
		for (Kill k : KILLS) {
			Net.Kill i = k.info;
			ItemStack gun = Armas.ITEMS.containsKey(i.gun()) ? new ItemStack(Armas.ITEMS.get(i.gun())) : ItemStack.EMPTY;
			int a = Ui.font().width(i.killer()), v = Ui.font().width(i.victim()), mid = gun.isEmpty() ? 14 : 26, total = a + v + mid + 12 + (i.head() ? 34 : 0), x = w - 8 - total;
			boolean mine = i.killer().equals(me) || i.victim().equals(me);
			g.fill(x, y, w - 8, y + 15, mine ? 0xD0303946 : 0xB0161A21);
			if (mine) g.fill(x, y, x + 2, y + 15, Ui.GOLD);
			Ui.text(g, i.killer(), x + 6, y + 4, i.killer().equals(me) ? Ui.GOLD : Ui.WHITE);
			if (gun.isEmpty()) Ui.text(g, "»", x + 6 + a + mid / 2f, y + 4, 1, Ui.GRAY, 1); else Ui.icon(g, gun, x + 6 + a + 4, y - 1, 1.1f);
			Ui.text(g, i.victim(), x + 6 + a + mid, y + 4, i.victim().equals(me) ? Ui.RED : Ui.WHITE);
			if (i.head()) Ui.text(g, "CABEZA", w - 11, y + 5, .7f, Ui.GOLD, 2);
			y += 17;
		}
		g.pose().popMatrix();
		for (Kill k : KILLS) if (k.info.killer().equals(me) && !k.info.victim().equals(me) && now - k.at < 2200) {
			Ui.text(g, "ELIMINADO", cx, cy - 62, .8f, Ui.RED, 1); Ui.text(g, k.info.victim(), cx, cy - 53, 1.3f, Ui.WHITE, 1);
			break;
		}
	}

	private void scope(GuiGraphicsExtractor g, int w, int h, int cx, int cy, String sight) {
		int r = (int) (h * .46f);
		for (int y = 0; y < h; y++) {
			int dy = y - cy, half = Math.abs(dy) >= r ? 0 : (int) Math.sqrt(r * r - dy * dy);
			g.fill(0, y, cx - half, y + 1, 0xFF050607);
			g.fill(cx + half, y, w, y + 1, 0xFF050607);
		}
		int c = 0xE0101010;
		g.fill(cx - r, cy, cx - 6, cy + 1, c); g.fill(cx + 7, cy, cx + r, cy + 1, c); g.fill(cx, cy + 7, cx + 1, cy + r, c);
		if (sight.equals("x8")) g.fill(cx, cy - r, cx + 1, cy - 6, c);
		for (int i = 1; i <= 4; i++) g.fill(cx - 5 + i, cy + 7 + i * 12, cx + 6 - i, cy + 8 + i * 12, c);
		g.fill(cx, cy, cx + 1, cy + 1, 0xFFFF3020);
	}
}
