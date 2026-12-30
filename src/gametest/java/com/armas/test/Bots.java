package com.armas.test;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

/** Jugadores de mentira dentro del servidor, para probar lo que necesita a más de uno. */
final class Bots {
	private static final class Silent extends Connection {
		Silent() { super(PacketFlow.SERVERBOUND); }
		@Override public void send(Packet<?> p) {}
		@Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener l) {}
		@Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener l, boolean flush) {}
		@Override public void flushChannel() {}
		@Override public void tick() {}
		@Override public boolean isConnected() { return true; }
		@Override public boolean isMemoryConnection() { return true; }
		@Override public void setReadOnly() {}
		@Override public void handleDisconnection() {}
		@Override public java.net.SocketAddress getRemoteAddress() { return new java.net.InetSocketAddress("127.0.0.1", 1); }
		@Override public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> i, T l) {}
		@Override public void setupOutboundProtocol(ProtocolInfo<?> i) {}
	}
	static ServerPlayer join(MinecraftServer s, String name) {
		GameProfile who = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name);
		ServerPlayer p = new ServerPlayer(s, s.overworld(), who, ClientInformation.createDefault());
		s.getPlayerList().placeNewPlayer(new Silent(), p, CommonListenerCookie.createInitial(who, false));
		loaded(p);
		return p;
	}
	/** Un cliente de verdad avisa de que ya ve el mundo; sin eso, nada le hace daño. */
	static void loaded(ServerPlayer p) {
		p.hasChangedDimension();
		try { var f = net.minecraft.server.network.ServerGamePacketListenerImpl.class.getDeclaredMethod("markClientLoaded"); f.setAccessible(true); f.invoke(p.connection); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
	}
}
