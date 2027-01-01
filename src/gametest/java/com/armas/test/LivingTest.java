package com.armas.test;

import com.armas.Armas;
import com.armas.Match;
import com.armas.client.*;
import com.armas.game.*;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Tiempo, linternas, cristales, puertas y barriles; y fotos de los mapas nuevos. */
final class LivingTest extends Probe {
	private void aim(Vec3 to) { double[] a = server(p -> { Vec3 d = to.subtract(p.getEyePosition()); return new double[] {Math.toDegrees(Math.atan2(-d.x, d.z)), -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))}; }); look(a[0], a[1]); }
	private Ffa g() { return (Ffa) Game.current(); }
	private void at(double x, double y, double z) { server(p -> { p.teleportTo(g().field().cx + x, Field.Y + y, z); return 0; }); }
	private void view(String n, double x, double y, double z, double tx, double ty, double tz) { at(x, y, z); pause(14); aim(new Vec3(g().field().cx + tx, Field.Y + ty, tz)); pause(5); shot(n); }
	private void map(String id) { server(p -> Game.request(p, "ffa@" + id)); ctx.waitFor(mc -> Game.current() instanceof Ffa f && f.field().id.equals(id) && f.items() > 5, 1500); pause(40); server(p -> { p.getAbilities().invulnerable = true; p.getInventory().setItem(0, Armas.loaded((com.armas.GunItem) Armas.ITEMS.get("m416"))); com.armas.Inv.select(p, 0); return 0; }); }
	@Override void play() {
		Match.sky = 0; map("centro");
		view("m1_centro", 0, 6, -33, 0, 3, 10); view("m2_centro_abajo", 0, 0, 30, 0, 3, -10); view("m3_tienda", 24, 0, -21, 40, 1, -21); view("m4_fondo", -14, 6, -44, 14, 6, -46);
		int lit = server(p -> g().scene().drums().size()); check("hay barriles repartidos por parejas", lit >= 6 && lit % 2 == 0, lit);
		// Cristal
		BlockPos pane = server(p -> { for (BlockPos b : BlockPos.betweenClosed(g().field().cx + 19, Field.Y, -40, g().field().cx + 19, Field.Y + 2, 0)) if (p.level().getBlockState(b).is(Blocks.GLASS_PANE)) return b.immutable(); return null; });
		server(p -> { p.teleportTo(pane.getX() - 4.5, Field.Y, pane.getZ() + .5); return 0; }); pause(6); aim(Vec3.atCenterOf(pane.above())); pause(4); ctx.getInput().holdKeyFor(o -> o.keyAttack, 5); pause(6);
		check("el cristal se rompe", server(p -> p.level().getBlockState(pane.above()).isAir()) && server(p -> g().scene().broken()) > 0, server(p -> g().scene().broken())); shot("m5_cristal");
		// Barril: explota, y daña a quien esté cerca
		BlockPos d = server(p -> g().scene().drums().iterator().next()); Vec3 from = server(p -> { var c = com.armas.Nav.of(p.level()).around(Vec3.atBottomCenterOf(d).add(1, 0, 0), 10).stream().map(b -> Vec3.atBottomCenterOf(b)).filter(v -> v.distanceTo(Vec3.atBottomCenterOf(d)) > 7 && p.level().clip(new net.minecraft.world.level.ClipContext(v.add(0, 1.6, 0), Vec3.atCenterOf(d), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getBlockPos().equals(d)).findFirst().orElseThrow(); p.teleportTo(v(c).x, v(c).y, v(c).z); return c; });
		pause(6); aim(Vec3.atCenterOf(d)); pause(4); shot("m6_barril"); ctx.getInput().holdKeyFor(o -> o.keyAttack, 4); pause(4); shot("m7_mecha"); pause(10); check("el barril explota", server(p -> p.level().getBlockState(d).isAir()), ""); shot("m8_explosion");
		server(p -> { p.teleportTo(p.getX() + 30, p.getY(), p.getZ()); g().scene().soon(); return 0; }); at(0, 0, 48); pause(45); check("al rato vuelve a estar entero", server(p -> g().scene().broken()) == 0 && server(p -> p.level().getBlockState(d).is(Armas.DRUM)), server(p -> g().scene().broken()));
		// Puerta con F
		BlockPos door = server(p -> g().field().doors.getFirst()); check("hay puertas", door != null, server(p -> g().field().doors.size()));
		double side = door.getX() > server(p -> g().field().cx) ? -1.5 : 1.5; server(p -> { p.teleportTo(door.getX() + .5 + side, door.getY(), door.getZ() + .5); return 0; }); pause(6); aim(Vec3.atCenterOf(door)); pause(6); shot("m9_puerta");
		check("la ayuda lo dice", KeyGuide.text().contains("puerta"), KeyGuide.text()); ctx.getInput().pressKey(o -> o.keySwapOffhand); pause(6); check("F la abre", server(p -> p.level().getBlockState(door).getValue(DoorBlock.OPEN)), ""); shot("m9b_abierta"); ctx.getInput().pressKey(o -> o.keySwapOffhand); pause(6); check("y la cierra", server(p -> !p.level().getBlockState(door).getValue(DoorBlock.OPEN)), "");
		Match.sky = 1; map("metro"); view("n1_metro", 0, 0, -36, 0, 2, 20); view("n2_puente", 0, 7, 0, 20, 2, -30); view("n3_tren", 6, 0, -30, 6, 1, 0); view("n4_vestibulo", -30, 7, -50, 20, 7, -46);
		check("es de noche", ctx.computeOnClient(mc -> Sky.kind()) == 1, ctx.computeOnClient(mc -> Sky.kind())); map("zona"); pause(10); shot("o1_noche"); key(InputConstants.KEY_L); pause(12); check("la linterna alumbra", ctx.computeOnClient(mc -> Sky.spots()) > 0 && server(p -> g().lit(p)), ctx.computeOnClient(mc -> Sky.spots())); look(30, 12); pause(12); shot("o2_linterna");
		long slow = 0; for (int i = 0; i < 30; i++) { look(i * 12, 8); pause(2); slow = Math.max(slow, ctx.computeOnClient(mc -> (long) mc.getFps())); } check("va fluido girando con ella", ctx.computeOnClient(mc -> mc.getFps()) > 25, ctx.computeOnClient(mc -> mc.getFps()) + " fps, máx " + slow);
		key(InputConstants.KEY_L); pause(12); shot("o3_vision"); check("visión nocturna", ctx.computeOnClient(mc -> mc.player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION)), ""); key(InputConstants.KEY_L); pause(10); check("todo apagado", ctx.computeOnClient(mc -> Sky.spots()) == 0 && ctx.computeOnClient(mc -> !mc.player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION)), "");
		Match.sky = 2; map("puerto"); pause(60); shot("o4_lluvia"); check("llueve", ctx.computeOnClient(mc -> mc.level.getRainLevel(1)) > .9, ""); Match.sky = 3; map("nieve"); pause(20); shot("o5_niebla"); Match.sky = 4; map("zona"); pause(60); shot("o6_tormenta");
		server(p -> Game.request(p, "lobby")); ctx.waitFor(mc -> Game.current() instanceof Lobby, 1200); pause(60); check("en el lobby vuelve a ser de día", ctx.computeOnClient(mc -> Sky.kind() == 0 && mc.level.getRainLevel(1) < .1), ""); 
	}
	private static Vec3 v(Vec3 v) { return v; }
}
