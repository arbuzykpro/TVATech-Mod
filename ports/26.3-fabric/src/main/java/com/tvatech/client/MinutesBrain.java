package com.tvatech.client;

import com.tvatech.TVATech;
import com.tvatech.ai.Brain;
import com.tvatech.ai.MinutesPersona;
import com.tvatech.network.TvaNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Miss Minutes' brain: a small language model on the player's own processor.
 *
 * <p>Made for weak computers. It uses at most two low-priority threads, keeps
 * its weights in a mapped file outside the game's memory, and is dropped when
 * she leaves or nobody has spoken to her for a while. The model is only ever
 * downloaded after the player says yes, and nothing is sent anywhere.</p>
 */
public final class MinutesBrain {

    private MinutesBrain() {}

    /** The models she can think with. Each is pinned to one exact file. */
    private enum Model {
        SMART("Smart", "miss-minutes-smart", 937_535_744L, 2_000L << 20,
                "bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/9eadc66189c7641e1ddd226b8267a9119b2ce2d4/"
                        + "Qwen2.5-1.5B-Instruct-Q4_0.gguf",
                "a5ab77ebbd1d6d70250ff415339935bebac619b7acc508f71545f08231369dc1"),
        SMALL("Small", "miss-minutes", 352_972_352L, 750L << 20,
                "bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/41ba88dbac95fed2528c92514c131d73eb5a174b/"
                        + "Qwen2.5-0.5B-Instruct-Q4_0.gguf",
                "c8cd5f37dd1235fb010c45316d4ff8af875e1a4e0ff368b4bf6cacb9053d4919");

        final String label;
        final String file;
        final long bytes;
        /** The download and the prepared copy exist side by side for a moment. */
        final long diskNeeded;
        final URI address;
        final String sha256;

        Model(String label, String file, long bytes, long diskNeeded, String address, String sha256) {
            this.label = label;
            this.file = file;
            this.bytes = bytes;
            this.diskNeeded = diskNeeded;
            this.address = URI.create("https://huggingface.co/" + address);
            this.sha256 = sha256;
        }

        Model other() {
            return this == SMART ? SMALL : SMART;
        }

        long megabytes() {
            return Math.round(bytes / 1e6);
        }
    }

    private static final long HEAP_NEEDED = 160L << 20;

    private static final int MAX_TOKENS = 56;
    private static final float TEMPERATURE = 0.5F;
    private static final long ANSWER_SECONDS = 30;
    private static final long IDLE_MINUTES = 5;
    /** Trimmed in one go rather than line by line, so she rarely has to re-read. */
    private static final int MEMORY_FULL = 12;
    private static final int MEMORY_KEPT = 4;

    private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Miss Minutes");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** Touched by the worker only. */
    private static Brain brain;
    private static final List<Brain.Line> MEMORY = new ArrayList<>();
    private static long lastUsed;

    /** The newest question; anything older gives up. */
    private static volatile int current;
    private static volatile boolean downloading;
    private static boolean hinted;

    static {
        WORKER.scheduleWithFixedDelay(() -> {
            if (brain != null && System.nanoTime() - lastUsed > TimeUnit.MINUTES.toNanos(IDLE_MINUTES)) {
                unload();
            }
        }, 1, 1, TimeUnit.MINUTES);
    }

    /** Called on the game thread for every message from the server. */
    public static void handle(TvaNetwork.MinutesThinkPayload payload) {
        switch (payload.id()) {
            case TvaNetwork.THINK_SETUP -> setup();
            case TvaNetwork.THINK_SLEEP -> {
                current = 0;
                WORKER.execute(MinutesBrain::unload);
            }
            case TvaNetwork.THINK_WAKE -> {
                if (ready()) {
                    WORKER.execute(MinutesBrain::load);
                } else if (!hinted && !downloading && !Files.exists(off())) {
                    hinted = true;
                    say("Psst! Want her to really think for herself? Type 'mm brain'.");
                }
            }
            default -> think(payload.id(), payload.message());
        }
    }

