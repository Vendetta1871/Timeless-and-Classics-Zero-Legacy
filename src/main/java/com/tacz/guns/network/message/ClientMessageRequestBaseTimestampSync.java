package com.tacz.guns.network.message;

import com.tacz.guns.GunMod;
import com.tacz.guns.legacy.network.BaseTimestampSync;
import com.tacz.guns.legacy.network.FriendlyByteBuf;
import com.tacz.guns.legacy.network.NetworkEvent;
import net.minecraft.entity.player.EntityPlayerMP;

import java.util.function.Supplier;

/**
 * 1.12.2 addition: the client asks for a fresh {@link ServerMessageSyncBaseTimestamp}. Sent when the local
 * player (re)joins the client world with its base timestamp still unset, because the join sync is sent while
 * the server logs the player in and Spigot-based servers (CatServer, ...) can hold or lose it, leaving the
 * client unable to send a valid shot timestamp.
 */
public class ClientMessageRequestBaseTimestampSync {
    // 1.12.2: dev-only log (TACZ_AUTOTEST_INPUT), same gate as the shot/bolt rejection logs.
    private static final boolean DEV_LOG = System.getenv("TACZ_AUTOTEST_INPUT") != null;

    public ClientMessageRequestBaseTimestampSync() { }

    public static void encode(ClientMessageRequestBaseTimestampSync message, FriendlyByteBuf buf) { }

    public static ClientMessageRequestBaseTimestampSync decode(FriendlyByteBuf buf) {
        return new ClientMessageRequestBaseTimestampSync();
    }

    public static void handle(ClientMessageRequestBaseTimestampSync message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        if (context.getDirection().getReceptionSide().isServer()) {
            context.enqueueWork(() -> {
                EntityPlayerMP entity = context.getSender();
                if (entity == null) {
                    return;
                }
                if (DEV_LOG) {
                    GunMod.LOGGER.info("[dev] timesync: server received base timestamp sync request from {}", entity.getName());
                }
                BaseTimestampSync.send(entity);
            });
        }
        context.setPacketHandled(true);
    }
}