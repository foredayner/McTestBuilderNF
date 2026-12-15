package io.github.foredayner.aibnf.network;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import io.github.foredayner.aibnf.ai.approval.BuildApproval;
import io.github.foredayner.aibnf.ai.build.BuildRecord;
import io.github.foredayner.aibnf.ai.build.RebuildService;
import io.github.foredayner.aibnf.ai.build.UndoService;
import io.github.foredayner.aibnf.ai.build.ObjectService;
import io.github.foredayner.aibnf.config.AiBuilderConfig;
import io.github.foredayner.aibnf.config.AiProvider;
import io.github.foredayner.aibnf.config.ForbiddenBlockRegistry;

public final class AiNetworking {

    private static boolean payloadsRegistered = false;

    private AiNetworking() {
    }

    /** Lists the packets and registers the server's handlers (both sides run this). */
    public static void register(net.neoforged.bus.api.IEventBus modBus) {
        registerPayloads();
        registerServerReceivers();
        Net.register(modBus);
    }

    public static void registerPayloads() {
        if (payloadsRegistered) {
            return;
        }
        payloadsRegistered = true;

        io.github.foredayner.aibnf.network.Net.toClient(AiNetworkPayloads.AiLogS2CPayload.ID, AiNetworkPayloads.AiLogS2CPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toClient(AiNetworkPayloads.DamageNumberS2CPayload.ID, AiNetworkPayloads.DamageNumberS2CPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toClient(AiNetworkPayloads.ApprovalPendingS2CPayload.ID, AiNetworkPayloads.ApprovalPendingS2CPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toClient(AiNetworkPayloads.ApprovalClearS2CPayload.ID, AiNetworkPayloads.ApprovalClearS2CPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.ApprovalAcceptC2SPayload.ID, AiNetworkPayloads.ApprovalAcceptC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.ApprovalDenyC2SPayload.ID, AiNetworkPayloads.ApprovalDenyC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.AiSettingsSyncC2SPayload.ID, AiNetworkPayloads.AiSettingsSyncC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toClient(AiNetworkPayloads.BuildCompleteS2CPayload.ID, AiNetworkPayloads.BuildCompleteS2CPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toClient(AiNetworkPayloads.ServerAiInfoS2CPayload.ID, AiNetworkPayloads.ServerAiInfoS2CPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.RebuildPartC2SPayload.ID, AiNetworkPayloads.RebuildPartC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.UndoC2SPayload.ID, AiNetworkPayloads.UndoC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.AttackSwingC2SPayload.ID, AiNetworkPayloads.AttackSwingC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toClient(AiNetworkPayloads.SparkS2CPayload.ID, AiNetworkPayloads.SparkS2CPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.BreakObjectC2SPayload.ID, AiNetworkPayloads.BreakObjectC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.RemoveObjectC2SPayload.ID, AiNetworkPayloads.RemoveObjectC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.NearbyRequestC2SPayload.ID, AiNetworkPayloads.NearbyRequestC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toClient(AiNetworkPayloads.NearbyObjectsS2CPayload.ID, AiNetworkPayloads.NearbyObjectsS2CPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toClient(AiNetworkPayloads.HistoryS2CPayload.ID, AiNetworkPayloads.HistoryS2CPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.HistoryDeleteC2SPayload.ID, AiNetworkPayloads.HistoryDeleteC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.OrderC2SPayload.ID, AiNetworkPayloads.OrderC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.HistoryDeleteAllC2SPayload.ID,
            AiNetworkPayloads.HistoryDeleteAllC2SPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toClient(AiNetworkPayloads.JournalS2CPayload.ID, AiNetworkPayloads.JournalS2CPayload.CODEC);
        io.github.foredayner.aibnf.network.Net.toServer(AiNetworkPayloads.PropGiveC2SPayload.ID, AiNetworkPayloads.PropGiveC2SPayload.CODEC);
    }

    public static void registerServerReceivers() {
        // Everyone learns what the server's AI is when they join (for the web search button and the settings tab).
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) -> {
                if (event.getEntity() instanceof ServerPlayer player) {
                    sendServerInfo(player);
                    // Everyone's designs and the shared 작업 일지.
                    sendHistoryTo(player);
                    io.github.foredayner.aibnf.ai.WorkJournal.sendAllTo(player);
                }
            });

        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.HistoryDeleteC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                if (allowed(context.player()) && io.github.foredayner.aibnf.ai.build.SharedHistory.delete(context.server(), payload.id())) {
                    byte[] id = payload.id().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    for (ServerPlayer p : context.server().getPlayerList().getPlayers()) {
                        if (io.github.foredayner.aibnf.network.Net.canSend(p, AiNetworkPayloads.HistoryS2CPayload.ID)) {
                            io.github.foredayner.aibnf.network.Net.send(p, new AiNetworkPayloads.HistoryS2CPayload(AiNetworkPayloads.HistoryS2CPayload.REMOVE, id));
                        }
                    }
                }
            });
        });

        // 소품 프리셋: a furniture preset from the library as an item.
        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.PropGiveC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                io.github.foredayner.aibnf.ai.build.PropLibrary.Def def = io.github.foredayner.aibnf.ai.build.PropLibrary.get(payload.id());
                if (def != null && allowed(context.player())) {
                    context.player().getInventory().placeItemBackInInventory(io.github.foredayner.aibnf.ai.build.ObjectItems.propStack(def));
                    sendLog(context.player(), "[프리셋] \"" + def.name() + "\"을(를) 받았어요.");
                }
            });
        });

