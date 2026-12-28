package com.tvatech.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import com.tvatech.TVATech;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Network plumbing for the Mobius Mobile and the TemPad.
 *
 * <p>Two directions:</p>
 * <ul>
 *   <li>server -&gt; client: phone state and the TemPad destination menu.</li>
 *   <li>client -&gt; server: a button press on either screen.</li>
 * </ul>
 *
 * <p>Everything is registered on both sides; the client-bound handlers only ever run on a client.</p>
 */
public final class TvaNetwork {

    private TvaNetwork() {}

    private static boolean initialized;
    private static int nextId;

    /** Client and server must agree on this; 4.1.0 and later share it on every loader. */
    private static final String VERSION = "4";

    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TVATech.MODID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);

    /** Marks everything this channel can carry. */
    public interface Payload {}

    /** How a payload is written to the wire and read back. */
    public record Codec<T>(BiConsumer<FriendlyByteBuf, T> write, Function<FriendlyByteBuf, T> read) {}

    /** Registers every payload. Called once from the mod constructor. */
    public static void init() {
        initialized = true;

        toServer(MobileActionPayload.class, MobileActionPayload.CODEC, (player, payload) ->
                com.tvatech.system.MobileAbilities.handleAction(player, payload.action()));

        toServer(TemPadMenuActionPayload.class, TemPadMenuActionPayload.CODEC, (player, payload) ->
                com.tvatech.system.TemPadMenu.handle(player, payload));

        toServer(ResetChargePayload.class, ResetChargePayload.CODEC, (player, payload) ->
                com.tvatech.system.ResetCharges.handleConfigure(player, payload));

        toClient(OpenMobilePayload.class, OpenMobilePayload.CODEC, payload ->
                com.tvatech.client.TvaClient.openMobile(payload));

        toClient(OpenTemPadMenuPayload.class, OpenTemPadMenuPayload.CODEC, payload ->
                com.tvatech.client.TvaClient.openTempadMenu(payload));

        toClient(MinutesPayload.class, MinutesPayload.CODEC, payload ->
                com.tvatech.client.TvaClient.minutesSay(payload));
        toClient(CaseFilePayload.class, CaseFilePayload.CODEC, payload ->
                com.tvatech.client.TvaClient.openCaseFile(payload));

        toServer(MinutesThoughtPayload.class, MinutesThoughtPayload.CODEC, (player, payload) ->
                com.tvatech.system.MinutesAI.onThought(player, payload));

        toClient(MinutesThinkPayload.class, MinutesThinkPayload.CODEC, payload ->
                com.tvatech.client.MinutesBrain.handle(payload));

        toClient(OpenResetChargeMenuPayload.class, OpenResetChargeMenuPayload.CODEC, payload ->
                com.tvatech.client.TvaClient.openResetChargeMenu(payload));
    }

    private static <T extends Payload> void toServer(Class<T> type, Codec<T> codec, BiConsumer<ServerPlayer, T> handler) {
        CHANNEL.messageBuilder(type, nextId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((payload, buf) -> codec.write().accept(buf, payload))
                .decoder(codec.read())
                .consumerMainThread((payload, context) -> handler.accept(context.get().getSender(), payload))
                .add();
    }

    private static <T extends Payload> void toClient(Class<T> type, Codec<T> codec, java.util.function.Consumer<T> handler) {
        CHANNEL.messageBuilder(type, nextId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((payload, buf) -> codec.write().accept(buf, payload))
                .decoder(codec.read())
                .consumerMainThread((payload, context) -> handler.accept(payload))
                .add();
    }

    /** True once the payload handler event has fired - used by the startup self-test. */
    public static boolean isInitialized() {
        return initialized;
    }

    public static void sendToPlayer(ServerPlayer player, Payload payload) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), payload);
    }

    public static void sendToServer(Payload payload) {
        CHANNEL.sendToServer(payload);
    }

    // ------------------------------------------------------------------
    // Server -> client: the whole state of the phone
    // ------------------------------------------------------------------
    public record OpenMobilePayload(int variantId, int charge, int maxCharge,
                                    int freezeCooldown, boolean reactorLinked,
                                    List<String> timeline) implements Payload {

        public static final Codec<OpenMobilePayload> CODEC = new Codec<>(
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
    }

    // ------------------------------------------------------------------
    // Server -> client: Miss Minutes says a line
    // ------------------------------------------------------------------
    public record MinutesPayload(String line) implements Payload {

        public static final Codec<MinutesPayload> CODEC = new Codec<>(
                (buf, value) -> buf.writeUtf(value.line, 256),
                buf -> new MinutesPayload(buf.readUtf(256)));
    }

    /** Server -> client: a page of the case file, as numbers with commas between them. */
    public record CaseFilePayload(String text) implements Payload {

        public static final Codec<CaseFilePayload> CODEC = new Codec<>(
                (buf, value) -> buf.writeUtf(value.text, 256),
                buf -> new CaseFilePayload(buf.readUtf(256)));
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
    public record MinutesThinkPayload(int id, String message) implements Payload {

        public static final Codec<MinutesThinkPayload> CODEC = new Codec<>(
                (buf, value) -> {
                    buf.writeVarInt(value.id);
                    buf.writeUtf(value.message, 256);
                },
                buf -> new MinutesThinkPayload(buf.readVarInt(), buf.readUtf(256)));
    }

    /** Client -&gt; server: her answer; empty when there is no brain to ask. */
    public record MinutesThoughtPayload(int id, String reply) implements Payload {

        public static final Codec<MinutesThoughtPayload> CODEC = new Codec<>(
                (buf, value) -> {
                    buf.writeVarInt(value.id);
                    buf.writeUtf(value.reply, 400);
                },
                buf -> new MinutesThoughtPayload(buf.readVarInt(), buf.readUtf(400)));
    }

    // ------------------------------------------------------------------
    // Client -> server: a button press
    // ------------------------------------------------------------------
    public record MobileActionPayload(int action) implements Payload {

        public static final Codec<MobileActionPayload> CODEC = new Codec<>(
                (buf, value) -> buf.writeVarInt(value.action()),
                buf -> new MobileActionPayload(buf.readVarInt()));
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
                                         String portalDefault) implements Payload {

        public static final Codec<OpenTemPadMenuPayload> CODEC =
                new Codec<>((buf, value) -> {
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
    }

    // ------------------------------------------------------------------
    // Client -> server: a TemPad menu button
    // ------------------------------------------------------------------
    public record TemPadMenuActionPayload(int action, int index, long day, int hour,
                                         boolean useTime, String name,
                                         int mx, int my, int mz, String mdim,
                                         boolean cell) implements Payload {

        public TemPadMenuActionPayload(int action, int index, long day, int hour,
                                       boolean useTime, String name) {
            this(action, index, day, hour, useTime, name, 0, 0, 0, "", false);
        }

        public static final Codec<TemPadMenuActionPayload> CODEC =
                new Codec<>((buf, value) -> {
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
            implements Payload {

        public static final Codec<OpenResetChargeMenuPayload> CODEC = new Codec<>(
                (buf, value) -> {
                    buf.writeBlockPos(new net.minecraft.core.BlockPos(value.x, value.y, value.z));
                    buf.writeVarInt(value.dial);
                },
                buf -> {
                    var pos = buf.readBlockPos();
                    return new OpenResetChargeMenuPayload(pos.getX(), pos.getY(), pos.getZ(),
                            buf.readVarInt());
                });
    }

    /**
     * Client -&gt; server: the dial menu's confirm button. The server clamps
     * the radius and stores the dial on the charge's block entity.
     */
    public record ResetChargePayload(int x, int y, int z, int radius)
            implements Payload {

        public static final Codec<ResetChargePayload> CODEC = new Codec<>(
                (buf, value) -> {
                    buf.writeBlockPos(new net.minecraft.core.BlockPos(value.x, value.y, value.z));
                    buf.writeVarInt(value.radius);
                },
                buf -> {
                    var pos = buf.readBlockPos();
                    return new ResetChargePayload(pos.getX(), pos.getY(), pos.getZ(), buf.readVarInt());
                });
    }
}
