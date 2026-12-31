package com.armas.test;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.Vehicle;
import com.armas.game.Game;
import com.armas.game.Royale;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Avión del battle royale y coche, moto y barca. */
final class VehicleTest extends Probe {
	@Override void play() {
		var in = ctx.getInput(); Royale g = (Royale) Game.current();
		var bot = server(p -> Bots.join(p.level().getServer(), "Beto")); pause(10);
		server(p -> { p.teleportTo(.5, 220, -2.5); return 0; }); look(180, 20); pause(10);
		in.pressKey(o -> o.keyUse); pause(6); server(p -> { Bots.loaded(bot); g.skip(); return 0; }); pause(15);
		check("todos suben al avión", server(p -> g.state().equals("PLAY") && g.plane() != null && p.getVehicle() == g.plane() && bot.getVehicle() == g.plane()), server(p -> g.state() + " " + p.getVehicle()));
		check("se ve desde fuera", !ctx.computeOnClient(mc -> mc.options.getCameraType().isFirstPerson()), "");
		look(server(p -> (double) g.plane().getYRot()) + 40, 20); pause(25); shot("80_avion");
		check("el cliente también va montado", ctx.computeOnClient(mc -> mc.player.getVehicle() instanceof Vehicle v && v.plane() && v.distanceTo(mc.player) < 3), ctx.computeOnClient(mc -> mc.player.getVehicle() + ""));
		in.pressKey(InputConstants.KEY_M); pause(6); shot("81_ruta"); in.pressKey(InputConstants.KEY_M); pause(4);
		Vec3 a = server(p -> p.position()); pause(20); double far = server(p -> p.position().distanceTo(a));
		check("el avión avanza con los jugadores", far > 12 && far < 32, far);
		in.holdKeyFor(o -> o.keyJump, 3); pause(8);
		check("espacio salta y planea", server(p -> !p.isPassenger() && p.isFallFlying() && bot.isPassenger()), server(p -> p.getVehicle() + " " + p.isFallFlying()));
		check("vuelve la vista normal", ctx.computeOnClient(mc -> mc.options.getCameraType().isFirstPerson()), ""); shot("82_salto");

		// Coche
		check("vehículos repartidos", server(p -> g.rides().size()) >= 14 && server(p -> g.rides().stream().map(v -> v.kind.id()).distinct().count()) == 3, server(p -> g.rides().stream().map(v -> v.kind.id()).toList()));
		server(p -> { bot.stopRiding(); return 0; });
		var covered = server(p -> g.rides().stream().filter(v -> p.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, v.blockPosition().getX(), v.blockPosition().getZ()) > v.getY() + 1.5).map(v -> v.kind.id() + " " + v.blockPosition()).toList());
		check("ninguno aparece bajo techo", covered.isEmpty(), covered);
		for (String id : new String[] {"coche", "moto", "barca"}) {
			var v = server(p -> g.rides().stream().filter(o -> o.kind.id().equals(id)).findFirst().orElseThrow());
			boolean land = !id.equals("barca");
			server(p -> { p.stopFallFlying(); p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, ItemStack.EMPTY); p.setHealth(20); Vec3 s = new Vec3(land ? 2 : 0, land ? .2 : 1.2, 0).yRot(-v.getYRot() * (float) (Math.PI / 180)); p.teleportTo(v.getX() + s.x, v.getY() + s.y, v.getZ() + s.z); return 0; });
			look(server(p -> (double) v.getYRot()) + (land ? 100 : 0), 25); pause(30); shot("83_" + id + "_fuera");
			in.pressKey(InputConstants.KEY_F); pause(8);
			check(id + ": F sube al volante", server(p -> p.getVehicle() == v && v.getControllingPassenger() == p), server(p -> p.getVehicle() + "")); look(server(p -> (double) v.getYRot()), 8); pause(4); shot("84_" + id + "_dentro");
			Vec3 from = server(p -> v.position()); double y0 = server(p -> (double) v.getYRot());
			in.holdKey(o -> o.keyUp); pause(12); in.holdKey(o -> o.keyRight); pause(14); in.releaseKey(o -> o.keyRight); double pace = server(p -> v.pace()); shot("85_" + id + "_marcha"); in.releaseKey(o -> o.keyUp);
			double run = server(p -> v.position().distanceTo(from)), turn = net.minecraft.util.Mth.wrapDegrees(server(p -> (double) v.getYRot()) - y0);
			check(id + ": acelera", run > (land ? 4 : 5), String.format("%.1f m, %.0f km/h", run, pace * 72)); check(id + ": gira a la derecha", turn > 8, turn);
			check(id + ": servidor y cliente coinciden", ctx.computeOnClient(mc -> mc.player.getVehicle() != null && mc.player.getVehicle().position().distanceTo(v.position()) < 2.5), "");
			in.holdKeyFor(o -> o.keyJump, 30); pause(4); check(id + ": frena", server(p -> v.pace()) < .06, server(p -> v.pace()));
			if (!land) check("la barca flota", server(p -> Math.abs(v.getY() - 63.57)) < .3, server(p -> v.getY()));
			in.pressKey(InputConstants.KEY_F); pause(8); check(id + ": F baja", server(p -> !p.isPassenger() && !p.isInWall()), server(p -> p.position()));
		}
	}
}
