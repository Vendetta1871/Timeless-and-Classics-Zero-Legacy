package com.tacz.guns.network.message;

import com.tacz.guns.GunMod;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import com.tacz.guns.network.NetworkHandler;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import com.tacz.guns.legacy.network.FriendlyByteBuf;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import com.tacz.guns.legacy.network.NetworkEvent;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.MarkerManager;

import java.util.function.Supplier;

public class ServerMessageSyncBaseTimestamp {
    private static final Marker MARKER = MarkerManager.getMarker("SYNC_BASE_TIMESTAMP");
    // 1.12.2: dev-only log (TACZ_AUTOTEST_INPUT), same gate as the shot/bolt rejection logs.
    private static final boolean DEV_LOG = System.getenv("TACZ_AUTOTEST_INPUT") != null;

    /**
     * 1.12.2: the id of this sync, assigned by {@link com.tacz.guns.legacy.network.BaseTimestampSync} and echoed
     * back by {@link ClientMessageSyncBaseTimestamp}: several syncs can be in flight at once (join sync, the
     * client request, re-sync after NETWORK_FAIL, round-trip retries) and a reply must not be paired with the
     * wrong send.
     */
    public final int syncId;

    public ServerMessageSyncBaseTimestamp(int syncId) {
        this.syncId = syncId;
    }

    public static void encode(ServerMessageSyncBaseTimestamp message, FriendlyByteBuf buf) {
        buf.writeInt(message.syncId);
    }

    public static ServerMessageSyncBaseTimestamp decode(FriendlyByteBuf buf) {
        return new ServerMessageSyncBaseTimestamp(buf.readInt());
    }

    public static void handle(ServerMessageSyncBaseTimestamp message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        if (context.getDirection().getReceptionSide().isClient()) {
            // 1.12.2: the client clock (GunTime.nowMillis() reads PausedClientAnimationClock.logicalNanos) only
            // advances on the main thread, in ClientAnimationClockTicker#onRenderTick. Capturing it on the netty
            // thread reads a stale value while the main thread is busy loading the world after login, and the
            // reply is sent from the netty thread immediately, so the server sets its base from the real arrival
            // time and the two bases end up seconds apart. Capture and reply together in the main-thread task.
            context.enqueueWork(() -> updateBaseTimestamp(message.syncId));
        }
        context.setPacketHandled(true);
    }

    @SideOnly(Side.CLIENT)
    private static void updateBaseTimestamp(int syncId) {
        EntityPlayerSP player = Minecraft.getMinecraft().player;
        if (player == null) {
            // 1.12.2: the world is still loading (or already gone): no capture, no reply. The base stays unset
            // and RefreshClonePlayerDataEvent requests a fresh sync once the local player joins the world.
            if (DEV_LOG) {
                GunMod.LOGGER.info("[dev] timesync: client sync {} not applied, no player yet", syncId);
            }
            return;
        }
        LocalPlayerDataHolder dataHolder = IClientPlayerGunOperator.fromLocalPlayer(player).getDataHolder();
        dataHolder.clientBaseTimestamp = GunTime.nowMillis();
        if (DEV_LOG) {
            GunMod.LOGGER.info("[dev] timesync: client applied syncId={} base={}", syncId, dataHolder.clientBaseTimestamp);
        } else {
            GunMod.LOGGER.debug(MARKER, "Update client base timestamp: {}", dataHolder.clientBaseTimestamp);
        }
        // 1.12.2: the SimpleChannel shim has no reply(); this handler only runs on the client, so reply = send to
        // the server, with the same syncId, from the main thread right where the base was captured.
        NetworkHandler.CHANNEL.sendToServer(new ClientMessageSyncBaseTimestamp(syncId));
    }
}
