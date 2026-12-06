package com.tacz.guns.legacy.debug;

import com.tacz.guns.GunMod;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.item.IGun;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

/**
 * Autotest only ({@code TACZ_AUTOTEST_INPUT}): counts and logs every fired shot on each logical side, so a client
 * firing shots the server never fires shows up in the log (also on a dedicated dev server started with the same
 * environment variable).
 */
@Mod.EventBusSubscriber(modid = GunMod.MOD_ID)
public final class DevShotLog {
    private static final boolean ENABLED = System.getenv("TACZ_AUTOTEST_INPUT") != null;
    static volatile int clientShots;
    static volatile int serverShots;

    private DevShotLog() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onFire(GunFireEvent event) {
        if (!ENABLED || event.isCanceled()) {
            return;
        }
        ItemStack gun = event.getGunItemStack();
        IGun iGun = IGun.getIGunOrNull(gun);
        String ammo = iGun == null ? "-" : iGun.getCurrentAmmoCount(gun) + (iGun.hasBulletInBarrel(gun) ? "+1" : "+0");
        int count = event.getLogicalSide() == Side.CLIENT ? ++clientShots : ++serverShots;
        Object bolt = iGun == null ? null : com.tacz.guns.api.TimelessAPI.getCommonGunIndex(iGun.getGunId(gun)).map(i -> i.getGunData().getBolt()).orElse(null);
        GunMod.LOGGER.info("[dev] shot: {} #{} ammo={} bolt={} nbt={} time={}", event.getLogicalSide(), count, ammo, bolt, gun.getTagCompound(), System.currentTimeMillis() % 100000);
    }
}
