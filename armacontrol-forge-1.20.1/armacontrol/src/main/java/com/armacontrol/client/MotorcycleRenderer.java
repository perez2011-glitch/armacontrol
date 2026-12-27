package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import com.armacontrol.vehicles.Motorcycle;
import com.armacontrol.vehicles.Vehicles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Modelos hechos con cajas. Medidas en píxeles (16 = 1 bloque); el frente es +Z. */
public class MotorcycleRenderer extends EntityRenderer<Motorcycle> {
    private static final ResourceLocation WHITE =
            new ResourceLocation(ArmaControl.MODID, "textures/entity/white.png");

    private static final int TIRE = 0x1B1B1D, CHROME = 0xC9CDD3, STEEL = 0x55595F, LEATHER = 0x5A3A22,
            OLIVE = 0x4E5B31, DARK_OLIVE = 0x39431F, BLACK = 0x121214, WHITE_PAINT = 0xEDEDED,
            LIGHT = 0xFFF2B0, RED = 0xB4231F;

    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Register {
        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(Vehicles.CAP_BIKE.get(), MotorcycleRenderer::new);
            e.registerEntityRenderer(Vehicles.CHOPPER.get(), MotorcycleRenderer::new);
        }
    }

    public MotorcycleRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.7F;
    }

    @Override
    public ResourceLocation getTextureLocation(Motorcycle bike) {
        return WHITE;
    }

    @Override
    public void render(Motorcycle bike, float yaw, float partial, PoseStack pose, MultiBufferSource buffers,
            int light) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, bike.yRotO, bike.getYRot())));
        float spin = bike.walkAnimation.position(partial) * 90;
        if (bike.getType() == Vehicles.CHOPPER.get()) chopper(pose, out, light, spin);
        else military(pose, out, light, spin);
        pose.popPose();
        super.render(bike, yaw, partial, pose, buffers, light);
    }

    // Moto militar de los años 40, verde con estrella
    private void military(PoseStack p, VertexConsumer o, int l, float spin) {
        wheel(p, o, l, 6, 13, 6, 3.5F, spin);
        wheel(p, o, l, 6, -12, 6, 3.5F, spin);
        box(p, o, l, -3, 4, -6, 3, 9, 5, STEEL);            // motor
        box(p, o, l, -4, 5, -3, 4, 8, 2, CHROME);           // cilindros
        box(p, o, l, -3, 9, -2, 3, 14, 8, OLIVE);           // tanque
        box(p, o, l, -2.5F, 9, -10, 2.5F, 11, -2, DARK_OLIVE);
        box(p, o, l, -2.5F, 11, -9, 2.5F, 13, -2, LEATHER); // asiento
        box(p, o, l, -3, 12, -18, 3, 14, -8, OLIVE);        // guardabarros trasero
        box(p, o, l, -2.5F, 13, 9, 2.5F, 14.5F, 17, OLIVE); // guardabarros delantero
        for (int side : new int[] {-1, 1}) {
            box(p, o, l, side * 3, 7, -17, side * 6, 12, -9, LEATHER);    // alforjas
            box(p, o, l, side * 2, 6, 12, side * 3, 19, 13.5F, DARK_OLIVE); // horquilla
            box(p, o, l, side * 2.5F, 3, -16, side * 3.5F, 4.5F, -4, STEEL); // escape
            star(p, o, l, side * 3.1F, 11.5F, 3);
        }
        box(p, o, l, -9, 18, 9, 9, 19.5F, 10.5F, STEEL);    // manubrio
        box(p, o, l, -9.5F, 17.8F, 8.8F, -7, 19.7F, 10.7F, BLACK);
        box(p, o, l, 7, 17.8F, 8.8F, 9.5F, 19.7F, 10.7F, BLACK);
        box(p, o, l, -2.5F, 14.5F, 11, 2.5F, 18, 15, DARK_OLIVE);
        box(p, o, l, -2, 15, 15, 2, 17.5F, 15.6F, LIGHT);   // faro
        box(p, o, l, -1.5F, 12, -18.6F, 1.5F, 13.5F, -18, RED);
        box(p, o, l, -2.5F, 9, -18.4F, 2.5F, 11.5F, -18, WHITE_PAINT); // placa
    }

    private void star(PoseStack p, VertexConsumer o, int l, float x, float y, float z) {
        box(p, o, l, x - 0.1F, y - 0.5F, z - 2.5F, x + 0.1F, y + 0.5F, z + 2.5F, WHITE_PAINT);
        box(p, o, l, x - 0.12F, y + 0.5F, z - 0.5F, x + 0.12F, y + 2, z + 0.5F, WHITE_PAINT);
        box(p, o, l, x - 0.11F, y - 2, z - 1.7F, x + 0.11F, y - 0.5F, z - 0.6F, WHITE_PAINT);
        box(p, o, l, x - 0.11F, y - 2, z + 0.6F, x + 0.11F, y - 0.5F, z + 1.7F, WHITE_PAINT);
    }

    // Chopper: horquilla larga, manubrio alto, motor en V y mucho cromo
    private void chopper(PoseStack p, VertexConsumer o, int l, float spin) {
        wheel(p, o, l, 6, 19, 6, 2.2F, spin);   // delantera fina y adelantada
        wheel(p, o, l, 6.5F, -12, 6.5F, 5, spin); // trasera ancha
        box(p, o, l, -2, 3, -9, 2, 5, 7, BLACK);            // chasis
        box(p, o, l, -3, 4, -4, 3, 7, 4, CHROME);           // cárter
        for (int tilt : new int[] {-22, 22}) {              // motor en V
            p.pushPose();
            p.translate(0, 6 / 16.0, 0);
            p.mulPose(Axis.XP.rotationDegrees(tilt));
            for (int i = 0; i < 4; i++) box(p, o, l, -3, i * 1.6F, -1.8F, 3, i * 1.6F + 1, 1.8F, STEEL);
            box(p, o, l, -2.5F, 6.4F, -2, 2.5F, 8, 2, CHROME);
            p.popPose();
        }
        box(p, o, l, -3, 12, 0, 3, 15.5F, 10, BLACK);       // tanque de lágrima
        box(p, o, l, -2, 15.5F, 2, 2, 16.5F, 8, BLACK);
        box(p, o, l, -0.6F, 16.5F, 3, 0.6F, 16.9F, 7, CHROME);
        box(p, o, l, -3, 9, -8, 3, 11, -1, LEATHER);        // asiento bajo
        box(p, o, l, -2, 11, -10, 2, 14, -8, LEATHER);
        box(p, o, l, -3.5F, 13, -18, 3.5F, 14.5F, -10, BLACK); // guardabarros
        for (int side : new int[] {-1, 1}) {
            box(p, o, l, side * 1.5F, 14, -16, side * 2.5F, 26, -15, CHROME); // respaldo
            // Horquilla larga inclinada desde el eje delantero
            p.pushPose();
            p.translate(0, 6 / 16.0, 19 / 16.0);
            p.mulPose(Axis.XP.rotationDegrees(-38));
            box(p, o, l, side * 1.4F, 0, -0.6F, side * 2.4F, 17, 0.6F, CHROME);
            p.popPose();
            box(p, o, l, side * 4.5F, 18, 7.5F, side * 5.5F, 27, 8.5F, CHROME); // manubrio alto
            box(p, o, l, side * 4.3F, 26, 7.3F, side * 9, 27.5F, 8.7F, BLACK);
            box(p, o, l, side * 3, 4, -19, side * 4.5F, 5.5F, 2, CHROME);       // escapes
        }
        box(p, o, l, -5.5F, 18, 7.5F, 5.5F, 19, 8.5F, CHROME);
        box(p, o, l, -2, 17, 8.5F, 2, 21, 12, CHROME);
        box(p, o, l, -1.4F, 17.6F, 12, 1.4F, 20.4F, 12.5F, LIGHT);
        box(p, o, l, -1.5F, 14.5F, -18.2F, 1.5F, 16, -17, RED);
    }

    // Rueda: dos cuadrados girados 45° forman un octágono; el centro muestra los radios
    private void wheel(PoseStack p, VertexConsumer o, int l, float y, float z, float r, float width, float spin) {
        float w = width / 2, side = r * 0.82F, hub = r * 0.55F;
        p.pushPose();
        p.translate(0, y / 16.0, z / 16.0);
        p.mulPose(Axis.XP.rotationDegrees(spin));
        for (int i = 0; i < 2; i++) {
            box(p, o, l, -w, -side, -side, w, side, side, TIRE);
            p.mulPose(Axis.XP.rotationDegrees(45));
        }
        box(p, o, l, -w - 0.2F, -hub, -hub, w + 0.2F, hub, hub, STEEL);
        box(p, o, l, -w - 0.3F, -hub, -0.4F, w + 0.3F, hub, 0.4F, CHROME);
        box(p, o, l, -w - 0.3F, -0.4F, -hub, w + 0.3F, 0.4F, hub, CHROME);
        p.popPose();
    }

    private void box(PoseStack p, VertexConsumer o, int light, float x1, float y1, float z1,
            float x2, float y2, float z2, int color) {
        float a = Math.min(x1, x2) / 16, b = y1 / 16, c = z1 / 16;
        float d = Math.max(x1, x2) / 16, e = y2 / 16, f = z2 / 16;
        quad(p, o, light, color, 0, -1, 0, a, b, c, d, b, c, d, b, f, a, b, f);
        quad(p, o, light, color, 0, 1, 0, a, e, c, a, e, f, d, e, f, d, e, c);
        quad(p, o, light, color, 0, 0, -1, a, b, c, a, e, c, d, e, c, d, b, c);
        quad(p, o, light, color, 0, 0, 1, a, b, f, d, b, f, d, e, f, a, e, f);
        quad(p, o, light, color, -1, 0, 0, a, b, c, a, b, f, a, e, f, a, e, c);
        quad(p, o, light, color, 1, 0, 0, d, b, c, d, e, c, d, e, f, d, b, f);
    }

    private void quad(PoseStack p, VertexConsumer o, int light, int color, float nx, float ny, float nz,
            float... v) {
        Matrix4f matrix = p.last().pose();
        Matrix3f normal = p.last().normal();
        for (int i = 0; i < 12; i += 3) {
            o.vertex(matrix, v[i], v[i + 1], v[i + 2])
                    .color((color >> 16) & 255, (color >> 8) & 255, color & 255, 255)
                    .uv(0.5F, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                    .normal(normal, nx, ny, nz).endVertex();
        }
    }
}
