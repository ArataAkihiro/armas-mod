package com.armas.client;

import com.armas.Armas;
import com.armas.Boss;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** Cuerpos de los jefes, hechos de cajas de colores. Medidas en dieciseisavos de bloque, de cara a -Z. */
public final class BossRenderer extends EntityRenderer<Boss, BossRenderer.State> {
	public static final class State extends EntityRenderState { Boss.Kind kind = Boss.Kind.CARNICERO; int act; float yaw, head, pitch, step, pace, death, time, since, life; boolean hurt; }
	private static final RenderType SKIN = RenderTypes.entityCutout(Armas.id("textures/entity/jefe.png"));
	public BossRenderer(EntityRendererProvider.Context c) { super(c); shadowRadius = .7f; }

	@Override public State createRenderState() { return new State(); }
	@Override protected AABB getBoundingBoxForCulling(Boss b, float pt) { return super.getBoundingBoxForCulling(b, pt).inflate(1.5); }
	@Override public void extractRenderState(Boss b, State s, float pt) {
		super.extractRenderState(b, s, pt);
		s.kind = b.kind(); s.act = b.act(); s.since = b.since() + pt; s.yaw = Mth.rotLerp(pt, b.yBodyRotO, b.yBodyRot); s.head = Mth.wrapDegrees(Mth.rotLerp(pt, b.yHeadRotO, b.yHeadRot) - s.yaw); s.pitch = b.getXRot(pt);
		s.step = b.walkAnimation.position(pt) * .7f; s.pace = Math.min(1, b.walkAnimation.speed(pt)); s.death = b.deathTime > 0 ? Math.min(1, (b.deathTime + pt) / 18) : 0; s.time = b.tickCount + pt; s.hurt = b.hurtTime > 0; s.life = b.getHealth() / b.getMaxHealth();
	}

	private PoseStack pose; private SubmitNodeCollector out; private int light, overlay;
	/** Caja apoyada en y, centrada en x y z. */
	private void box(int color, float x, float y, float z, float w, float h, float d) { box(color, x, y, z, w, h, d, light); }
	private void glow(int color, float x, float y, float z, float w, float h, float d) { box(color, x, y, z, w, h, d, 0xF000F0); }
	private void box(int color, float x, float y, float z, float w, float h, float d, int light) {
		int over = overlay, c = 0xFF000000 | color; float a = (x - w / 2) / 16, b = (x + w / 2) / 16, e = y / 16, f = (y + h) / 16, g = (z - d / 2) / 16, i = (z + d / 2) / 16;
		out.submitCustomGeometry(pose, SKIN, (p, v) -> {
			quad(p, v, c, light, over, w, h, 0, 0, -1, b, e, g, a, e, g, a, f, g, b, f, g); quad(p, v, c, light, over, w, h, 0, 0, 1, a, e, i, b, e, i, b, f, i, a, f, i);
			quad(p, v, c, light, over, d, h, -1, 0, 0, a, e, g, a, e, i, a, f, i, a, f, g); quad(p, v, c, light, over, d, h, 1, 0, 0, b, e, i, b, e, g, b, f, g, b, f, i);
			quad(p, v, c, light, over, w, d, 0, 1, 0, a, f, i, b, f, i, b, f, g, a, f, g); quad(p, v, c, light, over, w, d, 0, -1, 0, a, e, g, b, e, g, b, e, i, a, e, i);
		});
	}
	private static void quad(PoseStack.Pose p, VertexConsumer v, int c, int light, int over, float tw, float th, float nx, float ny, float nz, float... q) {
		float u = Math.min(1, tw / 64), t = Math.min(1, th / 64); float[] us = {0, u, u, 0}, ts = {t, t, 0, 0};
		for (int i = 0; i < 4; i++) v.addVertex(p, q[i * 3], q[i * 3 + 1], q[i * 3 + 2]).setColor(c).setUv(us[i], ts[i]).setOverlay(over).setLight(light).setNormal(p, nx, ny, nz);
	}
	/** Pieza articulada: gira (en grados) alrededor de ese punto; dentro, las medidas cuelgan de él. */
	private void limb(float x, float y, float z, float rx, float ry, float rz, Runnable r) {
		pose.pushPose(); pose.translate(x / 16, y / 16, z / 16); if (ry != 0) pose.rotateDegrees(Axis.YP, ry); if (rx != 0) pose.rotateDegrees(Axis.XP, rx); if (rz != 0) pose.rotateDegrees(Axis.ZP, rz); r.run(); pose.popPose();
	}
	private void legs(State s, int color, int shoe, float gap, float hip, float w) {
		for (int i = -1; i <= 1; i += 2) limb(i * gap, hip, 0, Mth.sin(s.step + (i > 0 ? 0 : Mth.PI)) * 38 * s.pace, 0, 0, () -> { box(color, 0, -hip, 0, w, hip, w); box(shoe, 0, -hip, -1, w + 1, 3, w + 3); });
	}
	private void eyes(int color, float y, float z, float gap, float size) { glow(color, -gap, y, z, size, size, .6f); glow(color, gap, y, z, size, size, .6f); }

