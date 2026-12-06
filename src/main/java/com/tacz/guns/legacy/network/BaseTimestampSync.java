package com.tacz.guns.legacy.network;

import com.tacz.guns.GunMod;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.network.NetworkHandler;
import com.tacz.guns.network.message.ServerMessageSyncBaseTimestamp;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.entity.player.EntityPlayerMP;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 1.12.2 addition: sends {@link ServerMessageSyncBaseTimestamp} and checks the round trip of the client's reply.
 * <p>
 * The client takes its base timestamp when the sync arrives, the server when the reply arrives, so the two bases
 * differ by the reply's travel time, and shots are accepted only within +-300 ms of the server's clock. Spigot-based
 * servers (CatServer, ...) hold mod channel packets for several seconds while a player logs in: the bases then
 * ended up seconds apart and the first shot of every session failed with {@code NETWORK_FAIL}. A reply that took
 * longer than that window is not trusted and the sync is repeated, up to {@link #MAX_RETRIES} times in a row.
 * <p>
 * Every sync carries an id that the client echoes back in its reply: several syncs can be in flight at once (join
 * sync, the client request, re-sync after NETWORK_FAIL, round-trip retries) and a reply must only move the base of
 * the sync it belongs to, never of a newer one.
 */
public final class BaseTimestampSync {
    private static final long MAX_ROUND_TRIP_MILLIS = 300;
    private static final int MAX_RETRIES = 5;
    private static final Map<EntityPlayerMP, Pending> PENDING = new WeakHashMap<>();
    private static final AtomicInteger SYNC_IDS = new AtomicInteger();
    // 1.12.2: dev-only log (TACZ_AUTOTEST_INPUT), same gate as the shot/bolt rejection logs.
    private static final boolean DEV_LOG = System.getenv("TACZ_AUTOTEST_INPUT") != null;

    /** 1.12.2: the latest sync of one player: when it was sent, its retry count and its id. */
    private static final class Pending {
        private final long sentAt;
        private final int retries;
        private final int syncId;

        private Pending(long sentAt, int retries, int syncId) {
            this.sentAt = sentAt;
            this.retries = retries;
            this.syncId = syncId;
        }
    }

    private BaseTimestampSync() {
    }

    /** Starts a new sync (a join, or a shot whose timestamp was out of the window). */
    public static void send(EntityPlayerMP player) {
        send(player, 0);
    }

    private static void send(EntityPlayerMP player, int retries) {
        int syncId = SYNC_IDS.incrementAndGet();
        synchronized (PENDING) {
            PENDING.put(player, new Pending(GunTime.nowMillis(), retries, syncId));
        }
        if (DEV_LOG) {
            GunMod.LOGGER.info("[dev] timesync: server sent sync {} to {} retry={}", syncId, player.getName(), retries);
        }
        NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ServerMessageSyncBaseTimestamp(syncId));
    }

    /**
     * Called on the server thread with the client's reply. The base timestamp is set here, only when the reply
     * carries the id of the latest sync sent to this player; replies of older syncs are ignored.
     *
     * @param receivedTimestamp when the reply arrived ({@link GunTime#nowMillis()})
     * @param syncId            the id echoed back by the client
     * @return whether the reply was accepted and the base updated
     */
    public static boolean onReply(EntityPlayerMP player, long receivedTimestamp, int syncId) {
        Pending pending;
        synchronized (PENDING) {
            pending = PENDING.get(player);
            if (pending == null || pending.syncId != syncId) {
                // 1.12.2: a reply to an older sync (or none in flight): keep the pending entry so the reply of
                // the latest sync can still be accepted.
                if (DEV_LOG) {
                    GunMod.LOGGER.info("[dev] timesync: server ignored stale reply syncId={} from {} (latest={})",
                            syncId, player.getName(), pending == null ? -1 : pending.syncId);
                }
                return false;
            }
            PENDING.remove(player);
        }
        // 1.12.2: the new base comes from this reply only; log the round trip measured against the matching send.
        long roundTrip = receivedTimestamp - pending.sentAt;
        if (DEV_LOG) {
            GunMod.LOGGER.info("[dev] timesync: server accepted reply syncId={} from {} roundTrip={}ms", syncId, player.getName(), roundTrip);
        }
        IGunOperator.fromLivingEntity(player).getDataHolder().baseTimestamp = receivedTimestamp;
        if (roundTrip > MAX_ROUND_TRIP_MILLIS && pending.retries < MAX_RETRIES) {
            GunMod.LOGGER.debug("Base timestamp sync of {} took {} ms, syncing again", player.getName(), roundTrip);
            send(player, pending.retries + 1);
        }
        return true;
    }
}
