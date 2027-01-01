package com.armas.client;

import com.armas.Net;
import com.armas.game.Game;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.HttpUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ArmasClient implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("armas");

	@Override
	public void onInitializeClient() {
		GunClient.init();
		Tracers.init(); Shells.init(); Prefs.match();
		ClientPlayNetworking.registerGlobalReceiver(Net.Sky.TYPE, (msg, ctx) -> Sky.set(msg.kind()));
		ClientPlayNetworking.registerGlobalReceiver(Net.Lamps.TYPE, (msg, ctx) -> Sky.lit(msg.ids()));
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(Sky::tick);
		// La L de Minecraft abre los logros, que aquí no hay: es la de la linterna
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(mc -> { if (com.armas.game.Game.active() || !GunClient.board.title().isEmpty()) while (mc.options.keyAdvancements.consumeClick()) {} });
		ClientPlayNetworking.registerGlobalReceiver(Net.Boss.TYPE, (msg, ctx) -> GunClient.boss = msg);
		ClientPlayNetworking.registerGlobalReceiver(Net.Pins.TYPE, (msg, ctx) -> GunClient.pins = msg.list());
		ClientPlayNetworking.registerGlobalReceiver(Net.Status.TYPE, (msg, ctx) -> GunClient.status = msg);
		ClientPlayNetworking.registerGlobalReceiver(Net.Final.TYPE, (msg, ctx) -> GunClient.last(msg));
		ClientPlayNetworking.registerGlobalReceiver(Net.Impact.TYPE, (msg, ctx) -> Shells.impact(msg));
		Disguise.init();
		for (String id : com.armas.Vehicle.KINDS.keySet()) net.minecraft.client.renderer.entity.EntityRenderers.register(com.armas.Vehicle.type(id), VehicleRenderer::new);
		net.minecraft.client.renderer.entity.EntityRenderers.register(com.armas.Boss.TYPE, BossRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(Net.LeanOf.TYPE, (msg, ctx) -> com.armas.Stance.SEEN.put(msg.who(), msg.dir()));
		ClientPlayNetworking.registerGlobalReceiver(Net.Disguises.TYPE, (msg, ctx) -> Disguise.set(msg));
		ClientPlayNetworking.registerGlobalReceiver(Net.Trace.TYPE, (msg, ctx) -> Tracers.add(msg));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> { GunClient.tick(mc); Lean.tick(mc); Engine.tickAll(mc); Shells.tick(mc); openToFriends(mc); });
		ClientTickEvents.START_CLIENT_TICK.register(GunClient::before);
		ClientPreAttackCallback.EVENT.register((mc, player, clicks) -> {
			var held = player.getMainHandItem().getItem();
			if (held instanceof com.armas.MeleeItem || held instanceof com.armas.ThrowItem) { if (clicks > 0) GunClient.hand(held instanceof com.armas.ThrowItem); return true; }
			if (GunClient.gun().isEmpty()) return false;
			if (clicks > 0) GunClient.clicked = true;
			return true;
		});
		ClientPlayNetworking.registerGlobalReceiver(Net.Hit.TYPE, (msg, ctx) -> GunClient.hit(msg.kind()));
		ClientPlayNetworking.registerGlobalReceiver(Net.VoteState.TYPE, (msg, ctx) -> GunClient.vote = msg);
		ClientPlayNetworking.registerGlobalReceiver(Net.Flash.TYPE, (msg, ctx) -> GunClient.flash(msg.ticks()));
		ClientPlayNetworking.registerGlobalReceiver(Net.Summary.TYPE, (msg, ctx) -> GunClient.summary(msg));
		ClientPlayNetworking.registerGlobalReceiver(Net.Board.TYPE, (msg, ctx) -> GunClient.board = msg);
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> { GunClient.board = new Net.Board("", List.of()); GunHud.clear(); MapView.clear(); Tracers.clear(); Sky.clear(); Disguise.clear(); Lean.clear(); Engine.clear(); GunClient.summary = null; GunClient.vote = new Net.VoteState(List.of(), List.of(), -1, 0); GunClient.flashUntil = 0; GunClient.pins = List.of(); GunClient.boss = new Net.Boss("", 0); GunClient.status = new Net.Status(0, 0, -1, 0, ""); GunClient.last(new Net.Final(false, "", "", "")); if (!Prefs.me.address.isEmpty()) { Prefs.me.leftAt = System.currentTimeMillis(); Prefs.save(); } });
		ClientPlayNetworking.registerGlobalReceiver(Net.MapImage.TYPE, (msg, ctx) -> MapView.set(msg));
		ClientPlayNetworking.registerGlobalReceiver(Net.Marks.TYPE, (msg, ctx) -> MapView.marks = msg.list());
		ClientPlayNetworking.registerGlobalReceiver(Net.Kill.TYPE, (msg, ctx) -> GunHud.kill(msg));
		ClientPlayNetworking.registerGlobalReceiver(Net.Hurt.TYPE, (msg, ctx) -> { GunHud.hurt(msg); GunClient.jolt(msg.x(), msg.z()); });
		for (var id : List.of(VanillaHudElements.CROSSHAIR, VanillaHudElements.HEALTH_BAR, VanillaHudElements.ARMOR_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.INFO_BAR,
			VanillaHudElements.INFO_BAR_FOREGROUND, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HOTBAR, VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS, VanillaHudElements.PLAYER_LIST, VanillaHudElements.MOUNT_HEALTH)) HudElementRegistry.removeElement(id);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, com.armas.Armas.id("hud"), new GunHud());
	}

	/** Las partidas se abren solas en LAN; e4mc, si está instalado, da la dirección de internet. */
	private static void openToFriends(Minecraft mc) {
		var server = mc.getSingleplayerServer();
		if (mc.player == null || server == null || server.isPublished() || !Game.active()) return;
		// Puerto fijo para Tailscale o playit.gg; si está ocupado, uno libre
		int port = HttpUtil.isPortAvailable(25565) ? 25565 : HttpUtil.getAvailablePort();
		Invite.clear();
		WeaponScreen.forget();
		server.publishServer(MinecraftServer.MultiplayerScope.LAN, port);
	}
}
