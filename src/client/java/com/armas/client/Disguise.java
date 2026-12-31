package com.armas.client;

import com.armas.Net;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Presas del prop hunt: en su lugar se dibuja el bloque, siempre alineado con el mapa. */
public final class Disguise {
	private static final Map<UUID, Integer> ALL = new HashMap<>();
	private static final BlockDisplayContext CONTEXT = BlockDisplayContext.create();
	private static BlockModelResolver models;
	private static int drawn;
	// Para las pruebas
	public static int drawn() { return drawn; }

	static void init() { LevelRenderEvents.COLLECT_SUBMITS.register(Disguise::draw); }
	static void clear() { ALL.clear(); }
	static void set(Net.Disguises m) { ALL.clear(); m.list().forEach(d -> ALL.put(d.who(), d.state())); }
	public static boolean mine() { var p = Minecraft.getInstance().player; return p != null && p.isAlive() && ALL.containsKey(p.getUUID()); }

	/** Los clics y teclas de siempre, con otro uso mientras vas disfrazado. */
	static void keys(Minecraft mc) {
		if (!mine() || mc.gui.screen() != null) return;
		var o = mc.options;
		while (o.keyAttack.consumeClick()) send(0);
		while (o.keyUse.consumeClick()) send(1);
		if (GunClient.vote().options().isEmpty()) for (int i = 0; i < 6; i++) while (o.keyHotbarSlots[i].consumeClick()) send(10 + i);
		while (GunClient.THROW.consumeClick()) send(2);
		while (GunClient.MELEE.consumeClick()) send(3);
	}
	private static void send(int action) { ClientPlayNetworking.send(new Net.Prop(action)); }

	/** Nombre del bloque en el que te convertirías. */
	static String target(Minecraft mc) {
		Vec3 eye = com.armas.game.PropHunt.view(mc.player);
		var hit = mc.level.clip(new ClipContext(eye, eye.add(mc.player.getLookAngle().scale(9)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
		if (hit.getType() == HitResult.Type.MISS) return "";
		BlockState s = mc.level.getBlockState(hit.getBlockPos());
		int big = com.armas.game.Props.match(mc.level, hit.getBlockPos()), code = big >= 0 ? -1 - big : Block.getId(s);
		return code == ALL.get(mc.player.getUUID()) ? "" : com.armas.game.Props.name(code);
	}

	private static void draw(LevelRenderContext ctx) {
		var mc = Minecraft.getInstance();
		if (ALL.isEmpty() || mc.level == null) return;
		if (models == null) models = new BlockModelResolver(mc.getModelManager());
		float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		Vec3 cam = ctx.levelState().cameraRenderState.pos; var pose = ctx.poseStack();
		for (var e : ALL.entrySet()) {
			var p = mc.level.getPlayerByUUID(e.getKey());
			if (p == null || !p.isAlive() || p.isSpectator()) continue;
			Vec3 at = p.getPosition(pt).subtract(cam);
			for (var c : com.armas.game.Props.cells(e.getValue()).entrySet()) {
			var model = new BlockModelRenderState(); models.update(model, c.getValue(), CONTEXT); var q = c.getKey();
			pose.pushPose(); pose.translate(at.x - .5 + q.getX(), at.y + q.getY(), at.z - .5 + q.getZ());
			model.submit(pose, ctx.submitNodeCollector(), mc.getEntityRenderDispatcher().getPackedLightCoords(p, pt), p.hurtTime > 0 ? OverlayTexture.pack(0, true) : OverlayTexture.NO_OVERLAY, 0);
			pose.popPose(); } drawn++;
		}
	}
}
