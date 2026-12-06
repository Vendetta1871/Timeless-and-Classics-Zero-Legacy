package com.tacz.guns.network.message;

import com.tacz.guns.GunMod;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.util.time.GunTime;
import com.tacz.guns.legacy.network.FriendlyByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import com.tacz.guns.legacy.network.NetworkEvent;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.MarkerManager;

import java.util.function.Supplier;

public class ClientMessageSyncBaseTimestamp {
    private static final Marker MARKER = MarkerManager.getMarker("SYNC_BASE_TIMESTAMP");

    /**
     * 1.12.2: the id of the sync this reply belongs to, echoed back by the client; the server only accepts the
     * reply of its latest sync ({@link com.tacz.guns.legacy.network.BaseTimestampSync#onReply}).
     */
    public final int syncId;

    public ClientMessageSyncBaseTimestamp(int syncId) {
        this.syncId = syncId;
    }

    public static void encode(ClientMessageSyncBaseTimestamp message, FriendlyByteBuf buf) {
        buf.writeInt(message.syncId);
    }

    public static ClientMessageSyncBaseTimestamp decode(FriendlyByteBuf buf) {
        return new ClientMessageSyncBaseTimestamp(buf.readInt());
    }

    public static void handle(ClientMessageSyncBaseTimestamp message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        if (context.getDirection().getReceptionSide().isServer()) {
            long timestamp = GunTime.nowMillis();
            context.enqueueWork(() -> {
                EntityPlayerMP entity = context.getSender();
                if (entity == null) {
                    return;
                }
                // 1.12.2: the base is set by onReply only when the reply matches the latest sync; assigning it
                // here unconditionally would move the base from replies of older syncs still in flight.
                boolean accepted = com.tacz.guns.legacy.network.BaseTimestampSync.onReply(entity, timestamp, message.syncId);
                if (accepted) {
                    GunMod.LOGGER.debug(MARKER, "Update server base timestamp: {}",
                            IGunOperator.fromLivingEntity(entity).getDataHolder().baseTimestamp);
                }
            });
        }
        context.setPacketHandled(true);
    }
}
