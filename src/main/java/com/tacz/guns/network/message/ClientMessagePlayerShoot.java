package com.tacz.guns.network.message;

import com.tacz.guns.GunMod;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.legacy.network.FriendlyByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import com.tacz.guns.legacy.network.NetworkEvent;

import java.util.function.Supplier;

public class ClientMessagePlayerShoot {
    // 1.12.2: dev-only rejection log (TACZ_AUTOTEST_INPUT), like DevShotLog.ENABLED. The client keeps its shot
    // prediction even when the server declines it, so declines must be visible in the autotest log.
    private static final boolean DEV_REJECT_LOG = System.getenv("TACZ_AUTOTEST_INPUT") != null;
    /**
     * 1.12.2: sentinel timestamp sent when the client's base timestamp is unset (the join sync never arrived
     * or was lost while the client world was loading). Sending the absolute clock value instead would be
     * rejected with NETWORK_FAIL without the server learning why; the sentinel makes the server re-sync the
     * base and decline the shot on purpose.
     */
    public static final long SYNC_REQUEST_TIMESTAMP = Long.MIN_VALUE;
    /**
     * 这里的 timestamp 应该是基于 base timestamp 的相对值
     */
    private long timestamp;
    private float chargeProgress;

    public ClientMessagePlayerShoot() {
    }

    public ClientMessagePlayerShoot(long timestamp) {
        this(timestamp, 0f);
    }

    public ClientMessagePlayerShoot(long timestamp, float chargeProgress) {
        this.timestamp = timestamp;
        this.chargeProgress = chargeProgress;
    }

    public static void encode(ClientMessagePlayerShoot message, FriendlyByteBuf buf) {
        buf.writeLong(message.timestamp);
        buf.writeFloat(message.chargeProgress);
    }

    public static ClientMessagePlayerShoot decode(FriendlyByteBuf buf) {
        return new ClientMessagePlayerShoot(buf.readLong(), buf.readFloat());
    }

    public static void handle(ClientMessagePlayerShoot message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        if (context.getDirection().getReceptionSide().isServer()) {
            context.enqueueWork(() -> {
                EntityPlayerMP entity = context.getSender();
                if (entity == null) {
                    return;
                }
                ShootResult result = IGunOperator.fromLivingEntity(entity).shoot(() -> entity.rotationPitch, () -> entity.rotationYaw, message.timestamp, message.chargeProgress);
                // 1.12.2: the client prediction does not learn about a declined shot (it already plays the fire
                // effect), so log every rejection with its reason for the autotest comparison of both sides.
                if (result != ShootResult.SUCCESS && DEV_REJECT_LOG) {
                    GunMod.LOGGER.info("[dev] reject: shot {} player={} timestamp={}", result, entity.getName(), message.timestamp);
                }
            });
        }
        context.setPacketHandled(true);
    }
}
