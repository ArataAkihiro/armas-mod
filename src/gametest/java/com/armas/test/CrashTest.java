package com.armas.test;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.Vehicle;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.item.ItemStack;

/** Atropellos, copilotos, balas y explosión de vehículos, en una pista lisa. */
final class CrashTest extends Probe {
	@Override void play() {
		var in = ctx.getInput();
		var bot = server(p -> Bots.join(p.level().getServer(), "Beto")); pause(10); server(p -> { Bots.loaded(bot); return 0; }); pause(45);
		// Copiloto, atropello y explosión en una pista lisa
		var car = server(p -> {
			for (int x = -16; x <= 16; x++) for (int z = -40; z <= 40; z++) p.level().setBlock(new net.minecraft.core.BlockPos(x, 119, z), net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState(), 2);
			var v = Vehicle.spawn(p.level(), "coche", .5, 120, -30.5, 0); p.setHealth(20); p.teleportTo(2.5, 120, -30.5); bot.setHealth(20); bot.teleportTo(.5, 120, 5.5); return v; });
		pause(20); in.pressKey(InputConstants.KEY_F); pause(6); look(0, 5);
		in.holdKey(o -> o.keyUp); pause(10); shot("86_conduciendo"); double top = 0; for (int i = 0; i < 60 && server(p -> car.getZ() < 9 && bot.getHealth() == 20); i++) { top = Math.max(top, server(p -> car.pace())); pause(1); } in.releaseKey(o -> o.keyUp);
		check("atropella", server(p -> bot.getHealth() < 14), server(p -> bot.getHealth()) + String.format(" a %.0f km/h", top * 72));
		in.holdKeyFor(o -> o.keyJump, 40); pause(4);
		var eva = server(p -> { var e = Bots.join(p.level().getServer(), "Eva"); return e; }); pause(10);
		server(p -> { eva.setGameMode(net.minecraft.world.level.GameType.ADVENTURE); eva.startRiding(car, true, false); return 0; }); pause(4);
		check("caben copilotos", server(p -> car.getPassengers().size() == 2 && car.getControllingPassenger() == p && !Vehicle.busy(eva) && Vehicle.busy(p)), server(p -> car.getPassengers().size()));
		look(server(p -> (double) car.getYRot()) - 70, 10); pause(4); shot("87_copiloto");
		in.pressKey(InputConstants.KEY_F); pause(8);
		server(p -> { eva.stopRiding(); eva.teleportTo(12, 120, 30); p.getInventory().clearContent(); ItemStack s = Armas.loaded((GunItem) Armas.ITEMS.get("akm")); com.armas.Inv.give(p, s); com.armas.Inv.select(p, 0); p.setHealth(20); p.teleportTo(car.getX() - 9, 120, car.getZ()); return 0; });
		pause(6); look(-90, 6); pause(8);
		float before = server(p -> car.health()); in.holdKey(o -> o.keyAttack); pause(20); in.releaseKey(o -> o.keyAttack); pause(4);
		check("las balas dañan el coche", server(p -> car.health()) < before, before + " -> " + server(p -> car.health())); shot("88_disparado");
		server(p -> { car.damage(500, p); return 0; }); pause(2); shot("89_explosion");
		check("explota y no queda", server(p -> car.isRemoved() && p.isAlive()), "");
	}
}
