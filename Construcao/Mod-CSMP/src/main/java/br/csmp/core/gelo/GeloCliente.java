package br.csmp.core.gelo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/** Animacao do Cristal de Gelo: a mao avanca para o centro (abaixo da mira) e treme com o sopro. */
public final class GeloCliente implements IClientItemExtensions {
    private static boolean usando(LivingEntity quem, InteractionHand mao) {
        return quem.isUsingItem() && quem.getUsedItemHand() == mao;
    }

    @Override
    public HumanoidModel.ArmPose getArmPose(LivingEntity quem, InteractionHand mao, ItemStack pilha) {
        // em terceira pessoa os bracos apontam para onde ele olha
        return usando(quem, mao) ? HumanoidModel.ArmPose.BOW_AND_ARROW : null;
    }

    @Override
    public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer jogador, HumanoidArm braco, ItemStack pilha,
            float parcial, float guardar, float golpe) {
        if (!jogador.isUsingItem()) return false;
        HumanoidArm usado = jogador.getUsedItemHand() == InteractionHand.MAIN_HAND
                ? jogador.getMainArm() : jogador.getMainArm().getOpposite();
        if (braco != usado) return false;

        int lado = braco == HumanoidArm.RIGHT ? 1 : -1;
        float t = jogador.getTicksUsingItem() + parcial;
        float p = Mth.clamp(t / CristalDeGeloItem.CARGA, 0.0F, 1.0F);
        p = p * p * (3.0F - 2.0F * p);
        float soprando = t > CristalDeGeloItem.CARGA ? 1.0F : 0.0F;
        float tremorX = Mth.sin(t * 2.3F) * 0.006F * soprando;
        float tremorY = Mth.cos(t * 3.1F) * 0.006F * soprando;
        float recuo = soprando * Math.max(0.0F, 1.0F - (t - CristalDeGeloItem.CARGA) / 5.0F);

        pose.translate(lado * (0.56F - 0.22F * p) + tremorX, -0.52F + guardar * -0.6F + 0.08F * p + tremorY,
                -0.72F - 0.16F * p + recuo * 0.12F);
        pose.mulPose(Axis.YP.rotationDegrees(lado * 10.0F * p));
        pose.mulPose(Axis.XP.rotationDegrees(-14.0F * p + recuo * 10.0F));
        pose.mulPose(Axis.ZP.rotationDegrees(lado * -8.0F * p));
        return true;
    }
}
