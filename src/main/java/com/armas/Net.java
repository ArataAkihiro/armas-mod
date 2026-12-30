package com.armas;

import io.netty.buffer.ByteBuf;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class Net {
	public record Fire(float yaw, float pitch, boolean aiming) implements CustomPacketPayload {
		public static final Type<Fire> TYPE = new Type<>(Armas.id("fire"));
		public static final StreamCodec<ByteBuf, Fire> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Fire::yaw, ByteBufCodecs.FLOAT, Fire::pitch, ByteBufCodecs.BOOL, Fire::aiming, Fire::new);
		@Override public Type<Fire> type() { return TYPE; }
	}

	public record Reload() implements CustomPacketPayload {
		public static final Type<Reload> TYPE = new Type<>(Armas.id("reload"));
		public static final StreamCodec<ByteBuf, Reload> CODEC = StreamCodec.unit(new Reload());
		@Override public Type<Reload> type() { return TYPE; }
	}

	/** kind: 0 impacto, 1 cabeza, 2 baja */
	public record Hit(int kind) implements CustomPacketPayload {
		public static final Type<Hit> TYPE = new Type<>(Armas.id("hit"));
		public static final StreamCodec<ByteBuf, Hit> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Hit::kind, Hit::new);
		@Override public Type<Hit> type() { return TYPE; }
	}

	public record Board(String title, List<String> lines) implements CustomPacketPayload {
		public static final Type<Board> TYPE = new Type<>(Armas.id("board"));
		public static final StreamCodec<ByteBuf, Board> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Board::title, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Board::lines, Board::new);
		@Override public Type<Board> type() { return TYPE; }
	}

	/** Pone (o quita, si id está vacío) un accesorio en el arma de esa casilla del inventario. */
	public record Attach(int gunSlot, int slot, String id) implements CustomPacketPayload {
		public static final Type<Attach> TYPE = new Type<>(Armas.id("attach"));
		public static final StreamCodec<ByteBuf, Attach> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Attach::gunSlot, ByteBufCodecs.VAR_INT, Attach::slot, ByteBufCodecs.STRING_UTF8, Attach::id, Attach::new);
		@Override public Type<Attach> type() { return TYPE; }
	}

	/** Armas elegidas para aparecer; vacío = al azar. */
	public record Loadout(String main, String side) implements CustomPacketPayload {
		public static final Type<Loadout> TYPE = new Type<>(Armas.id("loadout"));
		public static final StreamCodec<ByteBuf, Loadout> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Loadout::main, ByteBufCodecs.STRING_UTF8, Loadout::side, Loadout::new);
		@Override public Type<Loadout> type() { return TYPE; }
	}

	/** El anfitrión cambia de modo. */
	public record Mode(String id) implements CustomPacketPayload {
		public static final Type<Mode> TYPE = new Type<>(Armas.id("mode"));
		public static final StreamCodec<ByteBuf, Mode> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Mode::id, Mode::new);
		@Override public Type<Mode> type() { return TYPE; }
	}

	/** Una baja, para el aviso de arriba a la derecha. gun vacío si no fue con un arma. */
	public record Kill(String killer, String victim, String gun, boolean head) implements CustomPacketPayload {
		public static final Type<Kill> TYPE = new Type<>(Armas.id("kill"));
		public static final StreamCodec<ByteBuf, Kill> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Kill::killer, ByteBufCodecs.STRING_UTF8, Kill::victim, ByteBufCodecs.STRING_UTF8, Kill::gun, ByteBufCodecs.BOOL, Kill::head, Kill::new);
		@Override public Type<Kill> type() { return TYPE; }
	}

	/** De dónde viene el daño recibido. */
	public record Hurt(double x, double z) implements CustomPacketPayload {
		public static final Type<Hurt> TYPE = new Type<>(Armas.id("hurt"));
		public static final StreamCodec<ByteBuf, Hurt> CODEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, Hurt::x, ByteBufCodecs.DOUBLE, Hurt::z, Hurt::new);
		@Override public Type<Hurt> type() { return TYPE; }
	}

	/** Coger un objeto del suelo a mano. */
	public record Take(int id) implements CustomPacketPayload {
		public static final Type<Take> TYPE = new Type<>(Armas.id("take"));
		public static final StreamCodec<ByteBuf, Take> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Take::id, Take::new);
		@Override public Type<Take> type() { return TYPE; }
	}

	/** Marca en el mapa; si ya hay una muy cerca, la quita. */
	public record Ping(float x, float z) implements CustomPacketPayload {
		public static final Type<Ping> TYPE = new Type<>(Armas.id("ping"));
		public static final StreamCodec<ByteBuf, Ping> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Ping::x, ByteBufCodecs.FLOAT, Ping::z, Ping::new);
		@Override public Type<Ping> type() { return TYPE; }
	}

	/** Plano del mapa, visto desde arriba. */
	public record MapImage(String name, int x, int z, int w, int h, byte[] pixels) implements CustomPacketPayload {
		public static final Type<MapImage> TYPE = new Type<>(Armas.id("mapimage"));
		public static final StreamCodec<ByteBuf, MapImage> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, MapImage::name, ByteBufCodecs.VAR_INT, MapImage::x, ByteBufCodecs.VAR_INT, MapImage::z, ByteBufCodecs.VAR_INT, MapImage::w, ByteBufCodecs.VAR_INT, MapImage::h, ByteBufCodecs.byteArray(400000), MapImage::pixels, MapImage::new);
		@Override public Type<MapImage> type() { return TYPE; }
	}

	public static final int MATE = 0, ENEMY = 1, SHOP = 2, DOOR = 3, DROP = 4, PLACE = 5, PING = 6, ZONE = 7;
	/** Punto del mapa. En ZONE, label es el lado de la próxima zona. */
	public record Mark(int kind, float x, float z, String label) { static final StreamCodec<ByteBuf, Mark> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Mark::kind, ByteBufCodecs.FLOAT, Mark::x, ByteBufCodecs.FLOAT, Mark::z, ByteBufCodecs.STRING_UTF8, Mark::label, Mark::new); }
	public record Marks(List<Mark> list) implements CustomPacketPayload {
		public static final Type<Marks> TYPE = new Type<>(Armas.id("marks"));
		public static final StreamCodec<ByteBuf, Marks> CODEC = StreamCodec.composite(Mark.CODEC.apply(ByteBufCodecs.list(200)), Marks::list, Marks::new);
		@Override public Type<Marks> type() { return TYPE; }
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Take.TYPE, Take.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Ping.TYPE, Ping.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(MapImage.TYPE, MapImage.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Marks.TYPE, Marks.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Kill.TYPE, Kill.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Hurt.TYPE, Hurt.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Mode.TYPE, Mode.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Attach.TYPE, Attach.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Loadout.TYPE, Loadout.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Fire.TYPE, Fire.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Reload.TYPE, Reload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Hit.TYPE, Hit.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Board.TYPE, Board.CODEC);
	}
}
