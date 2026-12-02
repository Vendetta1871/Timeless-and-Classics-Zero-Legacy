package com.tacz.guns.legacy.network;

import com.tacz.guns.GunMod;
import com.tacz.guns.api.item.IGun;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.SPacketSetSlot;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * 1.12.2 addition: sends the gun in the main hand to its holder in the same tick its NBT changes (bullet in the
 * barrel, ammo count, fire mode...).
 * <p>
 * The client predicts shots, bolts and reloads from the gun item it holds, so it relies on every server-side change
 * of that item reaching it within a tick, as the vanilla container sync does on Forge. Spigot-based servers
 * (CatServer, Mohist, ...) skip NBT-only changes in {@code Container#detectAndSendChanges} and compare the NBT only
 * every {@code item-dirty-ticks} (20 by default): the client then kept a round in the barrel for up to a second after
 * a manual action gun fired, fired shots the server rejected and started the bolt late.
 */
@Mod.EventBusSubscriber(modid = GunMod.MOD_ID)
public final class HeldGunSync {
    private static final Map<EntityPlayerMP, Snapshot> LAST = new WeakHashMap<>();

    private HeldGunSync() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof EntityPlayerMP player)) {
            return;
        }
        ItemStack stack = player.getHeldItemMainhand();
        if (!(stack.getItem() instanceof IGun)) {
            LAST.remove(player);
            return;
        }
        int slot = player.inventory.currentItem;
        NBTTagCompound tag = stack.getTagCompound();
        Snapshot last = LAST.get(player);
        if (last != null && last.slot == slot && Objects.equals(last.tag, tag)) {
            return;
        }
        LAST.put(player, new Snapshot(slot, tag == null ? null : tag.copy()));
        // a newly selected gun is synced by the usual slot change; only later changes of the same gun are pushed
        if (last != null && last.slot == slot) {
            // window id -2: the player inventory slot itself, whatever container is open
            player.connection.sendPacket(new SPacketSetSlot(-2, slot, stack.copy()));
        }
    }

    private static final class Snapshot {
        private final int slot;
        @Nullable
        private final NBTTagCompound tag;

        private Snapshot(int slot, @Nullable NBTTagCompound tag) {
            this.slot = slot;
            this.tag = tag;
        }
    }
}
