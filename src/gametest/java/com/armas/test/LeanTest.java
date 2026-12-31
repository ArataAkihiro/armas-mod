package com.armas.test;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.Stance;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Inclinarse: cámara, balas y cabeza expuesta. */
final class LeanTest extends Probe {
	private double side() { return ctx.computeOnClient(mc -> mc.gameRenderer.mainCamera().position().x - mc.player.getEyePosition().x); }
	@Override void play() {
		var in = ctx.getInput();
		var ana = server(p -> Bots.join(p.level().getServer(), "Ana")); pause(10);
		double cx = server(p -> { double x = ((com.armas.game.Ffa) com.armas.game.Game.current()).field().cx; for (int i = -12; i <= 12; i++) for (int z = -4; z <= 20; z++) p.level().setBlock(new BlockPos((int) x + i, 99, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
			Bots.loaded(ana); p.teleportTo(x + .5, 100, .5); ana.teleportTo(x + .5, 100, 10.5); ana.setYRot(180); p.getInventory().clearContent(); com.armas.Inv.give(p, Armas.loaded((GunItem) Armas.ITEMS.get("mini14"))); com.armas.Inv.select(p, 0); return x; });
		look(0, 0); pause(45);
		check("sin inclinarse, la vista está centrada", Math.abs(side()) < .02, side());
		in.holdKey(InputConstants.KEY_C); pause(8); double r = side(); shot("61_derecha"); boolean known = server(p -> Stance.lean(p)) == 1; in.releaseKey(InputConstants.KEY_C); pause(8);
		check("C inclina a la derecha", r < -.5 && known, r); // mirando a +Z, la derecha es -X
		int guns = server(p -> p.getInventory().getItem(0).getCount() + p.getInventory().getItem(1).getCount());
		in.holdKey(InputConstants.KEY_Q); pause(8); double l = side(); in.releaseKey(InputConstants.KEY_Q); pause(8);
		check("Q inclina a la izquierda y no tira el arma", l > .5 && server(p -> p.getInventory().getItem(0).getCount() + p.getInventory().getItem(1).getCount()) == guns, l);
		check("al soltar vuelve", Math.abs(side()) < .02, side());
		server(p -> { p.level().setBlock(new BlockPos((int) cx - 1, 101, 0), Blocks.STONE.defaultBlockState(), 3); return 0; }); pause(3);
		in.holdKey(InputConstants.KEY_C); pause(8); double w = side(); in.releaseKey(InputConstants.KEY_C); pause(6); check("no atraviesa las paredes", w > -.45, w);
		// Rival tras un muro: solo asoma si se inclina. Mira hacia aquí, así que su derecha es +X
		server(p -> { p.level().setBlock(new BlockPos((int) cx - 1, 101, 0), Blocks.AIR.defaultBlockState(), 3); for (int y = 100; y < 103; y++) p.level().setBlock(new BlockPos((int) cx, y, 9), Blocks.STONE.defaultBlockState(), 3); ana.teleportTo(cx + .72, 100, 10.5); ana.setYRot(180); ana.setHealth(20); return 0; }); pause(6);
		Vec3 head = server(p -> { Stance.lean(ana, 1); Vec3 h = ana.getEyePosition().add(Stance.shift(ana, 1)); Stance.lean(ana, 0); return h; });
		double[] a = server(p -> { Vec3 d = head.subtract(p.getEyePosition()); return new double[] {Math.toDegrees(Math.atan2(-d.x, d.z)), -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))}; });
		look(a[0], a[1]); in.holdKey(o -> o.keyUse); pause(14); in.pressKey(o -> o.keyAttack); pause(8); check("a cubierto no le das", server(p -> ana.getHealth()) == 20, server(p -> ana.getHealth()));
		server(p -> { Stance.lean(ana, 1); return 0; }); pause(8); look(a[0], a[1]); pause(6); shot("62_rival_asomado"); in.pressKey(o -> o.keyAttack); pause(8); in.releaseKey(o -> o.keyUse);
		check("si se asoma, sí", server(p -> ana.getHealth()) < 20, server(p -> ana.getHealth()));
	}
}
