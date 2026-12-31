package com.armas.client;

import com.armas.Armas;
import com.armas.Net;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.MapColor;

/** Plano del modo actual: lo usan el minimapa y el mapa grande. */
public final class MapView {
	private static final Identifier TEXTURE = Armas.id("plano");
	static Net.MapImage map;
	static List<Net.Mark> marks = List.of();
	// Para las pruebas
	public static String name() { return map == null ? "" : map.name(); }
	public static List<Net.Mark> marks() { return marks; }
	public static double drawn() { if (map == null) return 0; int n = 0; for (byte b : map.pixels()) if (b != 0) n++; return n / (double) map.pixels().length; }

	static void set(Net.MapImage m) {
		if (m.w() <= 0 || m.h() <= 0 || m.pixels().length != m.w() * m.h()) return;
		NativeImage img = new NativeImage(m.w(), m.h(), false);
		for (int z = 0; z < m.h(); z++) for (int x = 0; x < m.w(); x++) { int b = m.pixels()[z * m.w() + x] & 255; img.setPixel(x, z, b == 0 ? 0xFF10141A : MapColor.getColorFromPackedId(b)); }
		DynamicTexture t = new DynamicTexture(() -> "armas plano", img);
		t.upload();
		Minecraft.getInstance().getTextureManager().register(TEXTURE, t);
		map = m;
	}
	static void clear() { map = null; marks = List.of(); }

