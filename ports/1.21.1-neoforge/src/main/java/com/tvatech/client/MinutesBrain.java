package com.tvatech.client;

import com.tvatech.TVATech;
import com.tvatech.ai.Brain;
import com.tvatech.ai.MinutesPersona;
import com.tvatech.network.TvaNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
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

    private static final URI MODEL = URI.create("https://huggingface.co/bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/"
            + "41ba88dbac95fed2528c92514c131d73eb5a174b/Qwen2.5-0.5B-Instruct-Q4_0.gguf");
    private static final String MODEL_SHA256 = "c8cd5f37dd1235fb010c45316d4ff8af875e1a4e0ff368b4bf6cacb9053d4919";
    private static final long MODEL_BYTES = 352_972_352L;
    /** The download and the prepared copy exist side by side for a moment. */
    private static final long DISK_NEEDED = 750L << 20;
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
        });
    }

    private static String reply(int id, String message) {
        lastUsed = System.nanoTime();
        long deadline = lastUsed + TimeUnit.SECONDS.toNanos(ANSWER_SECONDS);
        if (MEMORY.size() >= MEMORY_FULL) {
            MEMORY.subList(0, MEMORY.size() - MEMORY_KEPT).clear();
        }
        MEMORY.add(new Brain.Line("user", message));
        List<Brain.Line> chat = new ArrayList<>(MinutesPersona.opening());
        chat.addAll(MEMORY);
        String reply = brain.reply(chat, MAX_TOKENS, TEMPERATURE, new Random(), deadline, () -> current != id);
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

    private static Path weights() {
        return folder().resolve("miss-minutes.brain");
    }

    private static Path opening() {
        return folder().resolve("miss-minutes.opening");
    }

    private static Path off() {
        return folder().resolve("miss-minutes.off");
    }

    private static boolean ready() {
        return !downloading && Files.exists(weights()) && !Files.exists(off());
    }

    private static boolean load() {
        lastUsed = System.nanoTime();
        if (brain != null) {
            return true;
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
            brain = Brain.open(weights(), Runtime.getRuntime().availableProcessors() >= 4 ? 2 : 1);
            List<Brain.Line> start = MinutesPersona.opening();
            if (!Files.exists(opening()) || !brain.restore(opening(), start)) {
                brain.warmUp(start, () -> false);
                brain.save(opening());
            }
            TVATech.LOG.info("TVA: Miss Minutes' brain is awake");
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
        } else if (ready()) {
            ask("Turn off Miss Minutes' brain?", "She goes back to her scripted lines. Turn it on again any time with "
                    + "'mm brain'. To free the disk space, delete the 'tvatech' folder in your game folder.",
                    "Turn off", "Keep it on", () -> {
                        try {
                            Files.createFile(off());
                            WORKER.execute(MinutesBrain::unload);
                            say("Brain off. She is back on her script.");
                        } catch (IOException e) {
                            say("Could not turn it off: " + e.getMessage());
                        }
                    });
        } else if (Files.exists(weights())) {
            try {
                Files.deleteIfExists(off());
                WORKER.execute(MinutesBrain::load);
                say("Brain on! Say something to her.");
            } catch (IOException e) {
                say("Could not turn it on: " + e.getMessage());
            }
        } else {
            ask("Give Miss Minutes a real brain?", "This downloads a small open AI model once (353 MB, Qwen2.5 0.5B from "
                    + "huggingface.co). After that she thinks on your own computer, not in the cloud, and "
                    + "needs no graphics card. Being tiny, she can get things wrong.",
                    "Download 353 MB", "No thanks", MinutesBrain::download);
        }
    }

    private static void ask(String title, String text, String yes, String no, Runnable then) {
        TvaClient.show(new ConfirmScreen(agreed -> {
            TvaClient.show(null);
            if (agreed) {
                then.run();
            }
        }, Component.literal(title), Component.literal(text), Component.literal(yes), Component.literal(no)));
    }

    private static void download() {
        downloading = true;
        Thread thread = new Thread(() -> {
            try {
                install();
                downloading = false;
                WORKER.execute(MinutesBrain::load);
                say("Done! Miss Minutes can think now. Say 'mm' and anything you like.");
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

    private static void install() throws IOException, InterruptedException {
        Files.createDirectories(folder());
        Path file = folder().resolve("model.gguf.part");
        if (Files.getFileStore(folder()).getUsableSpace() < DISK_NEEDED) {
            throw new IOException("she needs 750 MB of free disk space");
        }
        long have = Files.exists(file) ? Files.size(file) : 0;
        if (have > MODEL_BYTES) {
            Files.delete(file);
            have = 0;
        }
        if (have < MODEL_BYTES) {
            fetch(file, have);
        }
        progress("Checking the download...");
        if (!MODEL_SHA256.equals(sha256(file))) {
            Files.delete(file);
            throw new IOException("the download was damaged");
        }
        progress("Preparing her brain...");
        Files.deleteIfExists(opening());
        Brain.convert(file, weights());
        Files.delete(file);
    }

    private static void fetch(Path file, long have) throws IOException, InterruptedException {
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20)).build();
        HttpRequest.Builder request = HttpRequest.newBuilder(MODEL);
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
                    if (done > MODEL_BYTES) {
                        throw new IOException("the download is not the file it should be");
                    }
                    out.write(buffer, 0, n);
                    if (System.nanoTime() - shown > 500_000_000L) {
                        shown = System.nanoTime();
                        progress("Downloading Miss Minutes' brain: " + done * 100 / MODEL_BYTES + "%");
                    }
                }
            }
        }
        if (Files.size(file) != MODEL_BYTES) {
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
