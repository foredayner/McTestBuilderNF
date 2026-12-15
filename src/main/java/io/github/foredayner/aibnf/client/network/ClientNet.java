package io.github.foredayner.aibnf.client.network;

import io.github.foredayner.aibnf.network.Net;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The client's side of the mod's packets (see {@link Net}). */
public final class ClientNet {

    /** What a client handler gets: the game. */
    public record ClientContext(Minecraft client) {
    }

    private ClientNet() {
    }

    @SuppressWarnings("unchecked")
    public static <T extends CustomPacketPayload> void registerGlobalReceiver(CustomPacketPayload.Type<T> type,
                                                                              BiConsumer<T, ClientContext> handler) {
        Net.CLIENT.put(type, payload -> handler.accept((T) payload, new ClientContext(Minecraft.getInstance())));
    }

    /** Whether the server has this mod's channel for this packet. */
    public static boolean canSend(CustomPacketPayload.Type<?> type) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(type);
    }

    public static void send(CustomPacketPayload payload) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null && connection.hasChannel(payload.type())) {
            connection.send(payload);
        }
    }
}
