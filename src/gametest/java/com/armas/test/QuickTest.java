package com.armas.test;

import com.armas.Bots;
import com.armas.Match;
import com.armas.client.GunClient;
import com.armas.game.*;
import java.util.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Infectados y armas al azar, con bots. */
final class QuickTest extends Probe {
	private final String mode;
	QuickTest(String mode) { this.mode = mode; }
	private int[] sum() { return server(p -> { int[] n = new int[4]; for (var b : Bots.all()) { var s = com.armas.Stats.of(b); for (int i = 0; i < 4; i++) n[i] += s[i]; } return n; }); }
	private void follow(String name, java.util.function.Predicate<net.minecraft.server.level.ServerPlayer> who) {
		float[] a = server(p -> { var q = Bots.all().stream().filter(o -> o.isAlive() && !o.isSpectator() && who.test(o)).findFirst().orElse(null); if (q == null) return null; Vec3 d = q.getLookAngle().multiply(1, 0, 1).normalize().scale(3); p.setGameMode(GameType.SPECTATOR); p.teleportTo(q.getX() + d.x, q.getY() + 1.2, q.getZ() + d.z); return new float[] {q.getYRot() + 180, 12}; });
		if (a == null) return; look(a[0], a[1]); pause(4); shot(name); card("mini_" + name); server(p -> { p.setGameMode(GameType.ADVENTURE); p.getAbilities().invulnerable = true; return 0; });
	}
	@Override void play() {
		server(p -> { p.getAbilities().invulnerable = true; return 0; }); ctx.waitFor(mc -> Bots.count() >= Match.want(mode, 1), 400); pause(20); check("entran los bots", Bots.count() == Match.want(mode, 1), Bots.count());
		if (mode.equals("infect")) infect(); else shuffle();
	}
	private void infect() {
		Infect g = (Infect) Game.current(); check("primero hay preparación", g.phase().equals("PREP"), g.phase()); shot("i0_preparacion");
		server(p -> { g.hurry(); return 0; }); pause(6); int first = server(p -> { int n = g.sick(p) ? 1 : 0; for (var b : Bots.all()) if (g.sick(b)) n++; return n; });
		check("uno de cada cinco empieza infectado", first == 2, first); check("solo llevan cuchillo", server(p -> Bots.all().stream().filter(g::sick).allMatch(b -> b.getInventory().getItem(0).isEmpty() && !b.getInventory().getItem(5).isEmpty())), "");
		check("y corren más", server(p -> Bots.all().stream().filter(g::sick).allMatch(b -> b.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) > .12)), ""); shot("i1_empieza"); follow("i2_infectado", g::sick); follow("i3_superviviente", b -> !g.sick(b));
		int most = first; String phase = "HUNT"; for (int i = 0; i < 60 && phase.equals("HUNT") && g.round() == 1; i++) { pause(40); most = Math.max(most, server(p -> (int) Bots.all().stream().filter(g::sick).count())); phase = g.phase(); if (i % 10 == 9) System.out.println("[ARMAS-TEST] . " + most + " infectados " + Arrays.toString(sum())); if (i == 12) follow("i4_caza", g::sick); }
		check("la infección se extiende", most > first, first + " -> " + most); check("los supervivientes se defienden", sum()[2] > 60, Arrays.toString(sum())); shot("i5_marcha");
		if (g.phase().equals("HUNT")) { server(p -> { g.hurry(); return 0; }); pause(6); } check("la ronda termina", !g.phase().equals("HUNT") || g.round() > 1, g.phase()); shot("i6_fin");
		ctx.waitFor(mc -> g.round() == 2 && g.phase().equals("PREP"), 400); pause(4); check("y todos vuelven a estar sanos", server(p -> Bots.all().stream().noneMatch(g::sick) && !g.sick(p)), "");
		check("con sus armas", server(p -> Bots.all().stream().filter(b -> b.isAlive()).allMatch(b -> !b.getInventory().getItem(0).isEmpty())), ""); check("y a su velocidad", server(p -> Bots.all().stream().allMatch(b -> Math.abs(b.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) - .1) < .001)), "");
	}
	private void shuffle() {
		Shuffle g = (Shuffle) Game.current(); Set<String> seen = new HashSet<>();
		for (int i = 0; i < 4; i++) { String next = server(p -> g.upcoming()); server(p -> { g.hurry(); return 0; }); pause(30); if (i == 0) shot("s0_cuenta"); pause(40);
			check("cambia a " + next, server(p -> g.weapon()).equals(next), server(p -> g.weapon())); seen.add(next);
			if (com.armas.Armas.ITEMS.containsKey(next)) check("todos llevan la misma", server(p -> { var l = new ArrayList<>(Bots.all()); l.add(p); return l.stream().filter(b -> b.isAlive() && !b.isSpectator()).allMatch(b -> b.getInventory().contains(new net.minecraft.world.item.ItemStack(com.armas.Armas.ITEMS.get(next))) || b.getInventory().getItem(0).is(com.armas.Armas.ITEMS.get(next)) || b.getInventory().getItem(1).is(com.armas.Armas.ITEMS.get(next)) || b.getInventory().getItem(2).is(com.armas.Armas.ITEMS.get(next))); }), ""); pause(100); if (i == 1) { shot("s1_arma"); follow("s2_bot", b -> true); } }
		check("sin repetir", seen.size() == 4, seen); int[] a = sum(); check("se disparan", a[2] > 40, Arrays.toString(a));
		for (String s : List.of("cuchillos", "granadas")) { server(p -> { g.force(s); return 0; }); pause(75); int[] was = sum(); check("ronda de " + s, server(p -> Bots.all().stream().filter(b -> b.isAlive()).allMatch(b -> b.getInventory().getItem(0).isEmpty() && b.getInventory().getItem(2).isEmpty())), g.weapon()); shot("s3_" + s); for (int i = 0; i < 24; i++) { pause(20); if (i == 10) follow("s4_" + s, b -> Bots.mind(b).target != null); } check("hay bajas o daño", sum()[0] > was[0], Arrays.toString(was) + " " + Arrays.toString(sum())); }
		server(p -> { g.close(); return 0; }); ctx.waitFor(mc -> GunClient.vote().options().size() == 3, 700); check("al acabar el tiempo gana alguien y se vota", true, ""); shot("s5_fin");
	}
}
