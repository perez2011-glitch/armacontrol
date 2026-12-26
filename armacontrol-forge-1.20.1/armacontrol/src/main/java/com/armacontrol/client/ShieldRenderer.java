package com.armacontrol.client;

import com.armacontrol.Config;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.ICurioRenderer;

public class ShieldRenderer implements ICurioRenderer {
    @Override
    public <T extends LivingEntity, M extends EntityModel<T>> void render(ItemStack stack, SlotContext slot,
            PoseStack pose, RenderLayerParent<T, M> parent, MultiBufferSource buffer, int light,
            float limbSwing, float limbSwingAmount, float partialTicks, float age, float yaw, float pitch) {
        if (!slot.identifier().equals("back") || !(parent.getModel() instanceof HumanoidModel<?> model)) return;
        pose.pushPose();
        model.body.translateAndRotate(pose);
        pose.translate(0.0, Config.SHIELD_Y.get(), Config.SHIELD_Z.get());
        pose.mulPose(Axis.XP.rotationDegrees(180));
        float s = Config.SHIELD_SCALE.get().floatValue();
        pose.scale(s, s, s);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, Config.SHIELD_VIEW.get(), light,
                OverlayTexture.NO_OVERLAY, pose, buffer, slot.entity().level(), 0);
        pose.popPose();
    }
}
