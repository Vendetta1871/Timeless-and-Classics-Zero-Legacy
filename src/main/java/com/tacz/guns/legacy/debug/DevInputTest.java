package com.tacz.guns.legacy.debug;

import com.tacz.guns.GunMod;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.gameplay.LocalPlayerSprint;
import com.tacz.guns.client.input.AimKey;
import com.tacz.guns.client.input.ShootKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.Display;

/**
 * TACZ_AUTOTEST_INPUT=&lt;scenario&gt;: gameplay driven through the real key bindings (forward, sprint, the TACZ aim
 * and shoot keys), logging the client state every tick ({@code [dev] input:} lines) and, on the integrated server,
 * the server player's state. Works on a remote server too ({@code TACZ_AUTOTEST_SERVER}); the server side then
 * logs its shots through {@link DevShotLog}.
 * <ul>
 * <li>{@code sprint}: run forward with the sprint key, then hold the aim key, then hold the shoot key while still
 * running; then release both and reload while running. Aiming, shooting and reloading must stop the sprint.</li>
 * <li>{@code bolt} (use a manual action gun, e.g. {@code TACZ_AUTOTEST_GUN=m700}): click the shoot key repeatedly;
 * every shot must be followed by a bolt, and the client may only fire when the server fires too.</li>
 * <li>{@code refit}: open the refit screen the way the refit key does and film every frame of the opening and the
 * closing transition ({@code refit_open_NN}, {@code refit_close_NN} screenshots, the frame time logged): the gun must
 * move smoothly, without disappearing or jumping.</li>
 * </ul>
 */
@SideOnly(Side.CLIENT)
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = GunMod.MOD_ID, value = Side.CLIENT)
public final class DevInputTest {
    private static final String SCENARIO = System.getenv("TACZ_AUTOTEST_INPUT");
    private static int tick;
    private static boolean wasBolting;
    private static boolean wasSprinting;

    private static String filmName;
    private static int filmFrames;
    private static long filmStart;

    private DevInputTest() {
    }

    private static void refit(Minecraft mc, int t) {
        if (t == 20) {
            GunMod.LOGGER.info("[dev] input: open the refit screen");
            mc.displayGuiScreen(new com.tacz.guns.client.gui.GunRefitScreen());
            film("refit_open", 40);
        } else if (t == 60) {
            GunMod.LOGGER.info("[dev] input: close the refit screen");
            mc.displayGuiScreen(null);
            film("refit_close", 30);
        } else if (t == 90) {
            finish(mc);
        }
    }