    private static void think(int id, String message) {
        current = id;
        if (!ready()) {
            answer(id, "");
            return;
        }
        TvaClient.tell(Component.literal("Miss Minutes is thinking...").withStyle(ChatFormatting.GOLD), true);
        WORKER.execute(() -> {
            String reply = "";
            try {
                if (current == id && load()) {
                    reply = reply(id, message);
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                TVATech.LOG.warn("TVA: Miss Minutes lost her train of thought", e);
                unload();
            }
            String said = reply;
            Minecraft.getInstance().execute(() -> answer(id, said));
            tidyMemory(id);
        });
    }

    private static String reply(int id, String message) {
        lastUsed = System.nanoTime();
        long deadline = lastUsed + TimeUnit.SECONDS.toNanos(ANSWER_SECONDS);
        MEMORY.add(new Brain.Line("user", message));
        List<Brain.Line> chat = new ArrayList<>(MinutesPersona.opening());
        chat.addAll(MEMORY);
        String reply = brain.reply(chat, MAX_TOKENS, TEMPERATURE, new Random(), deadline, () -> current != id);
        TVATech.LOG.info("TVA: Miss Minutes thought for {} s", (System.nanoTime() - lastUsed) / 1_000_000_000L);
        lastUsed = System.nanoTime();
        if (reply == null || reply.isBlank()) {
            MEMORY.clear();
            return "";
        }
        reply = reply.replaceAll("\\s+", " ");
        reply = reply.length() > 300 ? reply.substring(0, 300) : reply;
        MEMORY.add(new Brain.Line("assistant", reply));
        return reply;
    }

    /** Forgets the oldest lines and re-reads the rest now, while nobody is waiting for her. */
    private static void tidyMemory(int id) {
        if (brain == null || MEMORY.size() < MEMORY_FULL) {
            return;
        }
        MEMORY.subList(0, MEMORY.size() - MEMORY_KEPT).clear();
        List<Brain.Line> chat = new ArrayList<>(MinutesPersona.opening());
        chat.addAll(MEMORY);
        try {
            brain.warmUp(chat, () -> current != id);
        } catch (RuntimeException | OutOfMemoryError e) {
            TVATech.LOG.warn("TVA: Miss Minutes could not tidy her memory", e);
            unload();
        }
    }

    private static void answer(int id, String reply) {
        if (current == id && Minecraft.getInstance().getConnection() != null) {
            TvaNetwork.sendToServer(new TvaNetwork.MinutesThoughtPayload(id, reply));
        }
    }

    // ------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------

    private static Path folder() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("tvatech");
    }

    private static Path weights(Model model) {
        return folder().resolve(model.file + ".brain");
    }

    private static Path opening(Model model) {
        return folder().resolve(model.file + ".opening");
    }

    private static Path choice() {
        return folder().resolve("miss-minutes.choice");
    }

    private static boolean installed(Model model) {
        return Files.exists(weights(model));
    }

    /** The brain in use; null when she has none. */
    private static Model chosen() {
        Model wanted = Model.SMALL;
        try {
            if (Files.exists(choice()) && Files.readString(choice()).strip().equals(Model.SMART.name())) {
                wanted = Model.SMART;
            }
        } catch (IOException e) {
            TVATech.LOG.warn("TVA: could not read which brain was chosen", e);
        }
        return installed(wanted) ? wanted : installed(wanted.other()) ? wanted.other() : null;
    }

    private static Path off() {
        return folder().resolve("miss-minutes.off");
    }

    private static boolean ready() {
        return !downloading && chosen() != null && !Files.exists(off());
    }

