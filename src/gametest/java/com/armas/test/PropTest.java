package com.armas.test;

import com.armas.client.Disguise;
import com.armas.game.Ffa;
import com.armas.game.Game;
import com.armas.game.PropHunt;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Prop hunt entero, primero como presa y luego como cazador. */
final class PropTest extends Probe {
	@Override void play() {
		var in = ctx.getInput(); PropHunt g = (PropHunt) Game.current();
		check("solo, espera a que haya gente", g.state().equals("WAIT"), g.state());
		var ana = server(p -> Bots.join(p.level().getServer(), "Ana")); var beto = server(p -> Bots.join(p.level().getServer(), "Beto")); pause(10);
		server(p -> { Bots.loaded(ana); Bots.loaded(beto); g.force(ana); return 0; }); pause(20);
		check("papeles repartidos", server(p -> g.hunter(ana) && !g.hunter(p) && !g.hunter(beto) && g.disguise(p) != null && g.disguise(beto) != null), g.state());
		check("te ves desde fuera y convertido", ctx.computeOnClient(mc -> Disguise.mine() && !mc.options.getCameraType().isFirstPerson() && mc.player.isInvisible() && Disguise.drawn() > 0), ctx.computeOnClient(mc -> Disguise.drawn()));
		shot("90_presa");
		server(p -> { p.setYRot(0); return 0; }); photo("mini_prop");
		// Una esquina lisa para copiar, fijarse y poner señuelos
		BlockPos base = server(p -> { BlockPos b = new BlockPos(g.field().cx, 100, 0); for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) p.level().setBlock(b.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
			p.level().setBlock(b.offset(0, 0, 3), Blocks.BOOKSHELF.defaultBlockState(), 3); p.level().setBlock(b.offset(1, 0, 3), Blocks.BARREL.defaultBlockState(), 3); p.teleportTo(b.getX() + .3, 100, b.getZ() + .8); return b; });
		look(0, 32); pause(15); in.pressKey(o -> o.keyUse); pause(6);
		check("clic derecho copia el bloque", server(p -> g.disguise(p).is(Blocks.BOOKSHELF)), server(p -> g.disguise(p) + "")); shot("91_copiado");
		in.pressKey(o -> o.keyAttack); pause(8);
		check("clic izquierdo te encaja", server(p -> g.still(p) && Math.abs(p.getX() - base.getX() - .5) < .01 && Math.abs(p.getZ() - base.getZ() - .5) < .01), server(p -> p.position()));
		in.holdKeyFor(o -> o.keyUp, 15); check("fijado no te mueves", server(p -> Math.abs(p.getZ() - base.getZ() - .5)) < .06, server(p -> p.position())); shot("92_fijado");
		in.pressKey(o -> o.keyAttack); pause(4); Vec3 at = server(p -> p.position()); look(180, 10); pause(2); in.holdKeyFor(o -> o.keyUp, 15); pause(3);
		check("suelto vuelves a andar", server(p -> !g.still(p) && p.position().distanceTo(at) > 1.5), server(p -> p.position().distanceTo(at)));
		in.pressKey(InputConstants.KEY_V); pause(5); check("V pone un señuelo", g.fakes() == 1, g.fakes()); shot("93_senuelo");
		check("el cazador espera quieto", server(p -> !g.canFight(ana) && ana.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)), "");
		server(p -> { g.skip(); return 0; }); pause(5); check("empieza la caza", g.state().equals("SEEK") && server(p -> g.canFight(ana) && !g.canFight(p)), g.state());
		int had = server(p -> g.points(p)); in.pressKey(InputConstants.KEY_G); pause(5); check("silbar da puntos", server(p -> g.points(p)) == had + 3, server(p -> g.points(p)));

