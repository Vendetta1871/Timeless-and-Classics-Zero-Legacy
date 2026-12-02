package com.tacz.guns.legacy.network;

import com.tacz.guns.GunMod;
import com.tacz.guns.network.NetworkHandler;
import com.tacz.guns.network.message.ServerMessageSyncBaseTimestamp;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.entity.player.EntityPlayerMP;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 1.12.2 addition: sends {@link ServerMessageSyncBaseTimestamp} and checks the round trip of the client's reply.
 * <p>
 * The client takes its base timestamp when the sync arrives, the server when the reply arrives, so the two bases
 * differ by the reply's travel time, and shots are accepted only within +-300 ms of the server's clock. Spigot-based
 * servers (CatServer, ...) hold mod channel packets for several seconds while a player logs in: the bases then
 * ended up seconds apart and the first shot of every session failed with {@code NETWORK_FAIL}. A reply that took
 * longer than that window is not trusted and the sync is repeated, up to {@link #MAX_RETRIES} times in a row.
 */
public final class BaseTimestampSync {
    private static final long MAX_ROUND_TRIP_MILLIS = 300;
    private static final int MAX_RETRIES = 5;
    private static final Map<EntityPlayerMP, long[]> PENDING = new WeakHashMap<>();

    private BaseTimestampSync() {
    }

    /** Starts a new sync (a join, or a shot whose timestamp was out of the window). */
    public static void send(EntityPlayerMP player) {
        send(player, 0);
    }

    private static void send(EntityPlayerMP player, int retries) {
        synchronized (PENDING) {
            PENDING.put(player, new long[]{GunTime.nowMillis(), retries});
        }
        NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ServerMessageSyncBaseTimestamp());
    }

    /**
     * Called on the server thread with the client's reply.
     *
     * @param receivedTimestamp when the reply arrived ({@link GunTime#nowMillis()})
     */
    public static void onReply(EntityPlayerMP player, long receivedTimestamp) {
        long[] pending;
        synchronized (PENDING) {
            pending = PENDING.remove(player);
        }
        if (pending == null) {
            return;
        }
        long roundTrip = receivedTimestamp - pending[0];
        if (roundTrip > MAX_ROUND_TRIP_MILLIS && pending[1] < MAX_RETRIES) {
            GunMod.LOGGER.debug("Base timestamp sync of {} took {} ms, syncing again", player.getName(), roundTrip);
            send(player, (int) pending[1] + 1);
        }
    }
}