    private static boolean load() {
        lastUsed = System.nanoTime();
        if (brain != null) {
            return true;
        }
        Model model = chosen();
        if (model == null) {
            return false;
        }
        Runtime runtime = Runtime.getRuntime();
        if (runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory()) < HEAP_NEEDED) {
            // What looks full may just be garbage waiting to be collected.
            System.gc();
            if (runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory()) < HEAP_NEEDED) {
                TVATech.LOG.warn("TVA: not enough free memory for Miss Minutes' brain, using her script");
                return false;
            }
        }
        try {
            brain = Brain.open(weights(model), Runtime.getRuntime().availableProcessors() >= 4 ? 2 : 1);
            List<Brain.Line> start = MinutesPersona.opening();
            if (!Files.exists(opening(model)) || !brain.restore(opening(model), start)) {
                brain.warmUp(start, () -> false);
                brain.save(opening(model));
            } else {
                // A first thought nobody hears: it pulls the weights off the disk and gets the maths up to speed.
                List<Brain.Line> stretch = new ArrayList<>(start);
                stretch.add(new Brain.Line("user", "Good morning, Miss Minutes! Did you sleep well?"));
                brain.warmUp(stretch, () -> false);
            }
            TVATech.LOG.info("TVA: Miss Minutes' {} brain is awake", model.label.toLowerCase(java.util.Locale.ROOT));
            return true;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            TVATech.LOG.warn("TVA: Miss Minutes' brain will not start", e);
            unload();
            return false;
        }
    }

    private static void unload() {
        MEMORY.clear();
        if (brain != null) {
            brain.close();
            brain = null;
        }
    }

    // ------------------------------------------------------------------
    // Setting up
    // ------------------------------------------------------------------

    private static void setup() {
        if (downloading) {
            say("Her brain is still on its way, hang on.");
            return;
        }
        Model model = chosen();
        List<BrainScreen.Choice> choices = new ArrayList<>();
        if (model == null) {
            for (Model each : Model.values()) {
                choices.add(new BrainScreen.Choice(each.label + " brain (" + each.megabytes() + " MB download)",
                        () -> download(each)));
            }
            choices.add(new BrainScreen.Choice("No thanks", () -> {}));
            TvaClient.show(new BrainScreen("Give Miss Minutes a real brain?", "This downloads an open AI model once "
                    + "(Qwen2.5 from huggingface.co). After that she thinks on your own computer, not in the cloud, "
                    + "and needs no graphics card.\n\nSmart: better at chatting, but slower. Wants a decent PC with about "
                    + "2 GB of memory to spare.\nSmall: quick and light, for weak PCs, but easily confused.", choices));
            return;
        }
        boolean on = !Files.exists(off());
        Model other = model.other();
        choices.add(new BrainScreen.Choice(installed(other) ? "Switch to the " + other.label + " brain"
                : other.label + " brain (" + other.megabytes() + " MB download)",
                () -> {
                    if (installed(other)) {
                        use(other);
                    } else {
                        download(other);
                    }
                }));
        choices.add(on ? new BrainScreen.Choice("Turn her brain off", MinutesBrain::turnOff)
                : new BrainScreen.Choice("Turn the " + model.label + " brain on", () -> use(model)));
        choices.add(new BrainScreen.Choice("Leave it as it is", () -> {}));
        TvaClient.show(new BrainScreen("Miss Minutes' brain", (on ? "She is using her " + model.label + " brain."
                : "Her " + model.label + " brain is off, so she uses her scripted lines.")
                + "\n\nSmart is better at chatting but slower, and wants about 2 GB of memory to spare. Small is quick and "
                + "light, for weak PCs.\n\nTo free the disk space, delete the 'tvatech' folder in your game folder.",
                choices));
    }

    private static void turnOff() {
        try {
            Files.createFile(off());
            WORKER.execute(MinutesBrain::unload);
            say("Brain off. She is back on her script.");
        } catch (IOException e) {
            say("Could not turn it off: " + e.getMessage());
        }
    }

    private static void use(Model model) {
        try {
            choose(model);
            WORKER.execute(MinutesBrain::reload);
            say(model.label + " brain on! Say something to her.");
        } catch (IOException e) {
            say("Could not turn it on: " + e.getMessage());
        }
    }

    private static void choose(Model model) throws IOException {
        Files.writeString(choice(), model.name());
        Files.deleteIfExists(off());
    }

    private static void reload() {
        unload();
        load();
    }

    private static void download(Model model) {
        downloading = true;
        Thread thread = new Thread(() -> {
            try {
                install(model);
                choose(model);
                downloading = false;
                progress("Waking her up...");
                WORKER.execute(() -> {
                    reload();
                    say(brain != null ? "Done! Miss Minutes can think now. Say 'mm' and anything you like."
                            : "Her brain is here, but there is not enough free memory to wake it.");
                });
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                TVATech.LOG.warn("TVA: could not set up Miss Minutes' brain", e);
                say("That did not work (" + e.getMessage() + "). Type 'mm brain' to carry on where it stopped.");
            } finally {
                downloading = false;
            }
        }, "Miss Minutes download");
        thread.setDaemon(true);
        thread.start();
    }

    private static void install(Model model) throws IOException, InterruptedException {
        Files.createDirectories(folder());
        Path file = folder().resolve(model.file + ".gguf.part");
        if (Files.getFileStore(folder()).getUsableSpace() < model.diskNeeded) {
            throw new IOException("she needs " + (model.diskNeeded >> 20) + " MB of free disk space");
        }
        long have = Files.exists(file) ? Files.size(file) : 0;
        if (have > model.bytes) {
            Files.delete(file);
            have = 0;
        }
        if (have < model.bytes) {
            fetch(model, file, have);
        }
        progress("Checking the download...");
        if (!model.sha256.equals(sha256(file))) {
            Files.delete(file);
            throw new IOException("the download was damaged");
        }
        progress("Preparing her brain...");
        Files.deleteIfExists(opening(model));
        Brain.convert(file, weights(model));
        Files.delete(file);
    }

    private static void fetch(Model model, Path file, long have) throws IOException, InterruptedException {
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20)).build();
        HttpRequest.Builder request = HttpRequest.newBuilder(model.address);
        if (have > 0) {
            request.header("Range", "bytes=" + have + "-");
        }
        HttpResponse<InputStream> response = http.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = response.body()) {
            boolean resumed = response.statusCode() == 206;
            if (!resumed && response.statusCode() != 200) {
                throw new IOException("the server answered " + response.statusCode());
            }
            long done = resumed ? have : 0;
            try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.CREATE, resumed
                    ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                byte[] buffer = new byte[1 << 16];
                long shown = 0;
                for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                    done += n;
                    if (done > model.bytes) {
                        throw new IOException("the download is not the file it should be");
                    }
                    out.write(buffer, 0, n);
                    if (System.nanoTime() - shown > 500_000_000L) {
                        shown = System.nanoTime();
                        progress("Downloading Miss Minutes' brain: " + done * 100 / model.bytes + "%");
                    }
                }
            }
        }
        if (Files.size(file) != model.bytes) {
            throw new IOException("the connection dropped");
        }
    }

    private static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                digest.update(buffer, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static void say(String line) {
        Minecraft.getInstance().execute(() -> TvaClient.tell(Component.literal("[TVA] ")
                .withStyle(ChatFormatting.GOLD)
                .append(Component.literal(line).withStyle(ChatFormatting.WHITE)), false));
    }

    private static void progress(String line) {
        Minecraft.getInstance().execute(() -> TvaClient.tell(
                Component.literal(line).withStyle(ChatFormatting.GOLD), true));
    }
}
