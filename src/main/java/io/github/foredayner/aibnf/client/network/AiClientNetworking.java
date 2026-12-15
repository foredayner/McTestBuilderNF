package io.github.foredayner.aibnf.client.network;

import io.github.foredayner.aibnf.ai.build.BuildRecord;
import io.github.foredayner.aibnf.ai.build.RebuildService;
import io.github.foredayner.aibnf.client.AiClientState;
import io.github.foredayner.aibnf.client.BuildHistory;
import io.github.foredayner.aibnf.config.AiBuilderConfig;
import io.github.foredayner.aibnf.config.ForbiddenBlockRegistry;
import io.github.foredayner.aibnf.network.AiNetworkPayloads;

public final class AiClientNetworking {

    private AiClientNetworking() {
    }

    public static void registerReceivers() {
        io.github.foredayner.aibnf.client.network.ClientNet.registerGlobalReceiver(AiNetworkPayloads.AiLogS2CPayload.ID, (payload, context) -> {
            context.client().execute(() -> AiClientState.addLog(payload.message()));
        });

        io.github.foredayner.aibnf.client.network.ClientNet.registerGlobalReceiver(AiNetworkPayloads.ApprovalPendingS2CPayload.ID, (payload, context) -> {
            context.client().execute(() -> {
                AiClientState.setPendingApproval(payload.description());
                AiClientState.addLog("[AI] Approval required.");
                for (String line : payload.description().split("\n")) {
                    if (!line.isEmpty()) {
                        AiClientState.addLog("  " + line);
                    }
                }
            });
        });

        io.github.foredayner.aibnf.client.network.ClientNet.registerGlobalReceiver(AiNetworkPayloads.ApprovalClearS2CPayload.ID, (payload, context) -> {
            context.client().execute(AiClientState::clearPendingApproval);
        });

        io.github.foredayner.aibnf.client.network.ClientNet.registerGlobalReceiver(AiNetworkPayloads.SparkS2CPayload.ID, (payload, context) ->
            context.client().execute(() -> io.github.foredayner.aibnf.client.SparkRenderer.play(payload.sparks(),
                new net.minecraft.world.phys.Vec3(payload.x(), payload.y(), payload.z()),
                new net.minecraft.world.phys.Vec3(payload.dx(), payload.dy(), payload.dz()), payload.scale())));

        io.github.foredayner.aibnf.client.network.ClientNet.registerGlobalReceiver(AiNetworkPayloads.ServerAiInfoS2CPayload.ID, (payload, context) ->
            context.client().execute(() -> AiClientState.setServerInfo(payload.provider(), payload.modelName(), payload.apiUrl(),
                payload.webSearchDefault(), payload.canEdit())));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) ->
                net.minecraft.client.Minecraft.getInstance().execute(() -> {
                    AiClientState.clearServerInfo();
                    BuildHistory.clearShared();
                    io.github.foredayner.aibnf.client.WorkJournalClient.clear();
                }));

        // The shared 보관함: someone else's new design (or all of them when joining), or a deletion.
        io.github.foredayner.aibnf.client.network.ClientNet.registerGlobalReceiver(AiNetworkPayloads.HistoryS2CPayload.ID, (payload, context) -> {
            context.client().execute(() -> {
                try {
                    if (payload.op() == AiNetworkPayloads.HistoryS2CPayload.REMOVE) {
                        BuildHistory.removeHere(new String(payload.data(), java.nio.charset.StandardCharsets.UTF_8));
                    } else {
                        BuildHistory.addShared(BuildRecord.fromGzip(payload.data()));
                    }
                    AiClientState.refreshOpenScreen(true);
                } catch (RuntimeException ignored) {
                    // A bad record: skip it.
                }
            });
        });

        io.github.foredayner.aibnf.client.network.ClientNet.registerGlobalReceiver(AiNetworkPayloads.JournalS2CPayload.ID, (payload, context) -> {
            context.client().execute(() -> {
                io.github.foredayner.aibnf.client.WorkJournalClient.apply(io.github.foredayner.aibnf.ai.WorkJournal.decode(payload.data()));
                AiClientState.refreshOpenScreen(false);
            });
        });

        io.github.foredayner.aibnf.client.network.ClientNet.registerGlobalReceiver(AiNetworkPayloads.NearbyObjectsS2CPayload.ID, (payload, context) -> {
            context.client().execute(() -> AiClientState.setNearby(payload.json()));
        });

        io.github.foredayner.aibnf.client.network.ClientNet.registerGlobalReceiver(AiNetworkPayloads.BuildCompleteS2CPayload.ID, (payload, context) -> {
            context.client().execute(() -> {
                try {
                    BuildRecord record = BuildRecord.fromGzip(payload.data());
                    BuildHistory.save(record);
                    AiClientState.refreshOpenScreen(true);
                    AiClientState.addLog("[History] 보관함에 추가했어요. 보관함에서 \"손에 받기\"로 꺼내 쓰세요.");
                } catch (RuntimeException exception) {
                    AiClientState.addLog("[History] Could not save this build: " + exception.getMessage());
                }
            });
        });
    }

    public static void sendApprovalAction(boolean approve) {
        if (approve) {
            io.github.foredayner.aibnf.client.network.ClientNet.send(new AiNetworkPayloads.ApprovalAcceptC2SPayload());
        } else {
            io.github.foredayner.aibnf.client.network.ClientNet.send(new AiNetworkPayloads.ApprovalDenyC2SPayload());
        }
    }

    public static void sendRemoveObject(int entityId, String tag) {
        io.github.foredayner.aibnf.client.network.ClientNet.send(new AiNetworkPayloads.RemoveObjectC2SPayload(entityId, tag == null ? "" : tag));
    }

    public static void requestNearby() {
        io.github.foredayner.aibnf.client.network.ClientNet.send(new AiNetworkPayloads.NearbyRequestC2SPayload());
    }

    public static void sendBreak(int entityId) {
        io.github.foredayner.aibnf.client.network.ClientNet.send(new AiNetworkPayloads.BreakObjectC2SPayload(entityId));
    }

    public static void sendAttackSwing() {
        if (io.github.foredayner.aibnf.client.network.ClientNet.canSend(AiNetworkPayloads.AttackSwingC2SPayload.ID)) {
            io.github.foredayner.aibnf.client.network.ClientNet.send(new AiNetworkPayloads.AttackSwingC2SPayload());
        }
    }

    /** Client packets stay under this (the game's limit is 32767 bytes). */
    private static final int ORDER_LIMIT = 30000;

    /**
     * An order from the order screen. A long earlier script that would not fit is left out: the
     * server then uses its own copy of the record (baseId).
     */
    public static boolean sendOrder(io.github.foredayner.aibnf.ai.AiOrder order) {
        if (!io.github.foredayner.aibnf.client.network.ClientNet.canSend(AiNetworkPayloads.OrderC2SPayload.ID)) {
            return false;
        }
        byte[] data = order.toGzip();
        if (data.length > ORDER_LIMIT && order.isRevision()) {
            order.baseScript = "";
            data = order.toGzip();
        }
        if (data.length > ORDER_LIMIT) {
            return false;
        }
        io.github.foredayner.aibnf.client.network.ClientNet.send(new AiNetworkPayloads.OrderC2SPayload(data));
        return true;
    }

    public static void sendUndo() {
        io.github.foredayner.aibnf.client.network.ClientNet.send(new AiNetworkPayloads.UndoC2SPayload());
    }

    /** Send a saved build to the server in parts small enough for client packets. */
    public static void sendRebuild(BuildRecord record) {
        sendRebuild(record, RebuildService.MODE_PLACE);
    }

    /** mode: RebuildService.MODE_PLACE (build in front of me) or MODE_GIVE (blueprint paper). */
    public static void sendRebuild(BuildRecord record, int mode) {
        sendRebuild(record, mode, 100);
    }

    /** scalePercent: 100 = as designed (objects can be placed bigger or smaller). */
    public static void sendRebuild(BuildRecord record, int mode, int scalePercent) {
        byte[] data = record.toGzip();
        int part = RebuildService.PART_SIZE;
        int total = Math.max(1, (data.length + part - 1) / part);
        int id = (int) (System.nanoTime() & 0x7fffffff);
        for (int i = 0; i < total; i++) {
            int from = i * part;
            byte[] chunk = java.util.Arrays.copyOfRange(data, from, Math.min(data.length, from + part));
            io.github.foredayner.aibnf.client.network.ClientNet.send(new AiNetworkPayloads.RebuildPartC2SPayload(id, i, total, mode, scalePercent, chunk));
        }
    }

    public static void sendSettingsSync(AiBuilderConfig config) {
        io.github.foredayner.aibnf.client.network.ClientNet.send(new AiNetworkPayloads.AiSettingsSyncC2SPayload(
            config.provider.name(),
            config.modelName,
            config.apiUrl,
            config.apiKey,
            config.ticksPerBlock,
            config.forbiddenBlocksPath,
            ForbiddenBlockRegistry.encodeForNetwork(config.forbiddenBlocks),
            config.debugLogEnabled ? 1 : 0,
            config.openAiWebSearchEnabled ? 1 : 0,
            config.autoRetries,
            config.keepAliveMinutes
        ));
    }
}
