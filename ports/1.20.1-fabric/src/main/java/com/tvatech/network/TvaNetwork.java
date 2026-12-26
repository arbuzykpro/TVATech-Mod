package com.tvatech.network;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import com.tvatech.TVATech;

import java.util.ArrayList;
import java.util.List;

/**
 * Network plumbing for the Mobius Mobile and the TemPad.
 *
 * <p>Two directions:</p>
 * <ul>
 *   <li>server -&gt; client: phone state, the TemPad destination menu and Miss
 *       Minutes' lines.</li>
 *   <li>client -&gt; server: a button press on either screen.</li>
 * </ul>
 *
 * <p>1.20.1 Fabric networking is keyed by channel id, not by payload type: each
 * message is a {@link net.minecraft.network.PacketByteBuf} written and read by
 * hand. The record readers below keep the same shape the other ports use, so
 * the screens and handlers stay untouched.</p>
 */
public final class TvaNetwork {

    private TvaNetwork() {}

    /** One message: which channel it rides and how it gets on the wire. */
    public interface Payload {
        ResourceLocation id();

        void write(PacketByteBuf buf);
    }

    private static boolean initialized;

    /** Registers the server-bound receivers. */
    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        ServerPlayNetworking.registerGlobalReceiver(
                MobileActionPayload.ID,
                (server, player, handler, buf, responseSender) -> {
                    MobileActionPayload payload = MobileActionPayload.read(buf);
                    server.execute(() ->
                            com.tvatech.system.MobileAbilities.handleAction(player, payload.action()));
                });

