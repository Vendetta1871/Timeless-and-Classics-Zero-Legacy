package com.tacz.guns.client.gameplay;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.statemachine.AnimationStateMachine;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.animation.statemachine.GunAnimationConstant;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import com.tacz.guns.client.sound.SoundPlayManager;
import com.tacz.guns.network.NetworkHandler;
import com.tacz.guns.network.message.ClientMessagePlayerBoltGun;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.item.ItemStack;

import java.util.function.Predicate;

public class LocalPlayerBolt {
    /**
     * 1.12.2: the state lock held while a bolt request is in flight. Kept as a constant so {@link #tickAutoBolt()}
     * can recognise and release it when the server never confirms the bolt.
     */
    private static final Predicate<IGunOperator> BOLT_LOCKED_CONDITION = IGunOperator::getSynIsBolting;
    /** 1.12.2: how long the client waits for the server to confirm a bolt request before dropping the prediction. */
    private static final long BOLT_REQUEST_TIMEOUT_MILLIS = 500L;
    /** 1.12.2: when the last bolt request was sent to the server; -1 when no request was sent. */
    private long boltRequestTimestamp = -1L;
    private final LocalPlayerDataHolder data;
    private final EntityPlayerSP player;

    public LocalPlayerBolt(LocalPlayerDataHolder data, EntityPlayerSP player) {
        this.data = data;
        this.player = player;
    }

    public void bolt() {
        // 检查状态锁及蓄力状态
        if (data.clientStateLock || data.isCharging) {
            return;
        }
        if (data.isBolting) {
            return;
        }
        // 1.12.2: mirror the server's IS_DRAWING check with the client's own draw timestamp (the synced draw
        // cooldown is stale right after a draw). A request sent while the client is still drawing is ignored by
        // the server, which would leave the client waiting for a bolt that never starts.
        if (GunTime.nowMillis() - data.clientDrawTimestamp < 0) {
            return;
        }
        ItemStack mainHandItem = player.getHeldItemMainhand();
        if (!(mainHandItem.getItem() instanceof IGun iGun)) {
            return;
        }
        GunData gunData = TimelessAPI.getClientGunIndex(iGun.getGunId(mainHandItem)).map(ClientGunIndex::getGunData).orElse(null);
        if (gunData == null) {
            return;
        }

        TimelessAPI.getGunDisplay(mainHandItem).ifPresent(display -> {
            IGunOperator gunOperator = IGunOperator.fromLivingEntity(player);
            // 检查 bolt 类型是否是 manual action
            Bolt boltType = gunData.getBolt();
            // 是否为背包直读
            boolean useInventoryAmmo = iGun.useInventoryAmmo(mainHandItem);
            // 膛内是否有子弹
            boolean hasAmmoInBarrel = iGun.hasBulletInBarrel(mainHandItem) && boltType != Bolt.OPEN_BOLT;
            // 背包内是否还有子弹 (创造模式是否消耗背包备弹)
            boolean hasInventoryAmmo = iGun.hasInventoryAmmo(player, mainHandItem, gunOperator.needCheckAmmo());
            // 判断没有子弹的条件 (背包直读且包内没子弹 / 非背包直读且弹匣子弹数 < 1)
            boolean noAmmo = useInventoryAmmo && !hasInventoryAmmo ||
                    !useInventoryAmmo && iGun.getCurrentAmmoCount(mainHandItem) < 1;
            if (boltType != Bolt.MANUAL_ACTION) {
                return;
            }
            // 检查是否有弹药在枪膛内
            if (hasAmmoInBarrel) {
                return;
            }
            // 检查弹匣内是否有子弹
            if (noAmmo) {
                return;
            }
            // 锁上状态锁
            data.lockState(BOLT_LOCKED_CONDITION);
            data.isBolting = true;
            // 发包通知服务器
            NetworkHandler.CHANNEL.sendToServer(new ClientMessagePlayerBoltGun());
            // 1.12.2: remember when the request was sent; if the server does not confirm the bolt within
            // BOLT_REQUEST_TIMEOUT_MILLIS, tickAutoBolt() drops the prediction so the request can be resent.
            boltRequestTimestamp = GunTime.nowMillis();
            // 播放动画和音效
            AnimationStateMachine<?> animationStateMachine = display.getAnimationStateMachine();
            if (animationStateMachine != null) {
                SoundPlayManager.playBoltSound(player, display);
                animationStateMachine.trigger(GunAnimationConstant.INPUT_BOLT);
                if (gunData.isForceAimExitOnBolt()) {
                    IClientPlayerGunOperator.fromLocalPlayer(player).aim(false);
                }
            }
        });
    }

    public void tickAutoBolt() {
        ItemStack mainHandItem = player.getHeldItemMainhand();
        if (!(mainHandItem.getItem() instanceof IGun iGun)) {
            data.isBolting = false;
            return;
        }
        bolt();
        if (data.isBolting) {
            // 对于客户端来说，膛内弹药被填入的状态同步到客户端的瞬间，bolt 过程才算完全结束
            if (iGun.hasBulletInBarrel(mainHandItem)) {
                data.isBolting = false;
            } else if (!IGunOperator.fromLivingEntity(player).getSynIsBolting()
                    && GunTime.nowMillis() - boltRequestTimestamp > BOLT_REQUEST_TIMEOUT_MILLIS) {
                // 1.12.2: the barrel only fills while the server bolts, so when the server declined the request
                // (draw cooldown, shoot cooldown, ...) the client would stay in the bolting state forever. Drop the
                // unconfirmed prediction and release its state lock so bolt() resends the request on the next tick.
                data.isBolting = false;
                if (data.lockedCondition == BOLT_LOCKED_CONDITION) {
                    data.clientStateLock = false;
                    data.lockedCondition = null;
                }
            }
        }
    }
}
