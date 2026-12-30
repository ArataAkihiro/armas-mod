package com.armas.client;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.GunStats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Colores y piezas comunes de toda la interfaz. */
final class Ui {
	static final int GOLD = 0xFFF2A93B, WHITE = 0xFFF4F6F8, GRAY = 0xFF9AA3AE, DIM = 0xFF5C6570, RED = 0xFFE5484D, BLUE = 0xFF5AA9E6, GREEN = 0xFF6CC570;
	static final int PANEL = 0xD8161A21, TILE = 0xE0262D37, TILE_HOVER = 0xF03A4452, LINE = 0xFF3A424E;

	static Font font() { return Minecraft.getInstance().font; }
	static Identifier image(String name) { return Armas.id("textures/gui/" + name + ".png"); }

	/** align: 0 izquierda, 1 centro, 2 derecha */
	static void text(GuiGraphicsExtractor g, String s, float x, float y, float scale, int color, int align) {
		g.pose().pushMatrix(); g.pose().translate(x - font().width(s) * scale * align / 2f, y); g.pose().scale(scale, scale);
		g.text(font(), s, 0, 0, color, false); g.pose().popMatrix();
	}
	static void text(GuiGraphicsExtractor g, String s, float x, float y, int color) { text(g, s, x, y, 1, color, 0); }

	static void icon(GuiGraphicsExtractor g, ItemStack s, float x, float y, float scale) {
		// Las armas no llenan su casilla de 16x16: se agrandan sobre su centro
		if (s.getItem() instanceof GunItem) { x -= 16 * scale * .19f; y -= 16 * scale * .19f; scale *= 1.38f; }
		g.pose().pushMatrix(); g.pose().translate(x, y); g.pose().scale(scale, scale); g.item(s, 0, 0); g.pose().popMatrix();
	}
	static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) { g.fill(x, y, x + w, y + h, PANEL); g.fill(x, y, x + w, y + 1, 0x30FFFFFF); }
	static void tile(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hover, boolean on) {
		g.fillGradient(x, y, x + w, y + h, hover ? 0xF0657284 : 0xE04A5564, hover ? 0xF0465160 : 0xE0323A45);
		g.outline(x, y, w, h, on || hover ? GOLD : LINE);
	}
	static void bar(GuiGraphicsExtractor g, String name, float value, int x, int y, int w) {
		text(g, name, x, y - 1, .6f, GRAY, 0);
		g.fill(x + 34, y, x + 34 + w, y + 4, 0xFF10141A);
		g.fill(x + 34, y, x + 34 + Math.round(w * Math.clamp(value, .04f, 1)), y + 4, GOLD);
	}
	static void stats(GuiGraphicsExtractor g, ItemStack gun, int x, int y, int w) {
		GunItem item = (GunItem) gun.getItem();
		GunStats s = item.stats;
		bar(g, "DAÑO", Math.min(120, s.damage() * s.pellets()) / 120f, x, y, w);
		bar(g, "CADENCIA", 60 / s.interval() / 1100f, x, y + 7, w);
		bar(g, "CONTROL", 1 - item.recoil(gun) / 3.2f, x, y + 14, w);
	}
	static final int[] LEVEL = {GRAY, 0xFFC9CED6, BLUE, GOLD};
	static String name(ItemStack s) {
		int level = Armas.armorLevel(s);
		if (level == 0) return s.getHoverName().getString();
		return (Minecraft.getInstance().player.getEquipmentSlotForItem(s) == net.minecraft.world.entity.EquipmentSlot.HEAD ? "Casco" : "Chaleco") + " nivel " + level;
	}
	static String fit(String s, int w) { return font().width(s) <= w ? s : font().plainSubstrByWidth(s, w - 6) + "…"; }

	/** Imagen a pantalla completa, recortada para no deformarse y con un movimiento muy lento. */
	static void cover(GuiGraphicsExtractor g, String image, int w, int h, float t, float alpha) {
		float pw = Math.max(w, h * 16 / 9f) * 1.08f, ph = pw * 9 / 16f;
		float x = (w - pw) / 2 + (float) Math.sin(t * .1f) * w * .035f, y = (h - ph) / 2 + (float) Math.cos(t * .08f) * h * .03f;
		g.pose().pushMatrix(); g.pose().translate(x, y); g.pose().scale(pw / 1280, ph / 720);
		g.blit(image(image), 0, 0, 1280, 720, 0, 1, 0, 1);
		g.pose().popMatrix();
		if (alpha < 1) g.fill(0, 0, w, h, (int) ((1 - alpha) * 255) << 24 | 0x0C0E12);
	}
}