        ServerPlayNetworking.registerGlobalReceiver(
                TemPadMenuActionPayload.ID,
                (server, player, handler, buf, responseSender) -> {
                    TemPadMenuActionPayload payload = TemPadMenuActionPayload.read(buf);
                    server.execute(() ->
                            com.tvatech.system.TemPadMenu.handle(player, payload));
                });
    }

    /** Registers the client-bound receivers. Client initialiser only. */
    public static void initClient() {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                OpenMobilePayload.ID, (client, handler, buf, responseSender) -> {
                    OpenMobilePayload payload = OpenMobilePayload.read(buf);
                    client.execute(() -> com.tvatech.client.TvaClient.openMobile(payload));
                });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                OpenTemPadMenuPayload.ID, (client, handler, buf, responseSender) -> {
                    OpenTemPadMenuPayload payload = OpenTemPadMenuPayload.read(buf);
                    client.execute(() -> com.tvatech.client.TvaClient.openTempadMenu(payload));
                });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                MinutesPayload.ID, (client, handler, buf, responseSender) -> {
                    MinutesPayload payload = MinutesPayload.read(buf);
                    client.execute(() -> com.tvatech.client.TvaClient.minutesSay(payload));
                });
    }

    /** True once {@link #init()} has run - used by the startup self-test. */
    public static boolean isInitialized() {
        return initialized;
    }

    public static void sendToPlayer(ServerPlayer player, Payload payload) {
        PacketByteBuf buf = PacketByteBufs.create();
        payload.write(buf);
        ServerPlayNetworking.send(player, payload.id(), buf);
    }

    public static void sendToServer(Payload payload) {
        PacketByteBuf buf = PacketByteBufs.create();
        payload.write(buf);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(payload.id(), buf);
    }

    private static ResourceLocation id(String name) {
        return new ResourceLocation(TVATech.MODID, name);
    }

    // ------------------------------------------------------------------
    // Server -> client: the whole state of the phone
    // ------------------------------------------------------------------
    public record OpenMobilePayload(int variantId, int charge, int maxCharge,
                                    int freezeCooldown, boolean reactorLinked,
                                    List<String> timeline) implements Payload {

        public static final ResourceLocation ID = id("open_mobile");

        @Override
        public void write(PacketByteBuf buf) {
            buf.writeVarInt(variantId);
            buf.writeVarInt(charge);
            buf.writeVarInt(maxCharge);
            buf.writeVarInt(freezeCooldown);
            buf.writeBoolean(reactorLinked);
            buf.writeVarInt(timeline.size());
            for (String line : timeline) {
                buf.writeUtf(line, 256);
            }
        }

        public static OpenMobilePayload read(PacketByteBuf buf) {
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
        }
    }

    // ------------------------------------------------------------------
    // Server -> client: Miss Minutes says a line
    // ------------------------------------------------------------------
    public record MinutesPayload(String line) implements Payload {

        public static final ResourceLocation ID = id("minutes_line");

        @Override
        public void write(PacketByteBuf buf) {
            buf.writeUtf(line, 256);
        }

        public static MinutesPayload read(PacketByteBuf buf) {
            return new MinutesPayload(buf.readUtf(256));
        }
    }

    // ------------------------------------------------------------------
    // Client -> server: a button press
    // ------------------------------------------------------------------
    public record MobileActionPayload(int action) implements Payload {

        public static final ResourceLocation ID = id("mobile_action");

        @Override
        public void write(PacketByteBuf buf) {
            buf.writeVarInt(action);
        }

        public static MobileActionPayload read(PacketByteBuf buf) {
            return new MobileActionPayload(buf.readVarInt());
        }
    }

    /** Action ids shared by the GUI buttons and the server handlers. */
    public static final int ACTION_FREEZE = 0;
    public static final int ACTION_SCAN = 1;
    public static final int ACTION_TIMELINE = 2;
    public static final int ACTION_ANCHOR = 3;
    public static final int ACTION_CLOSE = 4;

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

    // ------------------------------------------------------------------
    // Server -> client: the TemPad destination menu
    // ------------------------------------------------------------------
    public record OpenTemPadMenuPayload(List<String> labels, List<String> dimensions,
                                         int[] xs, int[] ys, int[] zs,
                                         long[] markedDays, int[] markedHours,
                                         long day, int hour) implements Payload {

        public static final ResourceLocation ID = id("open_tempad_menu");

        @Override
        public void write(PacketByteBuf buf) {
            buf.writeVarInt(labels.size());
            for (int i = 0; i < labels.size(); i++) {
                buf.writeUtf(labels.get(i), 64);
                buf.writeUtf(dimensions.get(i), 128);
                buf.writeVarInt(xs[i]);
                buf.writeVarInt(ys[i]);
                buf.writeVarInt(zs[i]);
                buf.writeVarLong(markedDays[i]);
                buf.writeVarInt(markedHours[i]);
            }
            buf.writeVarLong(day);
            buf.writeVarInt(hour);
        }

        public static OpenTemPadMenuPayload read(PacketByteBuf buf) {
            int size = buf.readVarInt();
            List<String> labels = new ArrayList<>();
            List<String> dims = new ArrayList<>();
            int[] xs = new int[size];
            int[] ys = new int[size];
            int[] zs = new int[size];
            long[] days = new long[size];
            int[] hours = new int[size];
            for (int i = 0; i < size; i++) {
                labels.add(buf.readUtf(64));
                dims.add(buf.readUtf(128));
                xs[i] = buf.readVarInt();
                ys[i] = buf.readVarInt();
                zs[i] = buf.readVarInt();
                days[i] = buf.readVarLong();
                hours[i] = buf.readVarInt();
            }
            long day = buf.readVarLong();
            int hour = buf.readVarInt();
            return new OpenTemPadMenuPayload(labels, dims, xs, ys, zs, days, hours,
                    day, hour);
        }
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

        public static final ResourceLocation ID = id("tempad_menu_action");

        @Override
        public void write(PacketByteBuf buf) {
            buf.writeVarInt(action);
            buf.writeVarInt(index);
            buf.writeVarLong(day);
            buf.writeVarInt(hour);
            buf.writeBoolean(useTime);
            buf.writeUtf(name, 64);
            buf.writeVarInt(mx);
            buf.writeVarInt(my);
            buf.writeVarInt(mz);
            buf.writeUtf(mdim, 128);
            buf.writeBoolean(cell);
        }

        public static TemPadMenuActionPayload read(PacketByteBuf buf) {
            return new TemPadMenuActionPayload(
                    buf.readVarInt(), buf.readVarInt(), buf.readVarLong(),
                    buf.readVarInt(), buf.readBoolean(), buf.readUtf(64),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(128),
                    buf.readBoolean());
        }
    }
}
