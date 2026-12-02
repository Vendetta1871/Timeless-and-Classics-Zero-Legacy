package com.tacz.guns.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.client.gameplay.*;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.12.2: {@code LocalPlayer} is {@link EntityPlayerSP}; {@code tick} is {@code onUpdate}, {@code aiStep} is
 * {@code onLivingUpdate} and {@code respawn} is {@code respawnPlayer}.
 */
@SuppressWarnings("ALL")
@Mixin(EntityPlayerSP.class)
public abstract class LocalPlayerMixin implements IClientPlayerGunOperator {
    private final @Unique EntityPlayerSP tac$player = (EntityPlayerSP) (Object) this;
    private final @Unique LocalPlayerDataHolder tac$data = new LocalPlayerDataHolder(tac$player);
    private final @Unique LocalPlayerAim tac$aim = new LocalPlayerAim(tac$data, tac$player);
    private final @Unique LocalPlayerCrawl tac$crawl = new LocalPlayerCrawl(tac$player);
    private final @Unique LocalPlayerBolt tac$bolt = new LocalPlayerBolt(tac$data, tac$player);
    private final @Unique LocalPlayerDraw tac$draw = new LocalPlayerDraw(tac$data, tac$player);
    private final @Unique LocalPlayerFireSelect tac$fireSelect = new LocalPlayerFireSelect(tac$data, tac$player);
    private final @Unique LocalPlayerMelee tac$melee = new LocalPlayerMelee(tac$data, tac$player);
    private final @Unique LocalPlayerInspect tac$inspect = new LocalPlayerInspect(tac$data, tac$player);
    private final @Unique LocalPlayerReload tac$reload = new LocalPlayerReload(tac$data, tac$player);
    private final @Unique LocalPlayerUnload tac$unload = new LocalPlayerUnload(tac$data, tac$player);
    private final @Unique LocalPlayerShoot tac$shoot = new LocalPlayerShoot(tac$data, tac$player);
    private final @Unique LocalPlayerSprint tac$sprint = new LocalPlayerSprint(tac$data, tac$player);

    @Unique
    @Override
    public ShootResult shoot() {
        if (tac$data.isTimedStateLocked()) {
            return ShootResult.COOL_DOWN;
        }
        tac$data.autoReloadSuppressed = false;
        tac$reload.cancelReload();
        return tac$shoot.shoot();
    }

    @Unique
    @Override
    public void draw(ItemStack lastItem) {
        tac$draw.draw(lastItem);
    }

    @Unique
    @Override
    public void bolt() {
        tac$bolt.bolt();
    }

    @Unique
    @Override
    public void reload() {
        if (tac$data.isTimedStateLocked()) {
            return;
        }
        tac$data.autoReloadSuppressed = false;
        tac$reload.reload();
    }

    @Unique
    @Override
    public void unloadAmmo() {
        tac$unload.unloadAmmo();
    }

    @Unique
    @Override
    public void inspect() {
        tac$inspect.inspect();
    }

    @Override
    public void fireSelect() {
        tac$fireSelect.fireSelect();
    }

    @Override
    public void melee() {
        tac$melee.melee();
    }

    @Override
    public void aim(boolean isAim) {
        tac$aim.aim(isAim);
    }

    @Override
    public boolean isCrawl() {
        return tac$crawl.isCrawling();
    }

    @Override
    public LocalPlayerDataHolder getDataHolder() {
        return tac$data;
    }

    @Override
    public void crawl(boolean isCrawl) {
        tac$crawl.crawl(isCrawl);
    }

    @Unique
    @Override
    public float getClientAimingProgress(float partialTicks) {
        return tac$aim.getClientAimingProgress(partialTicks);
    }

    @Unique
    @Override
    public long getClientShootCoolDown() {
        return tac$shoot.getClientShootCoolDown();
    }

    @Inject(method = "onUpdate()V", at = @At("HEAD"))
    public void onTickClientSide(CallbackInfo ci) {
        EntityPlayerSP player = (EntityPlayerSP) (Object) this;
        if (player.world.isRemote) {
            tac$aim.tickAimingProgress();
            tac$crawl.tickCrawl();
            tac$data.tickStateLock();
            tac$bolt.tickAutoBolt();
            player.setSprinting(tac$sprint.getProcessedSprintStatus(player.isSprinting()));
        }
    }

    @WrapOperation(method = "onLivingUpdate()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/EntityPlayerSP;setSprinting(Z)V"))
    public void swapSprintStatus(EntityPlayerSP player, boolean sprinting, Operation<Void> original) {
        if (sprinting) { // 用原始的输入尝试打断换弹
            tac$reload.cancelReload();
        }
        original.call(player, tac$sprint.getProcessedSprintStatus(sprinting));
    }

    /**
     * 1.12.2: other mods start the sprint outside the vanilla {@code setSprinting} calls of {@code onLivingUpdate}
     * wrapped above (AquaAcrobatics calls {@code startSprinting()} from its own {@code onLivingUpdate} injection), so
     * aiming, reloading or holding the trigger did not stop the sprint. Every attempt to start sprinting goes through
     * the same check here.
     */
    @ModifyVariable(method = "setSprinting(Z)V", at = @At("HEAD"), argsOnly = true)
    public boolean tac$processSprint(boolean sprinting) {
        return sprinting && tac$sprint.getProcessedSprintStatus(true);
    }

    @Inject(method = "respawnPlayer()V", at = @At("RETURN"))
    public void onRespawn(CallbackInfo ci) {
        tac$data.reset();
        draw(ItemStack.EMPTY);
    }

    @Override
    public boolean isAim() {
        return tac$aim.isAim();
    }

    @Override
    public void resetDraw() {
        tac$draw.readyToDraw = false;
    }

    @Override
    public boolean isReadyToDraw() {
        return tac$draw.readyToDraw;
    }

    @Override
    public boolean chargeShoot(boolean isCharge) {
        if (tac$data.isTimedStateLocked()) {
            return false;
        }
        if (isCharge) {
            tac$data.autoReloadSuppressed = false;
        }
        boolean canShoot = tac$shoot.chargeShoot(isCharge);
        if (isCharge && !canShoot) {
            // 蓄力检查拒绝开火时仍响应装弹中断；允许开火时由 shoot() 处理。
            tac$reload.cancelReload();
        }
        return canShoot;
    }

    @Override
    public float getChargeProgress() {
        return tac$data.chargeProgress;
    }

    @Override
    public boolean isCharging() {
        return tac$data.isCharging;
    }
}