	/** Dibuja en el recuadro la parte del mapa centrada en (cx, cz), a s píxeles por bloque. */
	static void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, double cx, double cz, float s, boolean big, float pt, int mouseX, int mouseY) {
		var p = Minecraft.getInstance().player;
		g.fill(x, y, x + w, y + h, 0xFF10141A);
		g.enableScissor(x, y, x + w, y + h);
		g.pose().pushMatrix();
		g.pose().translate((float) (x + w / 2f - (cx - map.x()) * s), (float) (y + h / 2f - (cz - map.z()) * s)); g.pose().scale(s, s);
		g.blit(TEXTURE, 0, 0, map.w(), map.h(), 0, 1, 0, 1);
		g.pose().popMatrix();
		var b = Minecraft.getInstance().level.getWorldBorder();
		if (b.getSize() < 1000) square(g, x, y, w, h, cx, cz, s, b.getCenterX(), b.getCenterZ(), b.getSize(), Ui.RED);
		for (Net.Mark m : marks) if (m.kind() == Net.ZONE) try { square(g, x, y, w, h, cx, cz, s, m.x(), m.z(), Double.parseDouble(m.label()), Ui.WHITE); } catch (NumberFormatException e) { /* marca ajena */ }
		for (Net.Mark m : marks) if (m.kind() == Net.ROUTE) try { // ruta del avión, a puntos
			String[] q = m.label().split(","); double ex = Double.parseDouble(q[0]), ez = Double.parseDouble(q[1]); int n = 46;
			for (int i = 0; i <= n; i++) { int rx = (int) (x + w / 2f + (m.x() + (ex - m.x()) * i / n - cx) * s), ry = (int) (y + h / 2f + (m.z() + (ez - m.z()) * i / n - cz) * s); g.fill(rx - 1, ry - 1, rx + 1, ry + 1, i == n ? Ui.RED : Ui.WHITE); }
		} catch (NumberFormatException | ArrayIndexOutOfBoundsException e) { /* marca ajena */ }
		Net.Mark near = null; double best = 64; float nx = 0, ny = 0;
		for (Net.Mark m : marks) {
			float mx = (float) (x + w / 2f + (m.x() - cx) * s), my = (float) (y + h / 2f + (m.z() - cz) * s);
			boolean keep = m.kind() == Net.MATE || m.kind() == Net.PING || m.kind() == Net.DROP; // siempre visibles, aunque sea en el borde
			if (keep) { mx = Math.clamp(mx, x + 3, x + w - 3); my = Math.clamp(my, y + 3, y + h - 3); }
			if (big && (m.kind() == Net.SHOP || m.kind() == Net.DOOR)) { double d = (mx - mouseX) * (mx - mouseX) + (my - mouseY) * (my - mouseY); if (d < best) { best = d; near = m; nx = mx; ny = my; } }
			int ix = Math.round(mx), iy = Math.round(my);
			switch (m.kind()) {
				case Net.MATE -> { dot(g, ix, iy, 2, Ui.BLUE); if (big) label(g, m.label(), ix, iy - 11, Ui.WHITE); }
				case Net.ENEMY -> dot(g, ix, iy, 2, Ui.RED);
				case Net.SHOP -> { dot(g, ix, iy, 1, Ui.GREEN); }
				case Net.DOOR -> { dot(g, ix, iy, 1, Ui.GOLD); }
				case Net.RIDE -> { g.fill(ix - 3, iy - 2, ix + 3, iy + 2, 0xFF10141A); g.fill(ix - 2, iy - 1, ix + 2, iy + 1, Ui.GREEN); if (big) label(g, m.label(), ix, iy + 4, Ui.GREEN); }
				case Net.CLUE -> { int r = Math.max(3, Math.round(8 * s)); g.fill(ix - r, iy - r, ix + r, iy + r, 0x50F2A93B); g.outline(ix - r, iy - r, 2 * r, 2 * r, Ui.GOLD); Ui.text(g, "?", ix, iy - 3, .9f, Ui.GOLD, 1); }
				case Net.DROP -> { dot(g, ix, iy, 2, Ui.GOLD); if (big) label(g, m.label(), ix, iy + 5, Ui.GOLD); }
				case Net.PLACE -> { if (big) Ui.text(g, m.label().toUpperCase(), ix, iy - 4, map.w() > 250 ? .8f : .6f, 0xE0F4F6F8, 1); }
				case Net.PING -> { g.fill(ix, iy - 7, ix + 1, iy + 1, Ui.WHITE); g.fill(ix + 1, iy - 7, ix + 6, iy - 3, m.label().equals(p.getScoreboardName()) ? Ui.GOLD : Ui.BLUE); }
				default -> {}
			}
		}
		arrow(g, (float) (x + w / 2f + (p.getX() - cx) * s), (float) (y + h / 2f + (p.getZ() - cz) * s), p.getViewYRot(pt));
		if (near != null) label(g, near.kind() == Net.DOOR ? "Puerta: " + near.label() + " puntos" : near.label(), Math.round(Math.clamp(nx, x + 40, x + w - 40)), Math.round(ny) + 5, Ui.GOLD);
		g.disableScissor();
		g.outline(x, y, w, h, Ui.LINE);
	}
	private static void dot(GuiGraphicsExtractor g, int x, int y, int r, int c) { g.fill(x - r - 1, y - r - 1, x + r + 1, y + r + 1, 0xFF10141A); g.fill(x - r, y - r, x + r, y + r, c); }
	private static void label(GuiGraphicsExtractor g, String s, int x, int y, int c) { float w = Ui.font().width(s) * .75f; g.fill(Math.round(x - w / 2 - 1), y - 1, Math.round(x + w / 2 + 1), y + 7, 0xE010141A); Ui.text(g, s, x, y, .75f, c, 1); }
	private static void square(GuiGraphicsExtractor g, int x, int y, int w, int h, double cx, double cz, float s, double bx, double bz, double size, int c) {
		int x0 = (int) (x + w / 2f + (bx - size / 2 - cx) * s), y0 = (int) (y + h / 2f + (bz - size / 2 - cz) * s), n = Math.max(2, (int) (size * s));
		g.outline(x0, y0, n, n, c); g.outline(x0 - 1, y0 - 1, n + 2, n + 2, c & 0x60FFFFFF);
	}
	private static void arrow(GuiGraphicsExtractor g, float x, float y, float yaw) {
		g.pose().pushMatrix(); g.pose().translate(x, y); g.pose().rotate((float) Math.toRadians(yaw + 180)); g.pose().scale(.8f, .8f);
		for (int i = 0; i < 7; i++) { int r = (i + 1) / 2 + 1; g.fill(-r - 1, -5 + i, r + 1, -4 + i, 0xFF10141A); }
		for (int i = 0; i < 6; i++) { int r = (i + 1) / 2; g.fill(-r, -4 + i, Math.max(1, r), -3 + i, Ui.GOLD); }
		g.pose().popMatrix();
	}
}
