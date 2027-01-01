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

	/** Inclinarse: -1, 0 o 1. */
	public record Lean(int dir) implements CustomPacketPayload {
		public static final Type<Lean> TYPE = new Type<>(Armas.id("lean"));
		public static final StreamCodec<ByteBuf, Lean> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Lean::dir, Lean::new);
		@Override public Type<Lean> type() { return TYPE; }
	}
	public record LeanOf(java.util.UUID who, int dir) implements CustomPacketPayload {
		public static final Type<LeanOf> TYPE = new Type<>(Armas.id("lean_of"));
		public static final StreamCodec<ByteBuf, LeanOf> CODEC = StreamCodec.composite(net.minecraft.core.UUIDUtil.STREAM_CODEC, LeanOf::who, ByteBufCodecs.VAR_INT, LeanOf::dir, LeanOf::new);
		@Override public Type<LeanOf> type() { return TYPE; }
	}
	/** Subir a ese vehículo, o bajar del que se lleva. */
	public record Ride(int id) implements CustomPacketPayload {
		public static final Type<Ride> TYPE = new Type<>(Armas.id("ride"));
		public static final StreamCodec<ByteBuf, Ride> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Ride::id, Ride::new);
		@Override public Type<Ride> type() { return TYPE; }
	}
	/** Prop hunt: 0 fijarse, 1 convertirse en lo que miras, 2 silbar, 3 señuelo. */
	public record Prop(int action) implements CustomPacketPayload {
		public static final Type<Prop> TYPE = new Type<>(Armas.id("prop"));
		public static final StreamCodec<ByteBuf, Prop> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Prop::action, Prop::new);
		@Override public Type<Prop> type() { return TYPE; }
	}
	/** Quién va disfrazado y de qué bloque. */
	public record Disguise(java.util.UUID who, int state) { static final StreamCodec<ByteBuf, Disguise> CODEC = StreamCodec.composite(net.minecraft.core.UUIDUtil.STREAM_CODEC, Disguise::who, ByteBufCodecs.VAR_INT, Disguise::state, Disguise::new); }
	/** Barra del jefe; sin nombre, se quita. */
	public record Boss(String name, float left) implements CustomPacketPayload {
		public static final Type<Boss> TYPE = new Type<>(Armas.id("boss"));
		public static final StreamCodec<ByteBuf, Boss> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Boss::name, ByteBufCodecs.FLOAT, Boss::left, Boss::new);
		@Override public Type<Boss> type() { return TYPE; }
	}
	public record Disguises(List<Disguise> list) implements CustomPacketPayload {
		public static final Type<Disguises> TYPE = new Type<>(Armas.id("disguises"));
		public static final StreamCodec<ByteBuf, Disguises> CODEC = StreamCodec.composite(Disguise.CODEC.apply(ByteBufCodecs.list(200)), Disguises::list, Disguises::new);
		@Override public Type<Disguises> type() { return TYPE; }
	}

	/** RIDE: vehículo cercano. ROUTE: ruta del avión, con el final en label como "x,z". */
	public static final int RIDE = 8, ROUTE = 9, CLUE = 10;
	public static final int MATE = 0, ENEMY = 1, SHOP = 2, DOOR = 3, DROP = 4, PLACE = 5, PING = 6, ZONE = 7;
	/** Punto del mapa. En ZONE, label es el lado de la próxima zona. */
	public record Mark(int kind, float x, float z, String label) { static final StreamCodec<ByteBuf, Mark> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Mark::kind, ByteBufCodecs.FLOAT, Mark::x, ByteBufCodecs.FLOAT, Mark::z, ByteBufCodecs.STRING_UTF8, Mark::label, Mark::new); }
	public record Marks(List<Mark> list) implements CustomPacketPayload {
		public static final Type<Marks> TYPE = new Type<>(Armas.id("marks"));
		public static final StreamCodec<ByteBuf, Marks> CODEC = StreamCodec.composite(Mark.CODEC.apply(ByteBufCodecs.list(200)), Marks::list, Marks::new);
		@Override public Type<Marks> type() { return TYPE; }
	}

	/** Acción rápida: lanzar una granada o dar un golpe. */
	public record Hand(boolean grenade) implements CustomPacketPayload {
		public static final Type<Hand> TYPE = new Type<>(Armas.id("hand"));
		public static final StreamCodec<ByteBuf, Hand> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Hand::grenade, Hand::new);
		@Override public Type<Hand> type() { return TYPE; }
	}

	/** Disparo para dibujar su estela: velocidad de cada bala. every: se pinta una de cada tantas. */
	public record Trace(int shooter, boolean silenced, int every, List<org.joml.Vector3fc> shots) implements CustomPacketPayload {
		public static final Type<Trace> TYPE = new Type<>(Armas.id("trace"));
		public static final StreamCodec<ByteBuf, Trace> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Trace::shooter, ByteBufCodecs.BOOL, Trace::silenced, ByteBufCodecs.VAR_INT, Trace::every, ByteBufCodecs.VECTOR3F.apply(ByteBufCodecs.list(16)), Trace::shots, Trace::new);
		@Override public Type<Trace> type() { return TYPE; }
	}

	/** Tumbarse o deslizarse. */
	public record Down(boolean on) implements CustomPacketPayload {
		public static final Type<Down> TYPE = new Type<>(Armas.id("down"));
		public static final StreamCodec<ByteBuf, Down> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Down::on, Down::new);
		@Override public Type<Down> type() { return TYPE; }
	}
	/** Voto para la siguiente partida: 0, 1 o 2. */
	public record Vote(int choice) implements CustomPacketPayload {
		public static final Type<Vote> TYPE = new Type<>(Armas.id("vote"));
		public static final StreamCodec<ByteBuf, Vote> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Vote::choice, Vote::new);
		@Override public Type<Vote> type() { return TYPE; }
	}
	/** Estado de la votación; sin opciones, se cierra. */
	public record VoteState(List<String> options, List<Integer> counts, int mine, int seconds) implements CustomPacketPayload {
		public static final Type<VoteState> TYPE = new Type<>(Armas.id("vote_state"));
		public static final StreamCodec<ByteBuf, VoteState> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(3)), VoteState::options, ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(3)), VoteState::counts, ByteBufCodecs.VAR_INT, VoteState::mine, ByteBufCodecs.VAR_INT, VoteState::seconds, VoteState::new);
		@Override public Type<VoteState> type() { return TYPE; }
	}

	/** Destello de una aturdidora, en ticks. */
	public record Flash(int ticks) implements CustomPacketPayload {
		public static final Type<Flash> TYPE = new Type<>(Armas.id("flash"));
		public static final StreamCodec<ByteBuf, Flash> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Flash::ticks, Flash::new);
		@Override public Type<Flash> type() { return TYPE; }
	}

	/** Resumen al acabar la partida. */
	public record Row(String name, int kills, int deaths, int damage, int accuracy, int heads) { static final StreamCodec<ByteBuf, Row> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Row::name, ByteBufCodecs.VAR_INT, Row::kills, ByteBufCodecs.VAR_INT, Row::deaths, ByteBufCodecs.VAR_INT, Row::damage, ByteBufCodecs.VAR_INT, Row::accuracy, ByteBufCodecs.VAR_INT, Row::heads, Row::new); }
	public record Summary(String title, List<Row> rows) implements CustomPacketPayload {
		public static final Type<Summary> TYPE = new Type<>(Armas.id("summary"));
		public static final StreamCodec<ByteBuf, Summary> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Summary::title, Row.CODEC.apply(ByteBufCodecs.list(40)), Summary::rows, Summary::new);
		@Override public Type<Summary> type() { return TYPE; }
	}

	/** Un punto del mundo que se ve en pantalla. side: -1 de nadie, 0 rojo, 1 azul. */
	public static final int PIN_PLACE = 0, PIN_ENEMY = 1, PIN_ITEM = 2, PIN_ZONE = 3, PIN_FLAG = 4, PIN_BOMB = 5, PIN_HELP = 6;
	public record Pin(int kind, int side, float x, float y, float z, float progress, String label) { static final StreamCodec<ByteBuf, Pin> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pin::kind, ByteBufCodecs.VAR_INT, Pin::side, ByteBufCodecs.FLOAT, Pin::x, ByteBufCodecs.FLOAT, Pin::y, ByteBufCodecs.FLOAT, Pin::z, ByteBufCodecs.FLOAT, Pin::progress, ByteBufCodecs.STRING_UTF8, Pin::label, Pin::new); }
	public record Pins(List<Pin> list) implements CustomPacketPayload {
		public static final Type<Pins> TYPE = new Type<>(Armas.id("pins"));
		public static final StreamCodec<ByteBuf, Pins> CODEC = StreamCodec.composite(Pin.CODEC.apply(ByteBufCodecs.list(60)), Pins::list, Pins::new);
		@Override public Type<Pins> type() { return TYPE; }
	}
	/** Marcador de arriba. seconds -1, sin reloj; text vacío, se quita. */
	public record Status(int red, int blue, int seconds, int mine, String text) implements CustomPacketPayload {
		public static final Type<Status> TYPE = new Type<>(Armas.id("status"));
		public static final StreamCodec<ByteBuf, Status> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Status::red, ByteBufCodecs.VAR_INT, Status::blue, ByteBufCodecs.VAR_INT, Status::seconds, ByteBufCodecs.VAR_INT, Status::mine, ByteBufCodecs.STRING_UTF8, Status::text, Status::new);
		@Override public Type<Status> type() { return TYPE; }
	}
	/** Mantener o soltar la tecla de acción: colocar y desactivar la bomba. */
	public record Act(boolean on) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(Armas.id("act"));
		public static final StreamCodec<ByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Act::on, Act::new);
		@Override public Type<Act> type() { return TYPE; }
	}
	/** Señalar lo que se está mirando. */
	public record Point() implements CustomPacketPayload {
		public static final Type<Point> TYPE = new Type<>(Armas.id("point"));
		public static final StreamCodec<ByteBuf, Point> CODEC = StreamCodec.unit(new Point());
		@Override public Type<Point> type() { return TYPE; }
	}
	/** Empieza o acaba la repetición de la última baja. */
	public record Final(boolean on, String killer, String victim, String gun) implements CustomPacketPayload {
		public static final Type<Final> TYPE = new Type<>(Armas.id("final"));
		public static final StreamCodec<ByteBuf, Final> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Final::on, ByteBufCodecs.STRING_UTF8, Final::killer, ByteBufCodecs.STRING_UTF8, Final::victim, ByteBufCodecs.STRING_UTF8, Final::gun, Final::new);
		@Override public Type<Final> type() { return TYPE; }
	}
	/** Bala contra el mapa. mat: 0 piedra, 1 metal, 2 madera, 3 cristal, 4 tierra o nieve. */
	public record Impact(float x, float y, float z, int face, int mat) implements CustomPacketPayload {
		public static final Type<Impact> TYPE = new Type<>(Armas.id("impact"));
		public static final StreamCodec<ByteBuf, Impact> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Impact::x, ByteBufCodecs.FLOAT, Impact::y, ByteBufCodecs.FLOAT, Impact::z, ByteBufCodecs.VAR_INT, Impact::face, ByteBufCodecs.VAR_INT, Impact::mat, Impact::new);
		@Override public Type<Impact> type() { return TYPE; }
	}

	/** El tiempo que hace: ver Scene. */
	public record Sky(int kind) implements CustomPacketPayload {
		public static final Type<Sky> TYPE = new Type<>(Armas.id("sky"));
		public static final StreamCodec<ByteBuf, Sky> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Sky::kind, Sky::new);
		@Override public Type<Sky> type() { return TYPE; }
	}
	/** Encender o apagar la linterna. */
	public record Lamp(boolean on) implements CustomPacketPayload {
		public static final Type<Lamp> TYPE = new Type<>(Armas.id("lamp"));
		public static final StreamCodec<ByteBuf, Lamp> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Lamp::on, Lamp::new);
		@Override public Type<Lamp> type() { return TYPE; }
	}
	/** Quién la lleva encendida. */
	public record Lamps(List<Integer> ids) implements CustomPacketPayload {
		public static final Type<Lamps> TYPE = new Type<>(Armas.id("lamps"));
		public static final StreamCodec<ByteBuf, Lamps> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(64)), Lamps::ids, Lamps::new);
		@Override public Type<Lamps> type() { return TYPE; }
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Sky.TYPE, Sky.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Lamp.TYPE, Lamp.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Lamps.TYPE, Lamps.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Pins.TYPE, Pins.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Status.TYPE, Status.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Final.TYPE, Final.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Impact.TYPE, Impact.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Point.TYPE, Point.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Lean.TYPE, Lean.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LeanOf.TYPE, LeanOf.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Ride.TYPE, Ride.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Prop.TYPE, Prop.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Disguises.TYPE, Disguises.CODEC); PayloadTypeRegistry.clientboundPlay().register(Boss.TYPE, Boss.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Hand.TYPE, Hand.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Down.TYPE, Down.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Vote.TYPE, Vote.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(VoteState.TYPE, VoteState.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Trace.TYPE, Trace.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Flash.TYPE, Flash.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Summary.TYPE, Summary.CODEC);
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
