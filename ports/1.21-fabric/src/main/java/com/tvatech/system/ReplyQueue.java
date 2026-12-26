package com.tvatech.system;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Lines waiting a moment before they are spoken.
 *
 * <p>The game tells mods about a chat message before it shows it, so an
 * instant answer would land above its own question.</p>
 */
final class ReplyQueue {

    /** A quarter of a second: chat messages are signed and sent off-thread. */
    static final int DELAY = 5;

    private record Reply(UUID who, String line, long due) {}

    private final Queue<Reply> replies = new ArrayDeque<>();
    private long now;

    void add(UUID who, String line) {
        replies.add(new Reply(who, line, now + DELAY));
    }

    boolean waiting(UUID who) {
        return replies.stream().anyMatch(reply -> reply.who().equals(who));
    }

    void drop(UUID who) {
        replies.removeIf(reply -> reply.who().equals(who));
    }

    void tick(BiConsumer<UUID, String> speaker) {
        now++;
        while (!replies.isEmpty() && replies.peek().due() <= now) {
            Reply reply = replies.remove();
            speaker.accept(reply.who(), reply.line());
        }
    }
}
