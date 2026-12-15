package io.github.foredayner.aibnf.network;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The mod's packets on NeoForge. Every packet type is listed once (both sides need the list);
 * the server's handlers are registered here, the client's by client code into {@link #CLIENT}
 * (so a dedicated server never loads client classes).
 */
public final class Net {

    /** What a server handler gets: the server and the player who sent the packet. */
    public record ServerContext(MinecraftServer server, ServerPlayer player) {
    }

    private record Entry<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type,
                                                        StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
                                                        boolean toClient) {
    }

    private static final List<Entry<?>> TYPES = new ArrayList<>();
    private static final Map<CustomPacketPayload.Type<?>, BiConsumer<CustomPacketPayload, ServerContext>> SERVER = new ConcurrentHashMap<>();
    /** Client handlers by type; filled by client code. Run on the client's main thread. */
    public static final Map<CustomPacketPayload.Type<?>, java.util.function.Consumer<CustomPacketPayload>> CLIENT = new ConcurrentHashMap<>();

    private Net() {
    }

    public static <T extends CustomPacketPayload> void toClient(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        TYPES.add(new Entry<>(type, codec, true));
    }

    public static <T extends CustomPacketPayload> void toServer(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        TYPES.add(new Entry<>(type, codec, false));
    }

    @SuppressWarnings("unchecked")
    public static <T extends CustomPacketPayload> void onServer(CustomPacketPayload.Type<T> type, BiConsumer<T, ServerContext> handler) {
        SERVER.put(type, (BiConsumer<CustomPacketPayload, ServerContext>) (BiConsumer<?, ?>) handler);
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(Net::onRegister);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void onRegister(RegisterPayloadHandlersEvent event) {
        // Optional: a vanilla client or server can still connect; nothing is sent to it.
        PayloadRegistrar registrar = event.registrar("1").optional();
        for (Entry entry : TYPES) {
            if (entry.toClient()) {
                registrar.playToClient(entry.type(), entry.codec(), (payload, ctx) -> {
                    var handler = CLIENT.get(entry.type());
                    if (handler != null) {
                        handler.accept((CustomPacketPayload) payload);
                    }
                });
            } else {
                registrar.playToServer(entry.type(), entry.codec(), (payload, ctx) -> {
                    var handler = SERVER.get(entry.type());
                    if (handler != null && ctx.player() instanceof ServerPlayer player) {
                        handler.accept((CustomPacketPayload) payload, new ServerContext(player.getServer(), player));
                    }
                });
            }
        }
    }

    /** Whether this player's game has this mod's channel (fake and test players without a connection do not). */
    public static boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return player != null && player.connection != null && player.connection.hasChannel(type);
    }

    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (canSend(player, payload.type())) {
            player.connection.send(payload);
        }
    }

    /** Players within a distance of a point in a world. */
    public static Collection<ServerPlayer> around(ServerLevel world, Vec3 pos, double radius) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : world.players()) {
            if (p.distanceToSqr(pos) <= radius * radius) {
                out.add(p);
            }
        }
        return out;
    }

    /** Players whose game is showing this entity. */
    public static Collection<ServerPlayer> tracking(Entity entity) {
        List<ServerPlayer> out = new ArrayList<>();
        if (entity.level() instanceof ServerLevel world) {
            ChunkPos chunk = entity.chunkPosition();
            out.addAll(world.getChunkSource().chunkMap.getPlayers(chunk, false));
        }
        return out;
    }
}
