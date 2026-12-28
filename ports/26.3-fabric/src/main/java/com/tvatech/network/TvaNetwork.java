package com.tvatech.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import com.tvatech.TVATech;

import java.util.ArrayList;
import java.util.List;

/**
 * Network plumbing for the Mobius Mobile and the TemPad.
 *
 * <p>Two directions:</p>
 * <ul>
 *   <li>server -&gt; client: phone state and the TemPad destination menu.</li>
 *   <li>client -&gt; server: a button press on either screen.</li>
 * </ul>
 *
 * <p>Fabric splits receiver registration by side: the server-bound receivers
 * are registered here, the client-bound ones from the client initialiser, so a
 * dedicated server never touches client classes.</p>
 */
public final class TvaNetwork {

    private TvaNetwork() {}

    private static boolean initialized;

    /** Registers the payload types and the server-bound receivers. */
    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        PayloadTypeRegistry.clientboundPlay().register(OpenMobilePayload.TYPE, OpenMobilePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenTemPadMenuPayload.TYPE, OpenTemPadMenuPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MinutesPayload.TYPE, MinutesPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CaseFilePayload.TYPE, CaseFilePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenResetChargeMenuPayload.TYPE, OpenResetChargeMenuPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MinutesThinkPayload.TYPE, MinutesThinkPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MinutesThoughtPayload.TYPE, MinutesThoughtPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MobileActionPayload.TYPE, MobileActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TemPadMenuActionPayload.TYPE, TemPadMenuActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ResetChargePayload.TYPE, ResetChargePayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(MinutesThoughtPayload.TYPE, (payload, context) ->
                context.server().execute(() ->
                        com.tvatech.system.MinutesAI.onThought(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(MobileActionPayload.TYPE, (payload, context) ->
                context.server().execute(() ->
                        com.tvatech.system.MobileAbilities.handleAction(context.player(), payload.action())));

        ServerPlayNetworking.registerGlobalReceiver(TemPadMenuActionPayload.TYPE, (payload, context) ->
                context.server().execute(() ->
                        com.tvatech.system.TemPadMenu.handle(context.player(), payload)));

        ServerPlayNetworking.registerGlobalReceiver(ResetChargePayload.TYPE, (payload, context) ->
                context.server().execute(() ->
                        com.tvatech.system.ResetCharges.handleConfigure(context.player(), payload)));
    }

    /** Registers the client-bound receivers. Client initialiser only. */
    public static void initClient() {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                MinutesThinkPayload.TYPE, (payload, context) ->
                        context.client().execute(() -> com.tvatech.client.MinutesBrain.handle(payload)));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                OpenMobilePayload.TYPE, (payload, context) ->
                        context.client().execute(() -> com.tvatech.client.TvaClient.openMobile(payload)));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                OpenTemPadMenuPayload.TYPE, (payload, context) ->
                        context.client().execute(() -> com.tvatech.client.TvaClient.openTempadMenu(payload)));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                MinutesPayload.TYPE, (payload, context) ->
                        context.client().execute(() -> com.tvatech.client.TvaClient.minutesSay(payload)));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                CaseFilePayload.TYPE, (payload, context) ->
                        context.client().execute(() -> com.tvatech.client.TvaClient.openCaseFile(payload)));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                OpenResetChargeMenuPayload.TYPE, (payload, context) ->
                        context.client().execute(() -> com.tvatech.client.TvaClient.openResetChargeMenu(payload)));
    }

    /** True once {@link #init()} has run - used by the startup self-test. */
    public static boolean isInitialized() {
        return initialized;
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        ServerPlayNetworking.send(player, payload);
    }

    public static void sendToServer(CustomPacketPayload payload) {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(payload);
    }

    // ------------------------------------------------------------------
    // Server -> client: the whole state of the phone
    // ------------------------------------------------------------------
    public record OpenMobilePayload(int variantId, int charge, int maxCharge,
                                    int freezeCooldown, boolean reactorLinked,
                                    List<String> timeline) implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<OpenMobilePayload> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TVATech.MODID, "open_mobile"));

        public static final StreamCodec<RegistryFriendlyByteBuf, OpenMobilePayload> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.variantId);
                    buf.writeVarInt(value.charge);
                    buf.writeVarInt(value.maxCharge);
                    buf.writeVarInt(value.freezeCooldown);
                    buf.writeBoolean(value.reactorLinked);
                    buf.writeVarInt(value.timeline.size());
                    for (String line : value.timeline) {
                        buf.writeUtf(line, 256);
                    }
                },
                buf -> {
                    int variantId = buf.readVarInt();
                    int charge = buf.readVarInt();
                    int maxCharge = buf.readVarInt();
                    int freezeCooldown = buf.readVarInt();
                    boolean reactorLinked = buf.readBoolean();
                    int size = buf.readVarInt();
                    List<String> timeline = new ArrayList<>(Math.max(0, Math.min(size, 64)));
                    for (int i = 0; i < size; i++) {
                        timeline.add(buf.readUtf(256));
                    }
                    return new OpenMobilePayload(variantId, charge, maxCharge, freezeCooldown, reactorLinked, timeline);
                });

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ------------------------------------------------------------------
    // Server -> client: Miss Minutes says a line
    // ------------------------------------------------------------------
    public record MinutesPayload(String line) implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<MinutesPayload> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TVATech.MODID, "minutes_line"));

        public static final StreamCodec<RegistryFriendlyByteBuf, MinutesPayload> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeUtf(value.line, 256),
                buf -> new MinutesPayload(buf.readUtf(256)));

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server -> client: a page of the case file, as numbers with commas between them. */
    public record CaseFilePayload(String text) implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<CaseFilePayload> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TVATech.MODID, "case_file"));

        public static final StreamCodec<RegistryFriendlyByteBuf, CaseFilePayload> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeUtf(value.text, 256),
                buf -> new CaseFilePayload(buf.readUtf(256)));

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ------------------------------------------------------------------
    // Miss Minutes' brain, which runs on the player's own computer
    // ------------------------------------------------------------------
    /** Not questions but orders: get ready, go to sleep, and ask the player about the download. */
    public static final int THINK_WAKE = 0;
    public static final int THINK_SLEEP = 1;
    public static final int THINK_SETUP = 2;
    public static final int THINK_FIRST_QUESTION = 10;

    /** Server -&gt; client: what the player said, or one of the orders above. */
    public record MinutesThinkPayload(int id, String message) implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<MinutesThinkPayload> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TVATech.MODID, "minutes_think"));

        public static final StreamCodec<RegistryFriendlyByteBuf, MinutesThinkPayload> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.id);
                    buf.writeUtf(value.message, 256);
                },
                buf -> new MinutesThinkPayload(buf.readVarInt(), buf.readUtf(256)));

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -&gt; server: her answer; empty when there is no brain to ask. */
    public record MinutesThoughtPayload(int id, String reply) implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<MinutesThoughtPayload> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TVATech.MODID, "minutes_thought"));

        public static final StreamCodec<RegistryFriendlyByteBuf, MinutesThoughtPayload> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.id);
                    buf.writeUtf(value.reply, 400);
                },
                buf -> new MinutesThoughtPayload(buf.readVarInt(), buf.readUtf(400)));

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ------------------------------------------------------------------
    // Client -> server: a button press
    // ------------------------------------------------------------------
    public record MobileActionPayload(int action) implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<MobileActionPayload> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TVATech.MODID, "mobile_action"));

        public static final StreamCodec<RegistryFriendlyByteBuf, MobileActionPayload> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeVarInt(value.action()),
                buf -> new MobileActionPayload(buf.readVarInt()));

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Action ids shared by the GUI buttons and the server handlers. */
    public static final int ACTION_FREEZE = 0;
    public static final int ACTION_SCAN = 1;
    public static final int ACTION_TIMELINE = 2;
    public static final int ACTION_ANCHOR = 3;
    public static final int ACTION_CLOSE = 4;
    /** Summon or dismiss the Miss Minutes projection. */
    public static final int ACTION_MINUTES = 5;

    // ------------------------------------------------------------------
    // TemPad menu
    // ------------------------------------------------------------------
    public static final int MENU_MAKE_MARK = 0;
    public static final int MENU_DELETE_MARK = 1;
    public static final int MENU_TRAVEL = 2;
    public static final int MENU_CLOSE = 3;
    public static final int MENU_RENAME_MARK = 4;
    /** MANUAL view submit: the boxes carry the coordinates and dimension. */
    public static final int MENU_MANUAL_MARK = 10;
    /** Summon or dismiss the Miss Minutes projection. */
    public static final int MENU_MINUTES = 11;
    /** PORTAL page: the name field carries the whole look, encoded. */
    public static final int MENU_PORTAL_STYLE = 12;
    /** PORTAL page: open a harmless door to look at. */
    public static final int MENU_PORTAL_TEST = 13;
    /** To the TVA, or home again from there. */
    public static final int MENU_TVA = 14;
    /** Arrival direction of a mark; the hour field carries the yaw, or -1. */
    public static final int MENU_MARK_FACING = 15;
    /** Ground landing of a mark, on or off; the useTime field carries it. */
    public static final int MENU_MARK_FLOOR = 16;

    // ------------------------------------------------------------------
    // Server -> client: the TemPad destination menu
    // ------------------------------------------------------------------
    public record OpenTemPadMenuPayload(List<String> labels, List<String> dimensions,
                                         int[] xs, int[] ys, int[] zs,
                                         long[] markedDays, int[] markedHours,
                                         int[] facings, boolean[] floors,
                                         long day, int hour, String portal,
                                         String portalDefault) implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<OpenTemPadMenuPayload> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TVATech.MODID, "open_tempad_menu"));

        public static final StreamCodec<RegistryFriendlyByteBuf, OpenTemPadMenuPayload> CODEC =
                StreamCodec.of((buf, value) -> {
                    buf.writeVarInt(value.labels.size());
                    for (int i = 0; i < value.labels.size(); i++) {
                        buf.writeUtf(value.labels.get(i), 64);
                        buf.writeUtf(value.dimensions.get(i), 128);
                        buf.writeVarInt(value.xs[i]);
                        buf.writeVarInt(value.ys[i]);
                        buf.writeVarInt(value.zs[i]);
                        buf.writeVarLong(value.markedDays[i]);
                        buf.writeVarInt(value.markedHours[i]);
                        buf.writeVarInt(value.facings[i]);
                        buf.writeBoolean(value.floors[i]);
                    }
                    buf.writeVarLong(value.day);
                    buf.writeVarInt(value.hour);
                    buf.writeUtf(value.portal, 64);
                    buf.writeUtf(value.portalDefault, 64);
                }, buf -> {
                    int size = buf.readVarInt();
                    List<String> labels = new ArrayList<>();
                    List<String> dims = new ArrayList<>();
                    int[] xs = new int[size];
                    int[] ys = new int[size];
                    int[] zs = new int[size];
                    long[] days = new long[size];
                    int[] hours = new int[size];
                    int[] facings = new int[size];
                    boolean[] floors = new boolean[size];
                    for (int i = 0; i < size; i++) {
                        labels.add(buf.readUtf(64));
                        dims.add(buf.readUtf(128));
                        xs[i] = buf.readVarInt();
                        ys[i] = buf.readVarInt();
                        zs[i] = buf.readVarInt();
                        days[i] = buf.readVarLong();
                        hours[i] = buf.readVarInt();
                        facings[i] = buf.readVarInt();
                        floors[i] = buf.readBoolean();
                    }
                    long day = buf.readVarLong();
                    int hour = buf.readVarInt();
                    return new OpenTemPadMenuPayload(labels, dims, xs, ys, zs, days, hours, facings, floors,
                            day, hour, buf.readUtf(64), buf.readUtf(64));
                });

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ------------------------------------------------------------------
    // Client -> server: a TemPad menu button
    // ------------------------------------------------------------------
    public record TemPadMenuActionPayload(int action, int index, long day, int hour,
                                         boolean useTime, String name,
                                         int mx, int my, int mz, String mdim,
                                         boolean cell) implements CustomPacketPayload {

        public TemPadMenuActionPayload(int action, int index, long day, int hour,
                                       boolean useTime, String name) {
            this(action, index, day, hour, useTime, name, 0, 0, 0, "", false);
        }

        public static final CustomPacketPayload.Type<TemPadMenuActionPayload> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TVATech.MODID, "tempad_menu_action"));

        public static final StreamCodec<RegistryFriendlyByteBuf, TemPadMenuActionPayload> CODEC =
                StreamCodec.of((buf, value) -> {
                    buf.writeVarInt(value.action);
                    buf.writeVarInt(value.index);
                    buf.writeVarLong(value.day);
                    buf.writeVarInt(value.hour);
                    buf.writeBoolean(value.useTime);
                    buf.writeUtf(value.name, 64);
                    buf.writeVarInt(value.mx);
                    buf.writeVarInt(value.my);
                    buf.writeVarInt(value.mz);
                    buf.writeUtf(value.mdim, 128);
                    buf.writeBoolean(value.cell);
                }, buf -> new TemPadMenuActionPayload(
                        buf.readVarInt(), buf.readVarInt(), buf.readVarLong(),
                        buf.readVarInt(), buf.readBoolean(), buf.readUtf(64),
                        buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(128),
                        buf.readBoolean()));

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ------------------------------------------------------------------
    // Reset charge: the dial menu
    // ------------------------------------------------------------------

    /**
     * Server -&gt; client: open the reset charge dial menu for the charge at
     * these coordinates. {@code dial} carries the charge's stored radius (0
     * when the menu was never confirmed) so the screen re-opens where it was
     * left.
     */
    public record OpenResetChargeMenuPayload(int x, int y, int z, int dial)
            implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<OpenResetChargeMenuPayload> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(
                        TVATech.MODID, "open_reset_charge_menu"));

        public static final StreamCodec<RegistryFriendlyByteBuf, OpenResetChargeMenuPayload> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeBlockPos(new net.minecraft.core.BlockPos(value.x, value.y, value.z));
                    buf.writeVarInt(value.dial);
                },
                buf -> {
                    var pos = buf.readBlockPos();
                    return new OpenResetChargeMenuPayload(pos.getX(), pos.getY(), pos.getZ(),
                            buf.readVarInt());
                });

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Client -&gt; server: the dial menu's confirm button. The server clamps
     * the radius and stores the dial on the charge's block entity.
     */
    public record ResetChargePayload(int x, int y, int z, int radius)
            implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<ResetChargePayload> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(
                        TVATech.MODID, "reset_charge_dial"));

        public static final StreamCodec<RegistryFriendlyByteBuf, ResetChargePayload> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeBlockPos(new net.minecraft.core.BlockPos(value.x, value.y, value.z));
                    buf.writeVarInt(value.radius);
                },
                buf -> {
                    var pos = buf.readBlockPos();
                    return new ResetChargePayload(pos.getX(), pos.getY(), pos.getZ(), buf.readVarInt());
                });

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}