        // 전체 삭제: every kept design of one kind (one 보관함 tab), for everyone.
        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.HistoryDeleteAllC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                if (allowed(context.player())) {
                    for (String id : io.github.foredayner.aibnf.ai.build.SharedHistory.deleteAll(context.server(), payload.kind())) {
                        byte[] bytes = id.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                        for (ServerPlayer p : context.server().getPlayerList().getPlayers()) {
                            if (io.github.foredayner.aibnf.network.Net.canSend(p, AiNetworkPayloads.HistoryS2CPayload.ID)) {
                                io.github.foredayner.aibnf.network.Net.send(p, new AiNetworkPayloads.HistoryS2CPayload(AiNetworkPayloads.HistoryS2CPayload.REMOVE, bytes));
                            }
                        }
                    }
                }
            });
        });

        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.ApprovalAcceptC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                if (allowed(context.player())) {
                    BuildApproval.approveFor(context.player());
                }
            });
        });

        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.ApprovalDenyC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                if (allowed(context.player())) {
                    BuildApproval.denyFor(context.player());
                }
            });
        });

        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.AiSettingsSyncC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                // The server's AI settings (and API key) are changed only by the server's owner: a
                // friend's own (default) settings must never replace them.
                ServerPlayer player = context.player();
                if (!canEditSettings(player)) {
                    player.displayClientMessage(Component.literal(SETTINGS_OWNER_ONLY), true);
                    sendServerInfo(player);
                    return;
                }
                applySettings(payload);
                for (ServerPlayer p : context.server().getPlayerList().getPlayers()) {
                    sendServerInfo(p);
                }
            });
        });

        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.RemoveObjectC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                if (!allowed(context.player())) {
                    return;
                }
                if (payload.tag().isEmpty()) {
                    ObjectService.removeByEntity(context.player(), payload.entityId());
                } else {
                    ObjectService.removeByTag(context.player(), payload.tag());
                }
            });
        });

        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.NearbyRequestC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                if (allowed(context.player())) {
                    ObjectService.sendNearby(context.player());
                }
            });
        });

        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.BreakObjectC2SPayload.ID, (payload, context) ->
            context.server().execute(() -> io.github.foredayner.aibnf.ai.build.ObjectItems.breakObject(context.player(), payload.entityId())));
        // Using what was made is open to everyone: swinging an AI weapon plays its effect.
        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.AttackSwingC2SPayload.ID, (payload, context) ->
            context.server().execute(() -> io.github.foredayner.aibnf.ai.build.GearEffects.onSwing(context.player())));
        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.UndoC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                if (allowed(context.player())) {
                    UndoService.undo(context.player());
                }
            });
        });

        // An order from the order screen: the same check as /aibuild (operators only), then the same request.
        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.OrderC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                if (!allowed(context.player())) {
                    return;
                }
                io.github.foredayner.aibnf.ai.AiOrder order = io.github.foredayner.aibnf.ai.AiOrder.fromGzip(payload.data());
                if (order == null || order.prompt.isBlank()) {
                    sendLog(context.player(), "[AI] Error: 주문을 읽지 못했어요.");
                    return;
                }
                io.github.foredayner.aibnf.ai.AiController.requestOrder(context.player(), order);
            });
        });
        io.github.foredayner.aibnf.network.Net.onServer(AiNetworkPayloads.RebuildPartC2SPayload.ID, (payload, context) -> {
            context.server().execute(() -> {
                if (allowed(context.player())) {
                    RebuildService.receivePart(context.player(), payload.id(), payload.index(), payload.total(),
                        payload.mode(), payload.scalePercent(), payload.data());
                }
            });
        });
    }

    /** Permission level that may use the AI 공방 (requests, settings, 손에 받기, undo, removal). */
    public static final int OP_LEVEL = 2;
    public static final String OP_ONLY = "관리자(OP)만 사용할 수 있어요.";

    /**
     * Everything that talks to the AI or changes the server's settings is for operators only.
     * Using what was made (placing object items, wearing gear, mining objects) stays open to all.
     */
    public static boolean allowed(ServerPlayer player) {
        if (player != null && player.hasPermissions(OP_LEVEL)) {
            return true;
        }
        if (player != null) {
            player.displayClientMessage(Component.literal(OP_ONLY), true);
        }
        return false;
    }

    public static final String SETTINGS_OWNER_ONLY = "AI 설정은 서버 주인만 바꿀 수 있어요.";

    /**
     * Whether a player may change the server's AI settings: the player who opened the world (single
     * player or LAN), or on a dedicated server an operator of the highest level (4).
     */
    public static boolean canEditSettings(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        var server = player.getServer();
        if (!server.isDedicatedServer()) {
            return server.isSingleplayerOwner(player.getGameProfile());
        }
        return player.hasPermissions(4);
    }

    /** Tell a player what the server's AI is (never the key) and whether they may change it. */
    public static void sendServerInfo(ServerPlayer player) {
        if (player == null || !io.github.foredayner.aibnf.network.Net.canSend(player, AiNetworkPayloads.ServerAiInfoS2CPayload.ID)) {
            return;
        }
        AiBuilderConfig c = AiBuilderConfig.get();
        io.github.foredayner.aibnf.network.Net.send(player, new AiNetworkPayloads.ServerAiInfoS2CPayload(c.provider.name(), c.modelName, c.apiUrl,
            c.openAiWebSearchEnabled, canEditSettings(player)));
    }

    private static void applySettings(AiNetworkPayloads.AiSettingsSyncC2SPayload payload) {
        AiProvider provider;
        try {
            provider = AiProvider.valueOf(payload.provider());
        } catch (IllegalArgumentException exception) {
            provider = AiProvider.OLLAMA;
        }

        // An empty key keeps the one the server has (a settings screen that does not know the key
        // must not wipe it).
        String key = payload.apiKey() == null || payload.apiKey().isBlank() ? AiBuilderConfig.get().apiKey : payload.apiKey();
        AiBuilderConfig.get().applyFrom(
            provider,
            payload.modelName(),
            payload.apiUrl(),
            key,
            payload.ticksPerBlock(),
            payload.forbiddenBlocksPath(),
            ForbiddenBlockRegistry.decodeFromNetwork(payload.forbiddenBlocksData()),
            payload.isDebugLogEnabled(),
            payload.isOpenAiWebSearchEnabled()
        );
        AiBuilderConfig.get().autoRetries = payload.autoRetries();
        AiBuilderConfig.get().keepAliveMinutes = payload.keepAliveMinutes();
        AiBuilderConfig.save();
    }

    public static void sendLog(ServerPlayer player, String message) {
        sendLog(player, message, false);
    }

    public static void sendDebugLog(ServerPlayer player, String message) {
        sendLog(player, message, true);
    }

    public static void sendLog(ServerPlayer player, String message, boolean debugOnly) {
        if (debugOnly && !AiBuilderConfig.get().debugLogEnabled) {
            return;
        }
        io.github.foredayner.aibnf.ai.WorkJournal.log(player, message);

        runOnServerThread(player, () -> {
            if (player.connection != null) {
                io.github.foredayner.aibnf.network.Net.send(player, new AiNetworkPayloads.AiLogS2CPayload(message));
            }
        });
    }

    public static void sendApprovalPending(ServerPlayer player, String description) {
        runOnServerThread(player, () -> {
            if (player.connection != null) {
                io.github.foredayner.aibnf.network.Net.send(player, new AiNetworkPayloads.ApprovalPendingS2CPayload(description));
            }
        });
    }

    /**
     * A finished design: kept with the world, sent to the player who asked for it (their own
     * 보관함 and its "added" note) and to everyone else (the shared 보관함).
     */
    public static void sendBuildComplete(ServerPlayer player, BuildRecord record) {
        runOnServerThread(player, () -> {
            if (record.owner == null || record.owner.isEmpty()) {
                record.owner = player.getName().getString();
            }
            io.github.foredayner.aibnf.ai.build.SharedHistory.save(player.getServer(), record);
            byte[] data = record.toGzip();
            if (player.connection != null) {
                io.github.foredayner.aibnf.network.Net.send(player, new AiNetworkPayloads.BuildCompleteS2CPayload(data));
            }
            for (ServerPlayer p : player.getServer().getPlayerList().getPlayers()) {
                if (p != player && io.github.foredayner.aibnf.network.Net.canSend(p, AiNetworkPayloads.HistoryS2CPayload.ID)) {
                    io.github.foredayner.aibnf.network.Net.send(p, new AiNetworkPayloads.HistoryS2CPayload(AiNetworkPayloads.HistoryS2CPayload.ADD, data));
                }
            }
        });
    }

    /** Joining: the kept designs, newest first. */
    public static void sendHistoryTo(ServerPlayer player) {
        if (player == null || !io.github.foredayner.aibnf.network.Net.canSend(player, AiNetworkPayloads.HistoryS2CPayload.ID)) {
            return;
        }
        for (BuildRecord record : io.github.foredayner.aibnf.ai.build.SharedHistory.list(player.getServer(), io.github.foredayner.aibnf.ai.build.SharedHistory.SYNC_LIMIT)) {
            io.github.foredayner.aibnf.network.Net.send(player, new AiNetworkPayloads.HistoryS2CPayload(AiNetworkPayloads.HistoryS2CPayload.ADD, record.toGzip()));
        }
    }

    public static void sendNearby(ServerPlayer player, String json) {
        runOnServerThread(player, () -> {
            if (player.connection != null) {
                io.github.foredayner.aibnf.network.Net.send(player, new AiNetworkPayloads.NearbyObjectsS2CPayload(json));
            }
        });
    }

    public static void sendApprovalClear(ServerPlayer player) {
        runOnServerThread(player, () -> {
            if (player.connection != null) {
                io.github.foredayner.aibnf.network.Net.send(player, new AiNetworkPayloads.ApprovalClearS2CPayload());
            }
        });
    }

    public static void notify(ServerPlayer player, String message) {
        sendLog(player, message);
        runOnServerThread(player, () -> player.sendSystemMessage(Component.literal(message)));
    }

    private static void runOnServerThread(ServerPlayer player, Runnable action) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }

        Runnable safe = () -> {
            try {
                action.run();
            } catch (RuntimeException exception) {
                System.out.println("[AI] Could not send to " + player.getName().getString() + ": " + exception.getMessage());
            }
        };
        if (server.isSameThread()) {
            safe.run();
        } else {
            server.execute(safe);
        }
    }
}