	@Override public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState cam) {
		if (s.act != Boss.BURIED && !s.isInvisible) {
			this.pose = pose; this.out = out; light = s.lightCoords; overlay = OverlayTexture.pack(0, s.hurt || s.death > 0);
			pose.pushPose(); pose.rotateDegrees(Axis.YP, 180 - s.yaw); if (s.death > 0) pose.rotateDegrees(Axis.XP, Mth.sqrt(s.death) * 88);
			float swing = Mth.sin(s.step) * 32 * s.pace, idle = Mth.sin(s.time * .08f) * 3, up = s.act == Boss.WARN ? Math.min(1, s.since / 8) : 0, hit = s.act == Boss.STRIKE ? Math.max(0, 1 - s.since / 10) : 0; boolean limp = s.act == Boss.STUN;
			body(s, swing, idle, up, hit, limp);
			pose.popPose();
		}
		super.submit(s, pose, out, cam);
	}

	private void body(State s, float swing, float idle, float up, float hit, boolean limp) {
		switch (s.kind) {
			case CARNICERO -> { // barriga enorme, delantal ensangrentado, cabeza de cerdo, cuchilla y gancho
				legs(s, 0x4A4238, 0x2B2622, 4.5f, 11, 6);
				box(0xB98A7A, 0, 10, 0, 17, 15, 13); box(0xE4DCCB, 0, 7, -6.6f, 13, 17, 1); box(0x8A1D1D, -2, 10, -7.2f, 6, 7, .6f); box(0x7A1616, 3, 17, -7.2f, 4, 3, .6f);
				limb(0, 25, 0, s.pitch * .5f + idle, -s.head * .6f, 0, () -> { box(0xD49A94, 0, 0, -1, 10, 9, 10); box(0xC4817C, 0, 1.5f, -7, 5, 4, 3); box(0x4A2320, -1.2f, 3, -8.6f, 1, 1.5f, .4f); box(0x4A2320, 1.2f, 3, -8.6f, 1, 1.5f, .4f); eyes(0xFFE07A, 6, -6.2f, 2.8f, 1.4f); box(0xC4817C, -5, 8, -1, 3, 3, 1); box(0xC4817C, 5, 8, -1, 3, 3, 1); });
				limb(-10.5f, 23, 0, -swing - 25 - up * 110 + hit * 60, 0, 0, () -> { box(0xB98A7A, 0, -13, 0, 5, 14, 5); box(0x5B3A22, 0, -14, -3, 1.6f, 1.6f, 8); box(0xC9CED3, 0, -19, -9, 1, 9, 9); box(0x8A1D1D, 0, -19, -13, 1.2f, 9, 1.4f); });
				limb(10.5f, 23, 0, swing - up * 80 - hit * 90, 0, 0, () -> { box(0xB98A7A, 0, -13, 0, 5, 14, 5); box(0x6E747B, 0, -20, 0, 1.4f, 7, 1.4f); box(0x9AA2AA, 0, -21, -2, 1.4f, 1.6f, 5); box(0x9AA2AA, 0, -20, -4, 1.4f, 4, 1.4f); });
			}
			case VIUDA -> { // torso de mujer velada sobre abdomen y ocho patas de araña
				box(0x1B1620, 0, 8, 7, 14, 11, 15); box(0xA3122B, 0, 14, 14.8f, 5, 4, .6f); box(0x2A2230, 0, 8, -3, 8, 8, 8);
				for (int i = 0; i < 8; i++) { int side = i < 4 ? -1 : 1, k = i % 4; float w = Mth.sin(s.step * 1.4f + k * 1.6f + (side > 0 ? 0 : 2)) * 16 * s.pace; limb(side * 4, 12, -4 + k * 3.5f, 0, side * (-34 + k * 24) + w, 0, () -> { limb(0, 0, 0, 0, 0, side * (32 - up * 22), () -> box(0x2C2433, side * 6, 0, 0, 13, 2, 2)); limb(side * 11, 6.6f - up * 4, 0, 0, 0, side * -62, () -> box(0x15111A, side * 9, 0, 0, 19, 1.6f, 1.6f)); }); }
				limb(0, 15, -3, idle + up * 18, 0, 0, () -> { box(0x3A2D44, 0, 0, 0, 7, 10, 5); limb(-4.5f, 9, 0, -70 - up * 60, 0, 12, () -> box(0xCFC4BE, 0, -9, 0, 2, 10, 2)); limb(4.5f, 9, 0, -70 - up * 60, 0, -12, () -> box(0xCFC4BE, 0, -9, 0, 2, 10, 2));
					limb(0, 10, 0, s.pitch * .5f, -s.head, 0, () -> { box(0xD8CFC8, 0, 0, 0, 6, 7, 6); box(0x120E16, 0, 5, .6f, 8, 3, 8); box(0x120E16, 0, -4, 3.6f, 8, 10, 1); eyes(0xFF2E4A, 3.6f, -3.2f, 1.6f, 1.2f); eyes(0xFF2E4A, 1.8f, -3.2f, .8f, .8f); }); });
			}
			case CAMPANERO -> { // fraile encorvado con una campana de bronce por cabeza
				legs(s, 0x3B2E22, 0x201914, 3, 9, 5); box(0x54402C, 0, 7, 0, 13, 18, 9); box(0xC8B07A, 0, 14, -4.8f, 14, 2, 1); box(0x46341F, 0, 3, 0, 14, 5, 10);
				limb(0, 26, 0, idle, 0, (s.act == Boss.STRIKE ? Mth.sin(s.since * .8f) * 24 : idle) , () -> { box(0x6E5218, 0, 13, 0, 3, 3, 3); box(0xC08A2B, 0, 9, 0, 8, 4, 8); box(0xD29A34, 0, 4, 0, 11, 5, 11); box(0xE0AC45, 0, 0, 0, 15, 4, 15); box(0x3A2A0C, 0, -2.5f, 0, 3, 3, 3); eyes(0xFF9A2E, 5, -5.8f, 2.6f, 1.8f); });
				limb(-8, 23, 0, -swing - up * 140 + hit * 70, 0, 0, () -> { box(0x54402C, 0, -12, 0, 5, 13, 5); box(0x6B4A2A, 0, -13, -5, 2, 2, 16); box(0x8A8F96, 0, -15, -13, 6, 6, 5); });
				limb(8, 23, 0, swing, 0, 0, () -> { box(0x54402C, 0, -12, 0, 5, 13, 5); box(0x9BA58A, 0, -14, 0, 3, 3, 3); });
			}
			case PORTERO -> { // gigante de uniforme que va detrás de una puerta blindada
				legs(s, 0x23262C, 0x111317, 4, 11, 6); box(0x2D3340, 0, 11, 0, 15, 16, 8); box(0xD9B23A, -4, 21, -4.3f, 3, 3, .6f); box(0x15181E, 0, 11, 0, 15.6f, 2, 8.6f); box(0xE05252, 0, 15, 4.2f, 9, 8, .6f);
				limb(0, 27, 0, s.pitch * .5f + (limp ? 22 : 0), -s.head * .5f, 0, () -> { box(0x8FA07C, 0, 0, 0, 7, 7, 7); box(0x1A1D24, 0, 6, 0, 8.5f, 2.5f, 8.5f); box(0x1A1D24, 0, 6, -5, 8, 1, 3); eyes(0xFFFFFF, 3.5f, -3.7f, 1.7f, 1.2f); });
				limb(0, 23, -4, limp ? 58 : -up * 14 + hit * 10, 0, 0, () -> { for (int i = -1; i <= 1; i += 2) box(0x8FA07C, i * 8, -4, -2, 4, 4, 9); box(0x5C6672, 0, -20, -7, 19, 30, 2); box(0x737F8C, 0, -17, -8.2f, 15, 11, .6f); box(0x737F8C, 0, -4, -8.2f, 15, 11, .6f); box(0xD9B23A, 0, -5.4f, -8.4f, 19, 1.4f, .8f); box(0x2B3038, 6, -7, -9, 2, 4, 2); box(0x1D2228, 0, 4, -8.6f, 6, 2, .6f); });
			}
			case BUZO -> { // escafandra antigua con una bombona a la espalda
				legs(s, 0x8A6A35, 0x4B4F55, 3.8f, 11, 6.5f); box(0xA27D3F, 0, 10, 0, 14, 16, 10); box(0x6E4A1E, 0, 12, -5.2f, 14.4f, 2, .8f); box(0x5A3E1A, 0, 19, 0, 15, 3, 11);
				limb(0, 26, 0, idle * .5f, -s.head * .5f, 0, () -> { box(0xB87333, 0, 0, 0, 12, 12, 12); box(0x8C5522, 0, -1, 0, 14, 2, 14); glow(0x7CFF6B, 0, 3, -6.2f, 6, 6, .6f); box(0x8C5522, 0, 2, -6.6f, 8, 1, 1); box(0x8C5522, 0, 9, -6.6f, 8, 1, 1); box(0x8C5522, -3.8f, 2, -6.6f, 1, 8, 1); box(0x8C5522, 3.8f, 2, -6.6f, 1, 8, 1); glow(0x7CFF6B, 6.2f, 4, 0, .6f, 4, 4); glow(0x7CFF6B, -6.2f, 4, 0, .6f, 4, 4); });
				if (s.life > .02f) { box(0xC23B2E, -3.2f, 11, 7.5f, 5, 14, 5); box(0xC23B2E, 3.2f, 11, 7.5f, 5, 14, 5); box(0xE8E2D0, 0, 17, 7.6f, 12, 2, 5.6f); box(0x3C4046, 0, 25, 7.5f, 9, 2, 3); }
				limb(-9.5f, 24, 0, -35 - swing, 0, 0, () -> { box(0xA27D3F, 0, -13, 0, 5, 14, 5); box(0x4B4F55, 0, -16, 0, 5, 4, 5); }); limb(9.5f, 24, 0, -35 + swing, 0, 0, () -> { box(0xA27D3F, 0, -13, 0, 5, 14, 5); box(0x4B4F55, 0, -16, 0, 5, 4, 5); });
			}
			case SIAMESES -> { // dos cuerpos cosidos por el costado
				for (int i = -1; i <= 1; i += 2) { int k = i; limb(i * 4.5f, 0, 0, 0, i * -9, i * 5, () -> half(s, k, swing * k)); }
				for (int y = 12; y < 23; y += 3) box(0x1C1C1C, 0, y, -4.6f, 5, .8f, .6f); box(0x9C3A3A, 0, 11, 0, 3, 13, 8);
			}
			case MITAD -> half(s, s.time % 2 < 1 ? 1 : 1, swing);
			case TOPO -> { // cuerpo bajo y ancho, garras de excavadora y casco de minero con luz
				legs(s, 0x4B382E, 0xC98A7C, 4, 5, 5); limb(0, 5, 0, 14 + idle, 0, 0, () -> { box(0x5B4437, 0, 0, 1, 16, 14, 15); box(0x7A5E4D, 0, 1, -6.6f, 11, 10, 1);
					limb(0, 11, -5, s.pitch * .5f, -s.head * .6f, 0, () -> { box(0x5B4437, 0, 0, -2, 10, 8, 9); box(0xD98B86, 0, 1, -9, 4, 3, 6); box(0xF0E6D6, -1, -1, -9.5f, 1, 2, 1); box(0xF0E6D6, 1, -1, -9.5f, 1, 2, 1); box(0xE0B020, 0, 7, -1.5f, 11, 3, 10); glow(0xFFF6C0, 0, 7.5f, -7.4f, 3, 3, 2); });
					for (int i = -1; i <= 1; i += 2) { int k = i; limb(i * 9, 10, -2, -45 + swing * i - hit * 90, 0, i * 14, () -> { box(0x5B4437, 0, -9, 0, 5, 10, 5); box(0xC98A7C, 0, -12, -1, 8, 4, 6); for (int q = -1; q <= 1; q++) box(0xE9E2D2, q * 2.8f, -17, -2, 1.6f, 6, 1.6f); }); } });
			}
			case TITIRITERO -> { // flaco, con chistera y máscara, y cruces de madera en las manos
				legs(s, 0x2A1530, 0x120A16, 2.4f, 16, 3); box(0x5E1F5E, 0, 15, 0, 9, 13, 5); box(0x2A1530, 0, 9, 1.8f, 9, 8, 2); box(0xE8C547, 0, 17, -2.8f, 1.4f, 9, .6f); box(0xF3F0E6, 0, 26, -2.6f, 6, 2.4f, 1);
				limb(0, 28, 0, s.pitch * .4f, -s.head, idle * 2, () -> { box(0xF3F0E6, 0, 0, 0, 7, 8, 6); box(0x1C0F20, 0, 8, 0, 11, 1.2f, 10); box(0x1C0F20, 0, 9, 0, 7, 8, 6.6f); box(0xB02040, 0, 9.4f, 0, 7.3f, 1.6f, 6.9f); box(0xB02040, 0, 1, -3.3f, 5, 1, .6f); box(0xB02040, -2.4f, 1.6f, -3.3f, 1, 1.4f, .6f); box(0xB02040, 2.4f, 1.6f, -3.3f, 1, 1.4f, .6f); eyes(limp ? 0x555555 : 0xE65CFF, 4.6f, -3.3f, 1.7f, 1.5f); });
				for (int i = -1; i <= 1; i += 2) { int k = i; limb(i * 6, 26, 0, limp ? -10 : -80 + Mth.sin(s.time * .25f + i) * 14, 0, i * -16, () -> { box(0x5E1F5E, 0, -14, 0, 2.6f, 15, 2.6f); box(0xF3F0E6, 0, -16, 0, 3, 3, 3); box(0x9A6B3A, 0, -18, 0, 12, 1.4f, 1.6f); box(0x9A6B3A, 0, -18, 0, 1.6f, 1.4f, 12); }); }
			}
			case LOCOMOTORA -> { // caldera con patas: rejilla en la cara, chimenea y quitapiedras
				legs(s, 0x3A3F46, 0x23262B, 6, 11, 7); limb(0, 10, 0, s.act == Boss.STRIKE ? 24 : limp ? 34 : idle * .4f, 0, limp ? Mth.sin(s.time * .3f) * 5 : 0, () -> {
					box(0x2E343B, 0, 0, 0, 20, 22, 18); box(0xA8322A, 0, 3, 0, 20.8f, 2.4f, 18.8f); box(0xA8322A, 0, 17, 0, 20.8f, 2.4f, 18.8f); box(0x1B1F24, 0, 6, -9.4f, 14, 10, 1.4f);
					int fire = limp ? 0x5A2A18 : s.act == Boss.CALM ? 0xFF8A2A : 0xFFD54A; for (int i = -2; i <= 2; i++) glow(fire, i * 2.7f, 7, -10.2f, 1.4f, 8, .6f); eyes(fire, 19.5f, -9.4f, 5, 2.4f);
					box(0x3A3F46, 0, 22, 3, 7, 9, 7); box(0x23262B, 0, 30, 3, 9, 3, 9); box(0xC9A13A, -5, 22, -4, 3, 4, 3); for (int i = -2; i <= 2; i++) limb(i * 4, 0, -10, -30, 0, 0, () -> box(0xA8322A, 0, -8, 0, 2, 10, 2)); });
				for (int i = -1; i <= 1; i += 2) { int k = i; limb(i * 13, 28, 0, -25 + swing * i - up * 30, 0, 0, () -> { box(0x6B737C, 0, -5, 0, 6, 7, 7); box(0x3A3F46, 0, -17, 0, 5, 13, 5); box(0x8A929B, 0, -22, 0, 8, 6, 8); }); }
			}
			case COLMENAR -> { // un cuerpo hecho de panal, con celdas que brillan
				legs(s, 0x6B4A1C, 0x3B2A12, 4.5f, 11, 6); box(0xC98F2B, 0, 10, 0, 18, 11, 15); box(0xDDA63A, 0, 20, 0, 21, 9, 17); box(0xB07A20, 0, 28, 0, 15, 4, 13);
				int cell = limp ? 0x5A3A10 : 0xFFE05A; for (int y = 0; y < 3; y++) for (int x = -2; x <= 2; x++) if ((x + y) % 2 == 0) glow(cell, x * 3.6f, 12 + y * 5, y == 1 || y == 2 ? -8.7f : -7.7f, 2.6f, 2.6f, .6f);
				limb(0, 31, -2, s.pitch * .4f + idle, -s.head * .6f, 0, () -> { box(0x3A2A12, 0, 0, 0, 9, 8, 8); eyes(0xFF6A1A, 3, -4.2f, 2.6f, 2.6f); box(0x3A2A12, -3, 8, -2, 1, 6, 1); box(0x3A2A12, 3, 8, -2, 1, 6, 1); box(0x1E1508, -1.6f, -2, -4, 1.4f, 3, 1.4f); box(0x1E1508, 1.6f, -2, -4, 1.4f, 3, 1.4f); });
				for (int i = -1; i <= 1; i += 2) { int k = i; limb(i * 12.5f, 27, 0, -30 + swing * i, 0, i * 8, () -> { box(0xB07A20, 0, -15, 0, 6, 16, 6); box(0x3A2A12, 0, -20, -1, 3, 6, 3); }); limb(i * 6, 29, 8, 0, 0, i * (35 + Mth.sin(s.time * 2.4f) * 20), () -> box(0xE8F0F4, k * 9, 0, 0, 17, .6f, 7)); }
			}
			case NIDO -> { float b = 1 + Mth.sin(s.time * .2f) * .05f; box(0x8A5E1E, 0, 0, 0, 13 * b, 5, 13 * b); box(0xC98F2B, 0, 4, 0, 15 * b, 6, 15 * b); box(0xDDA63A, 0, 10, 0, 10 * b, 4, 10 * b); for (int i = 0; i < 4; i++) limb(0, 0, 0, 0, i * 90, 0, () -> { glow(0xFFE05A, -3, 5.5f, -7.7f, 3, 3, .6f); glow(0xFFE05A, 3, 7, -7.7f, 2, 2, .6f); }); }
			case RELOJERO -> { // un reloj de pared que anda, con péndulo y agujas en la cara
				legs(s, 0x2C2018, 0xB08A3A, 4, 12, 4); box(0x5A3821, 0, 11, 0, 16, 21, 9); box(0x2B1A0E, 0, 13, -4.7f, 10, 15, .6f); box(0x6E4729, 0, 31, 0, 18, 2, 11);
				limb(0, 27, -5.2f, 0, 0, Mth.sin(s.time * .157f) * 20, () -> { box(0xD8B24A, 0, -10, 0, 1, 10, .6f); box(0xF0CC60, 0, -13, 0, 4, 4, .8f); });
				limb(0, 33, 0, 0, -s.head * .4f, 0, () -> { box(0x5A3821, 0, 0, 0, 17, 15, 9); box(0xF4EBD2, 0, 1.5f, -4.8f, 13, 12, .6f); box(0x7A5030, 0, 15, 0, 11, 3, 8); box(0xD8B24A, 0, 18, 0, 3, 3, 3); for (int i = 0; i < 12; i++) { float a = i * Mth.PI / 6; box(0x2B1A0E, Mth.sin(a) * 5, 7 + Mth.cos(a) * 5, -5.2f, 1, 1, .4f); }
					float fast = s.act == Boss.CALM ? 1 : 9; limb(0, 7.5f, -5.4f, 0, 0, -s.time * fast, () -> box(0xB02020, 0, 0, 0, 1, 5.4f, .5f)); limb(0, 7.5f, -5.6f, 0, 0, -s.time * fast / 5, () -> box(0x1A1A1A, 0, 0, 0, 1.2f, 3.6f, .5f)); });
				for (int i = -1; i <= 1; i += 2) { int k = i; limb(i * 10, 29, 0, s.act == Boss.STRIKE ? -90 : swing * i - up * 70, 0, s.act == Boss.STRIKE ? i * 80 : i * 6, () -> { box(0xD8B24A, 0, -7, 0, 2.4f, 8, 2.4f); box(0xB08A3A, 0, -9, 0, 4, 3, 4); box(0xD8B24A, 0, -18, 0, 2, 10, 2); box(0xC9CED3, 0, -25, 0, 1, 8, 3); }); }
			}
			case REINA -> { // árbol coronado con falda de raíces
				for (int i = 0; i < 8; i++) { int k = i; limb(0, 12, 0, 0, i * 45, 0, () -> limb(0, 0, -5, -(34 + Mth.sin(s.step + k * 1.3f) * 14 * s.pace + up * 14), 0, 0, () -> { box(0x4A3322, 0, -14, 0, 3, 15, 3); box(0x36251A, 0, -16, -2, 2, 3, 5); })); }
				box(0x5B4030, 0, 10, 0, 11, 14, 9); box(0x6E4E3A, 0, 22, 0, 13, 6, 10); glow(s.act == Boss.WARN ? 0xFF4A3A : 0x9BFF5A, 0, 18, -4.8f, 4, 5, .6f); box(0x4F7A32, -5, 25, 0, 6, 4, 11); box(0x4F7A32, 5, 24, 0, 6, 4, 11);
				limb(0, 28, 0, s.pitch * .4f + idle, -s.head * .7f, 0, () -> { box(0x7A5A44, 0, 0, 0, 8, 9, 7); eyes(0xB8FF6A, 4.4f, -3.8f, 2, 1.8f); box(0x2A1B12, 0, 1.4f, -3.7f, 4, 1.4f, .6f); for (int i = -2; i <= 2; i++) { int q = i; limb(i * 2.4f, 8, 0, 0, 0, -i * 16, () -> { box(0x8A6A4A, 0, 0, 0, 1.6f, 8 - Math.abs(q) * 1.5f, 1.6f); box(0xD04A6A, 0, 8 - Math.abs(q) * 1.5f, 0, 2.6f, 2.6f, 2.6f); }); } });
				for (int i = -1; i <= 1; i += 2) { int k = i; limb(i * 8, 26, 0, -20 + swing * i - up * 120 + hit * 80, 0, i * 12, () -> { box(0x5B4030, 0, -13, 0, 4, 14, 4); for (int q = -1; q <= 1; q++) box(0x36251A, q * 2, -20, -1, 1.2f, 8, 1.2f); }); }
			}
			case TITAN -> { // mole de hormigón y ferralla con el corazón al rojo
				legs(s, 0x565B60, 0x3A3E42, 6, 18, 9); limb(0, 17, 0, idle * .5f + up * -12 + hit * 20, 0, 0, () -> {
					box(0x6B7076, 0, 0, 0, 20, 13, 13); box(0x7C8288, 0, 12, 0, 27, 17, 16); box(0x4A4E53, 0, 14, -8.3f, 13, 11, .8f); glow(s.life < .34f ? 0xFFD23A : 0xFF5A2A, 0, 16, -8.8f, 7, 7, .8f);
					for (int i = -1; i <= 1; i += 2) { box(0xB5562A, i * 9, 27, 3, 1.4f, 8, 1.4f); box(0xB5562A, i * 5, 27, 5, 1.4f, 11, 1.4f); box(0x5C6166, i * 14, 22, 0, 9, 9, 13); }
					limb(0, 29, -4, s.pitch * .4f, -s.head * .5f, 0, () -> { box(0x7C8288, 0, 0, 0, 11, 9, 10); box(0x4A4E53, 0, 6, -5.2f, 11.6f, 2, 1); eyes(0xFF5A2A, 4, -5.4f, 2.8f, 2); box(0x33373B, 0, 1, -5.2f, 7, 2, .6f); });
					for (int i = -1; i <= 1; i += 2) { int k = i; limb(i * 17, 25, 0, -12 + swing * i - up * 150, 0, i * 4, () -> { box(0x6B7076, 0, -14, 0, 8, 16, 9); box(0x565B60, 0, -28, 0, 11, 15, 12); box(0xB5562A, 0, -21, -6.4f, 11.6f, 1.4f, 1); }); } });
			}
		}
	}
	private void half(State s, int side, float swing) {
		legs(s, side > 0 ? 0x3C5A78 : 0x7A3C3C, 0x25221F, 2, 11, 3.6f); box(side > 0 ? 0xC9BE9E : 0x8C9A6E, 0, 11, 0, 7.5f, 12, 5.5f); box(0x7A1616, side * -3.6f, 12, 0, .8f, 9, 4);
		limb(0, 23, 0, s.pitch * .4f, -s.head * .7f, side * 7, () -> { box(0x9DB08A, 0, 0, 0, 7, 7.5f, 7); box(side > 0 ? 0x4A2E1A : 0xB8A040, 0, 6.6f, .4f, 7.6f, 2, 7.8f); eyes(0xFFB03A, 3.4f, -3.7f, 1.7f, 1.4f); box(0x2A1212, 0, 1.2f, -3.6f, 4, 1.2f, .6f); });
		limb(side * 5, 22, 0, -80 + swing * .4f, 0, side * -6, () -> { box(0x9DB08A, 0, -13, 0, 3.4f, 14, 3.4f); box(0xDDD6C4, 0, -15, 0, 2.6f, 3, 1); });
	}
}