		// Ahora de cazador
		server(p -> { g.force(p); return 0; }); pause(45);
		check("se quitan los señuelos y el disfraz", g.fakes() == 0 && server(p -> g.disguise(p) == null && p.getScale() == 1) && ctx.computeOnClient(mc -> !Disguise.mine() && mc.options.getCameraType().isFirstPerson()), g.fakes()); shot("94_cazador_espera");
		server(p -> { g.skip(); return 0; }); pause(5);
		server(p -> { p.level().setBlock(base.offset(0, 0, 3), Blocks.AIR.defaultBlockState(), 3); p.level().setBlock(base.offset(1, 0, 3), Blocks.AIR.defaultBlockState(), 3); p.teleportTo(base.getX() + .5, 100, base.getZ() - 8.5); beto.teleportTo(base.getX() + .5, 100, base.getZ() + .5); return 0; });
		look(0, 5); pause(25); shot("95_presa_delante");
		look(40, 60); pause(3); float life = server(p -> p.getHealth()); in.pressKey(o -> o.keyAttack); pause(6); check("fallar quita vida", server(p -> p.getHealth()) < life, life + " -> " + server(p -> p.getHealth()));
		// Se apunta al borde del bloque, fuera del jugador pero dentro del disfraz
		server(p -> { p.setHealth(10); return 0; }); aim(new Vec3(base.getX() + .88, 100.5, base.getZ() + .5)); pause(4);
		in.pressKey(o -> o.keyAttack); pause(8); check("acertar al borde del disfraz cuenta", server(p -> beto.getHealth()) < 20, server(p -> beto.getHealth()));
		server(p -> { beto.setHealth(1); p.setHealth(10); return 0; }); int pts = server(p -> g.points(p)); aim(new Vec3(base.getX() + .5, 100.5, base.getZ() + .5)); pause(12); in.pressKey(o -> o.keyAttack); pause(8);
		check("cazar puntúa y cura", server(p -> g.points(p)) == pts + 10 && server(p -> p.getHealth()) > 12, server(p -> g.points(p) + " " + p.getHealth()));
		check("la presa cazada pasa a cazar", server(p -> g.hunter(beto) && !g.hunter(ana)), "");
		// Pistas: en 21 s tiene que haber silbado y salir en el mapa
		boolean clue = false; for (int i = 0; i < 44 && !clue; i++) { pause(10); clue = ctx.computeOnClient(mc -> com.armas.client.MapView.marks().stream().anyMatch(m -> m.kind() == com.armas.Net.CLUE)); }
		check("los silbidos marcan una zona en el mapa", clue, ""); shot("96_pista");
		// Fin por tiempo, y al salir todo queda como estaba
		server(p -> { g.skip(); return 0; }); pause(4); check("si aguantan, ganan las presas", g.state().equals("END"), g.state());
		server(p -> { g.skip(); return 0; }); pause(6); check("pasa a la siguiente ronda", g.state().equals("HIDE") && g.round() == 2, g.state() + " " + g.round());
		in.pressKey(InputConstants.KEY_N); pause(6); shot("97_modos"); in.pressKey(InputConstants.KEY_N); pause(4);
		server(p -> Game.request(p, "ffa@puerto")); ctx.waitFor(mc -> Game.current() instanceof Ffa, 1200); pause(30);
		check("al cambiar de modo todo vuelve a su sitio", server(p -> p.getScale() == 1 && !p.isInvisible() && p.level().getWorldBorder().getSize() > 1e6 && p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) > .09) && ctx.computeOnClient(mc -> !Disguise.mine() && mc.options.getCameraType().isFirstPerson()), "");
	}
	/** Foto sin interfaz para la tarjeta del modo. */
	private void photo(String name) {
		server(p -> { BlockPos b = new BlockPos(Game.current() instanceof PropHunt g ? g.field().cx : 0, 64, -41); p.level().setBlock(b.offset(2, 0, 2), Blocks.BARREL.defaultBlockState(), 3); p.level().setBlock(b.offset(-1, 0, 3), Blocks.SPRUCE_PLANKS.defaultBlockState(), 3); p.teleportTo(b.getX() + .5, 64, b.getZ() + .5); return 0; });
		look(20, 18); ctx.runOnClient(mc -> mc.gui.hud.toggle()); pause(30);
		ctx.takeScreenshot(net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions.of(name).disableCounterPrefix().withSize(1280, 720)); ctx.runOnClient(mc -> mc.gui.hud.toggle());
	}
	private void aim(Vec3 to) { double[] a = server(p -> { Vec3 d = to.subtract(p.getEyePosition()); return new double[] {Math.toDegrees(Math.atan2(-d.x, d.z)), -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))}; }); look(a[0], a[1]); }
}