    private static void film(String name, int frames) {
        filmName = name;
        filmFrames = frames;
        filmStart = System.nanoTime();
    }

    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
    public static void onRenderTick(net.minecraftforge.fml.common.gameevent.TickEvent.RenderTickEvent event) {
        if (filmName == null || event.phase != net.minecraftforge.fml.common.gameevent.TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (filmFrames > 0) {
            // frames are kept in memory and written afterwards: saving each one stalls the next by ~65 ms
            String name = String.format("%s_%02d", filmName, FILM.size());
            FILM.add(net.minecraft.util.ScreenShotHelper.createScreenshot(mc.displayWidth, mc.displayHeight, mc.getFramebuffer()));
            FILM_NAMES.add(name);
            GunMod.LOGGER.info("[dev] input: frame {} at {} ms, opening progress {}", name, (System.nanoTime() - filmStart) / 1_000_000,
                    com.tacz.guns.client.animation.screen.RefitTransform.getOpeningProgress());
            filmFrames--;
            return;
        }
        java.io.File dir = new java.io.File(mc.gameDir, "screenshots");
        for (int i = 0; i < FILM.size(); i++) {
            try {
                javax.imageio.ImageIO.write(FILM.get(i), "png", new java.io.File(dir, "tacz_" + FILM_NAMES.get(i) + ".png"));
            } catch (java.io.IOException e) {
                GunMod.LOGGER.warn("[dev] input: failed to save a frame", e);
            }
        }
        FILM.clear();
        FILM_NAMES.clear();
        filmName = null;
    }

    private static final java.util.List<java.awt.image.BufferedImage> FILM = new java.util.ArrayList<>();
    private static final java.util.List<String> FILM_NAMES = new java.util.ArrayList<>();

    /**
     * @return true while the input test runs (it replaces the shooting sequence)
     */
    static boolean run(Minecraft mc) {
        if (SCENARIO == null) {
            return false;
        }
        int t = tick++;
        if (t == 0) {
            GunMod.LOGGER.info("[dev] input: scenario {} inGameHasFocus={} displayActive={}", SCENARIO, mc.inGameHasFocus, Display.isActive());
            if (!mc.inGameHasFocus) {
                mc.setIngameFocus();
            }
        }
        switch (SCENARIO) {
            case "sprint" -> sprint(mc, t);
            case "bolt" -> bolt(mc, t);
            case "refit" -> refit(mc, t);
            default -> {
                GunMod.LOGGER.warn("[dev] input: unknown scenario {}", SCENARIO);
                mc.shutdown();
            }
        }
        return true;
    }

    private static void sprint(Minecraft mc, int t) {
        if (t == 10) {
            GunMod.LOGGER.info("[dev] input: forward + sprint");
            press(mc.gameSettings.keyBindForward, true);
            press(mc.gameSettings.keyBindSprint, true);
        } else if (t == 40) {
            GunMod.LOGGER.info("[dev] input: aim");
            press(AimKey.AIM_KEY, true);
        } else if (t == 60) {
            GunMod.LOGGER.info("[dev] input: shoot");
            press(ShootKey.SHOOT_KEY, true);
        } else if (t == 75) {
            // the reporter's case: the aim released while the trigger stays held
            GunMod.LOGGER.info("[dev] input: release aim, keep shooting");
            press(AimKey.AIM_KEY, false);
        } else if (t == 95) {
            GunMod.LOGGER.info("[dev] input: release shoot");
            press(ShootKey.SHOOT_KEY, false);
        } else if (t == 115) {
            GunMod.LOGGER.info("[dev] input: reload");
            IClientPlayerGunOperator.fromLocalPlayer(mc.player).reload();
        } else if (t == 200) {
            press(mc.gameSettings.keyBindForward, false);
            press(mc.gameSettings.keyBindSprint, false);
            finish(mc);
            return;
        }
        if (t >= 10) {
            logState(mc, t);
        }
    }

    private static void bolt(Minecraft mc, int t) {
        if (t >= 10 && t < 250) {
            // click: press for 2 ticks, release for 3
            int phase = (t - 10) % 5;
            press(ShootKey.SHOOT_KEY, phase < 2);
        } else if (t == 250) {
            press(ShootKey.SHOOT_KEY, false);
        } else if (t == 290) {
            finish(mc);
            return;
        }
        if (t >= 10) {
            logState(mc, t);
        }
    }

    private static void finish(Minecraft mc) {
        GunMod.LOGGER.info("[dev] input: done, client shots {} server shots {}", DevShotLog.clientShots, DevShotLog.serverShots);
        if (System.getenv("TACZ_AUTOTEST_STAY") == null) {
            mc.shutdown();
        }
    }

    private static void press(KeyBinding key, boolean down) {
        KeyBinding.setKeyBindState(key.getKeyCode(), down);
        if (key == AimKey.AIM_KEY && !com.tacz.guns.config.client.KeyConfig.HOLD_TO_AIM.get()) {
            // toggle aim: the press event toggles it (setKeyBindState fires no input event)
            AimKey.onAimPress();
        }
    }

    private static void logState(Minecraft mc, int t) {
        EntityLivingBase player = mc.player;
        IGunOperator operator = IGunOperator.fromLivingEntity(player);
        IClientPlayerGunOperator client = IClientPlayerGunOperator.fromLocalPlayer(mc.player);
        double speed = Math.hypot(player.posX - player.prevPosX, player.posZ - player.prevPosZ);
        ItemStack gun = player.getHeldItemMainhand();
        IGun iGun = IGun.getIGunOrNull(gun);
        String ammo = iGun == null ? "-" : iGun.getCurrentAmmoCount(gun) + (iGun.hasBulletInBarrel(gun) ? "+1" : "+0");
        boolean bolting = client.getDataHolder().isBolting;
        GunMod.LOGGER.info("[dev] input: t={} client sprint={} speed={} moveAttr={} aim={} synAim={} sprintTime={} stopSprint={} reload={} ammo={} bolting={} synBolting={} lock={} shots={}",
                t, player.isSprinting(), String.format("%.3f", speed),
                String.format("%.4f", player.getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED).getAttributeValue()),
                client.isAim(), operator.getSynIsAiming(), String.format("%.2f", operator.getSynSprintTime()), LocalPlayerSprint.stopSprint,
                operator.getSynReloadState().getStateType(), ammo, bolting, operator.getSynIsBolting(), client.getDataHolder().clientStateLock,
                DevShotLog.clientShots);
        if (bolting != wasBolting || player.isSprinting() != wasSprinting) {
            GunMod.LOGGER.info("[dev] input: t={} change: bolting {} -> {}, sprint {} -> {}", t, wasBolting, bolting, wasSprinting, player.isSprinting());
            wasBolting = bolting;
            wasSprinting = player.isSprinting();
        }
        IntegratedServer server = mc.getIntegratedServer();
        if (server != null) {
            server.addScheduledTask(() -> {
                EntityPlayerMP sp = server.getPlayerList().getPlayerByUUID(mc.player.getUniqueID());
                if (sp == null) {
                    return;
                }
                IGunOperator so = IGunOperator.fromLivingEntity(sp);
                ItemStack sg = sp.getHeldItemMainhand();
                IGun si = IGun.getIGunOrNull(sg);
                String sammo = si == null ? "-" : si.getCurrentAmmoCount(sg) + (si.hasBulletInBarrel(sg) ? "+1" : "+0");
                GunMod.LOGGER.info("[dev] input: t={} server sprint={} moveAttr={} aim={} sprintTime={} reload={} ammo={} bolting={} shots={}",
                        t, sp.isSprinting(), String.format("%.4f", sp.getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED).getAttributeValue()),
                        so.getSynIsAiming(), String.format("%.2f", so.getSynSprintTime()), so.getSynReloadState().getStateType(), sammo,
                        so.getSynIsBolting(), DevShotLog.serverShots);
            });
        }
    }
}
