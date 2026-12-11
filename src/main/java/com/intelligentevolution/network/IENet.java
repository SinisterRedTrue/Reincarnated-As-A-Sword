package com.intelligentevolution.network;

import com.intelligentevolution.registry.IEAttachments;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Every server → client packet of the mod goes through here, so three rules hold in one place:
 * <ul>
 *   <li><b>Who sees it:</b> {@link #sees} — same level, within range, and inside the chunks that client has loaded,
 *       so players outside render distance never get effects for things they cannot see.</li>
 *   <li><b>Channel check:</b> connections that did not negotiate the payload (GameTest mock players, a client
 *       mid-handshake) are skipped instead of throwing.</li>
 *   <li><b>Byte accounting</b> (off by default; {@code /ie net stats}, GameTests): encoded payload size per
 *       recipient, uncompressed, plus the custom-payload header.</li>
 * </ul>
 * Client → server payloads are rate limited with {@link #allowInput}.
 */
public final class IENet {
    /** Count bytes per recipient. */
    public static volatile boolean accounting;
    /** GameTests only: mock players (no channel) have no chunk view, so count them as if every chunk were loaded. */
    public static boolean ignoreChunkView;

    private static final Map<CustomPacketPayload.Type<?>, StreamCodec<? super RegistryFriendlyByteBuf, ?>> CODECS = new HashMap<>();
    private static final Map<UUID, Totals> TOTALS = new LinkedHashMap<>();

    /** Bytes and packets sent to one player since the last {@link #resetStats}, by payload id. */
    public static final class Totals {
        public long bytes, packets;
        public final Map<String, long[]> byType = new LinkedHashMap<>();

        void add(String type, int size) {
            bytes += size;
            packets++;
            long[] t = byType.computeIfAbsent(type, k -> new long[2]);
            t[0] += size;
            t[1]++;
        }
    }

    static <T extends CustomPacketPayload> void codec(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        CODECS.put(type, codec);
    }

    public static boolean canReceive(ServerPlayer p, CustomPacketPayload.Type<?> type) {
        return p.connection != null && p.connection.hasChannel(type);
    }

    /** Sends to one player (counted when accounting is on, skipped if their connection lacks the channel). */
    public static void send(ServerPlayer p, CustomPacketPayload payload) {
        if (accounting) record(p, payload.type().id().toString(), size(p.registryAccess(), payload));
        if (canReceive(p, payload.type())) PacketDistributor.sendToPlayer(p, payload);
    }

    /** True if {@code pos} in {@code level} is within {@code range} of {@code p} and inside the chunks p's client has loaded. */
    public static boolean sees(ServerPlayer p, ServerLevel level, Vec3 pos, double range) {
        if (p.level() != level || p.isRemoved() || p.distanceToSqr(pos) > range * range) return false;
        // Mock players never receive anything; under accounting they count as a client with every chunk loaded.
        if (ignoreChunkView && !canReceive(p, VfxEventPayload.TYPE)) return true;
        return inView(p.getChunkTrackingView(), pos);
    }

    /** True if the chunk containing {@code pos} is in {@code view} (the chunks a client has loaded). */
    public static boolean inView(net.minecraft.server.level.ChunkTrackingView view, Vec3 pos) {
        return view.contains(SectionPos.blockToSectionCoord(pos.x), SectionPos.blockToSectionCoord(pos.z));
    }

    /** Sends to everyone who {@link #sees} {@code pos}, and always to {@code involved} (if in the level). */
    public static void sendNear(ServerLevel level, Vec3 pos, double range, CustomPacketPayload payload, @Nullable ServerPlayer... involved) {
        for (ServerPlayer p : level.players()) {
            boolean always = false;
            if (involved != null) for (ServerPlayer i : involved) if (i == p) always = true;
            if (always || sees(p, level, pos, range)) send(p, payload);
        }
    }

    /**
     * The radius clients can see entities in: the server view distance in blocks, at least 2 chunks (the GameTest
     * server reports 0; real servers never go below 2).
     */
    public static double viewRange(ServerLevel level) {
        return Math.max(2, level.getServer().getPlayerList().getViewDistance()) * 16.0;
    }

    /** Counts an attachment sync or other packet that NeoForge sends for us. */
    public static <T> void recordSync(ServerPlayer p, String type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T value) {
        if (!accounting) return;
        record(p, type, encodedSize(p.registryAccess(), codec, value) + 2 + "neoforge:sync_attachments".length() + 8);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static int size(RegistryAccess access, CustomPacketPayload payload) {
        StreamCodec codec = CODECS.get(payload.type());
        if (codec == null) return 0;
        // packet id (1) + payload id string (length prefix + chars)
        return encodedSize(access, codec, payload) + 2 + payload.type().id().toString().length();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int encodedSize(RegistryAccess access, StreamCodec codec, Object value) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
        try {
            codec.encode(buf, value);
            return buf.readableBytes();
        } finally {
            buf.release();
        }
    }

    private static synchronized void record(ServerPlayer p, String type, int size) {
        TOTALS.computeIfAbsent(p.getUUID(), k -> new Totals()).add(type, size);
    }

    public static synchronized @Nullable Totals totals(UUID player) {
        return TOTALS.get(player);
    }

    public static synchronized Map<UUID, Totals> allTotals() {
        return new LinkedHashMap<>(TOTALS);
    }

    public static synchronized void resetStats() {
        TOTALS.clear();
    }

    // ------------------------------------------------------------------ input rate limit

    /** Input channels a client can send on, each with its own budget. */
    public enum Input {
        ATTACK(8, 0.5), ABILITY(6, 0.35), CRYSTAL(8, 0.5), MENU(8, 0.25);

        final int burst;
        final double perTick;

        Input(int burst, double perTick) {
            this.burst = burst;
            this.perTick = perTick;
        }
    }

    /** Runtime token buckets of one player (attachment, not saved). */
    public static final class InputBudget {
        final double[] tokens = new double[Input.values().length];
        final long[] lastTick = new long[Input.values().length];
        int dropped;

        public InputBudget() {
            for (Input i : Input.values()) tokens[i.ordinal()] = i.burst;
        }

        public int dropped() {
            return dropped;
        }
    }

    /**
     * True if the player may send one more {@code input} now (token bucket: {@code burst} at once, refilled at
     * {@code perTick}, i.e. 10/s for attacks). Real play stays far below; floods are dropped silently.
     */
    public static boolean allowInput(ServerPlayer player, Input input) {
        InputBudget b = player.getData(IEAttachments.INPUT_BUDGET);
        int i = input.ordinal();
        long now = player.serverLevel().getGameTime();
        long last = b.lastTick[i];
        if (last != 0 && now > last) b.tokens[i] = Math.min(input.burst, b.tokens[i] + (now - last) * input.perTick);
        b.lastTick[i] = now;
        if (b.tokens[i] >= 1.0) {
            b.tokens[i] -= 1.0;
            return true;
        }
        b.dropped++;
        return false;
    }

    private IENet() {}
}
