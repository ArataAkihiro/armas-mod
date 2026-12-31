package com.armas.client;

import com.armas.Armas;
import com.armas.GunItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Recarga en primera persona: el cargador sale, entra otro y se tira del cerrojo. Los tiempos cuadran con los sonidos de Combat. */
public final class Reloading {
	private static final ItemStackRenderState PART = new ItemStackRenderState();
	private static boolean loose, shells;

	private static float ease(float a, float b, float x) { float k = Math.clamp((x - a) / (b - a), 0, 1); return k * k * (3 - 2 * k); }
	/** Armas que se cargan cartucho a cartucho. */
	static boolean byHand(GunItem g) { return com.armas.Combat.byHand(g.stats); }

	/** Mientras se recarga, el arma se dibuja sin cargador y este va aparte. */
	public static void extract(LocalPlayer p, FirstPersonHandsAndItemsRenderState s, float pt) {
		loose = false; float r = GunClient.reloadProgress(pt); ItemStack gun = s.mainHandItem;
		if (r <= 0 || !(gun.getItem() instanceof GunItem g)) return;
		var mc = Minecraft.getInstance(); shells = byHand(g); PART.clear();
		if (shells) { mc.getItemModelResolver().updateForTopItem(PART, Shells.item(g.stats.cls().equals("sg") ? "casing_12" : "casing"), ItemDisplayContext.NONE, p.level(), p, 0); loose = true; return; }
		String c = GunItem.attachment(gun, 'C'); ItemStack bare = gun.copy(), mag = gun.copy();
		GunItem.setAttachment(bare, 'C', "none"); s.mainHandRenderState.clear();
		mc.getItemModelResolver().updateForTopItem(s.mainHandRenderState, bare, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, p.level(), p, 0);
		mag.set(DataComponents.ITEM_MODEL, Armas.id(g.stats.id() + (c.isEmpty() ? "_mag" : "_" + c)));
		mc.getItemModelResolver().updateForTopItem(PART, mag, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, p.level(), p, 0); loose = true;
	}
	/** Movimiento del arma entera. */
	public static void pose(PoseStack pose, float r) {
		float in = ease(0, .12f, r) * (1 - ease(.88f, 1, r)), push = Mth.sin(ease(.58f, .7f, r) * Mth.PI), rack = Mth.sin(ease(.76f, .9f, r) * Mth.PI);
		pose.translate(-.03f * in, .05f * in + .025f * push, .03f * in + .07f * rack);
		pose.rotateDegrees(Axis.ZP, 26 * in - 8 * rack); pose.rotateDegrees(Axis.XP, 13 * in + 4 * push - 5 * rack); pose.rotateDegrees(Axis.YP, 7 * in);
	}
	/** Se llama con la posición del arma ya aplicada. */
	public static void part(PoseStack pose, SubmitNodeCollector out, int light, float r) {
		if (!loose || r <= 0) return;
		pose.pushPose();
		if (shells) {
			float k = Math.clamp((r - .14f) / .62f, 0, .999f) * 4 % 1;
			if (r > .14f && r < .76f) { pose.translate(-.1f * (1 - k), -.32f * (1 - k) + .02f, .02f); pose.rotateDegrees(Axis.XP, -25 * (1 - k)); pose.scale(.11f, .11f, .11f); PART.submit(pose, out, light, OverlayTexture.NO_OVERLAY, 0); }
		} else {
			float away = ease(.1f, .3f, r) * (1 - ease(.42f, .62f, r));
			pose.translate(-.12f * away, -.75f * away, .1f * away); pose.rotateDegrees(Axis.XP, 24 * away); pose.rotateDegrees(Axis.ZP, -14 * away);
			PART.submit(pose, out, light, OverlayTexture.NO_OVERLAY, 0);
		}
		pose.popPose();
	}
}
