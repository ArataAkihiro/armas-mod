package com.armas.client;

import com.armas.GunItem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

final class GunHud implements net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement {
	private float pt;

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		pt = delta.getGameTimeDeltaPartialTick(true);
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.player.isSpectator()) return;
		int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
		ItemStack stack = GunClient.gun();
		boolean first = mc.options.getCameraType().isFirstPerson();
		if (!stack.isEmpty()) {
			String sight = GunItem.attachment(stack, 'S');
			if (first && GunClient.overlay(pt)) scope(g, w, h, cx, cy, sight);
			else if (first && GunClient.ads(pt) > .85f) {
				if (sight.equals("reddot")) g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFFFF3020);
				if (sight.equals("holo")) { g.outline(cx - 5, cy - 5, 10, 10, 0xD0FF3020); g.fill(cx, cy, cx + 1, cy + 1, 0xFFFF3020); }
			} else if (GunClient.ads(pt) < .3f) {
				int gap = 3 + Math.round(((GunItem) stack.getItem()).stats.spread() + GunClient.kick(pt) * 5), c = 0xE0FFFFFF;
				g.fill(cx - gap - 4, cy, cx - gap, cy + 1, c); g.fill(cx + gap + 1, cy, cx + gap + 5, cy + 1, c);
				g.fill(cx, cy - gap - 4, cx + 1, cy - gap, c); g.fill(cx, cy + gap + 1, cx + 1, cy + gap + 5, c);
			}
			GunItem item = (GunItem) stack.getItem();
			int ammo = GunItem.ammo(stack);
			String count = ammo + " / " + GunClient.reserve();
			g.fill(w - 104, h - 40, w - 8, h - 8, 0x80101216);
			g.text(mc.font, GunClient.EQUIP.getTranslatedKeyMessage().getString() + ": equipar", w - 98, h - 51, 0xB0FFFFFF);
			g.text(mc.font, stack.getHoverName(), w - 98, h - 35, 0xFFB8C0C8);
			g.text(mc.font, count, w - 98, h - 21, ammo * 4 <= item.magSize(stack) ? 0xFFFF6050 : 0xFFFFFFFF);
			if (GunClient.reloadStart >= 0) {
				g.fill(cx - 30, cy + 22, cx + 30, cy + 25, 0x90101216);
				g.fill(cx - 30, cy + 22, cx - 30 + Math.round(60 * GunClient.reloadProgress(pt)), cy + 25, 0xFFF2A93B);
				g.centeredText(mc.font, "Recargando", cx, cy + 29, 0xFFFFFFFF);
			}
		}
		if (GunClient.hitUntil > GunClient.ticks) {
			int c = GunClient.hitKind == 0 ? 0xFFFFFFFF : GunClient.hitKind == 1 ? 0xFFFFC030 : 0xFFFF4030;
			for (int i = 3; i < 8; i++) for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) g.fill(cx + sx * i, cy + sy * i, cx + sx * i + 1, cy + sy * i + 1, c);
		}
		float hp = Math.clamp(mc.player.getHealth() / mc.player.getMaxHealth(), 0, 1);
		g.fill(cx - 91, h - 34, cx + 91, h - 27, 0x90101216);
		g.fill(cx - 90, h - 33, cx - 90 + Math.round(180 * hp), h - 28, hp < .3f ? 0xFFE04838 : hp < .6f ? 0xFFF2A93B : 0xFFE8ECEF);
		var b = GunClient.board;
		if (b.title().equals(com.armas.game.Game.LOBBY_TITLE)) {
			String t = ModeScreen.canOpen(mc) ? "Pulsa " + GunClient.MODE.getTranslatedKeyMessage().getString() + " para elegir modo" : "Esperando a que el anfitrión elija modo";
			int tw = mc.font.width(t);
			g.fill(cx - tw / 2 - 6, 8, cx + tw / 2 + 6, 24, 0x80101216);
			g.centeredText(mc.font, t, cx, 12, 0xFFFFFFFF);
		}
		if (!b.title().isEmpty()) {
			g.fill(8, 8, 128, 24 + b.lines().size() * 11, 0x80101216);
			g.text(mc.font, b.title(), 13, 12, 0xFFF2A93B);
			for (int i = 0; i < b.lines().size(); i++) g.text(mc.font, b.lines().get(i), 13, 24 + i * 11, 0xFFFFFFFF);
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
