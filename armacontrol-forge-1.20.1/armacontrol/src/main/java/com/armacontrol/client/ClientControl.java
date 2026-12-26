package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import com.armacontrol.Config;
import com.armacontrol.Network;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT)
public class ClientControl {
    private static int weaponId = -1, silent;
    private static Marker camera;
    private static CameraType oldType;
    private static Vec3 target;
    private static boolean shiftReleased;

    public static void start(int id) {
        weaponId = id;
        silent = 0;
        target = null;
        shiftReleased = false;
    }

    public static void stop() {
        Minecraft mc = Minecraft.getInstance();
        if (camera != null) {
            if (mc.player != null) mc.setCameraEntity(mc.player);
            if (oldType != null) mc.options.setCameraType(oldType);
        }
        camera = null;
        weaponId = -1;
        target = null;
    }

    public static void position(int id, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (id == weaponId) { target = new Vec3(x, y, z); silent = 0; }
        else {
            Entity e = mc.level.getEntity(id); // arma de otro jugador
            if (e != null) e.setPos(x, y, z);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (weaponId < 0) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) { stop(); return; }
        // El cuerpo se queda quieto mientras diriges el arma
        p.xxa = 0;
        p.zza = 0;
        p.setJumping(false);
        p.setSprinting(false);

        Entity w = mc.level.getEntity(weaponId);
        if (e.phase == TickEvent.Phase.START) return;
        if (++silent > 40) { stop(); return; }
        if (w == null) return;

        if (camera == null) {
            camera = new Marker(EntityType.MARKER, mc.level);
            camera.setPos(w.getX(), w.getY(), w.getZ());
            oldType = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.setCameraEntity(camera);
        }
        if (target != null) {
            w.xo = w.xOld = w.getX();
            w.yo = w.yOld = w.getY();
            w.zo = w.zOld = w.getZ();
            w.setPos(target.x, target.y, target.z);
        }
        boolean shift = mc.options.keyShift.isDown();
        if (!shift) shiftReleased = true;
        // Agacharse otra vez suelta el control
        Network.CHANNEL.sendToServer(new Network.Steer(p.getYRot(), p.getXRot(), shift && shiftReleased));
    }

    @SubscribeEvent
    public static void render(TickEvent.RenderTickEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.phase != TickEvent.Phase.START || camera == null || mc.player == null || mc.level == null) return;
        Entity w = mc.level.getEntity(weaponId);
        if (w == null) return;
        float pt = e.renderTickTime;
        Vec3 center = w.getPosition(pt).add(0, w.getBbHeight() / 2, 0);
        Vec3 look = mc.player.getViewVector(pt);
        Vec3 want = center.subtract(look.scale(Config.CAMERA.get())).add(0, 0.6, 0);
        HitResult hit = mc.level.clip(new ClipContext(center, want,
                ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, camera));
        if (hit.getType() != HitResult.Type.MISS)
            want = center.add(hit.getLocation().subtract(center).scale(0.85));
        camera.setPos(want.x, want.y, want.z);
        camera.setYRot(mc.player.getViewYRot(pt));
        camera.setXRot(mc.player.getViewXRot(pt));
        camera.setOldPosAndRot();
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent e) {
        if (camera != null) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void click(InputEvent.InteractionKeyMappingTriggered e) {
        if (camera != null) {
            e.setSwingHand(false);
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        stop();
    }
}
