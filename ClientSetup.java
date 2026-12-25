package ru.livingmind.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import ru.livingmind.mod.CompanionEntity;
import ru.livingmind.mod.LivingMindMod;

/** Внешний вид: собственный скин, поза руки с предметом, еда, приседание, броня. */
@Mod.EventBusSubscriber(modid = LivingMindMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private static final ResourceLocation SKIN = new ResourceLocation(LivingMindMod.ID, "textures/entity/eyron.png");

    private static final class EyronModel extends PlayerModel<CompanionEntity> {
        EyronModel(ModelPart root) { super(root, false); }

        @Override
        public void setupAnim(CompanionEntity e, float limbSwing, float limbAmount, float age, float headYaw, float headPitch) {
            super.setupAnim(e, limbSwing, limbAmount, age, headYaw, headPitch);
            if (e.isUsingItem() && e.getUseItem().isEdible()) {
                // В ванильной модели еда от третьего лица почти не видна: подносим руку ко рту
                rightArm.xRot = -1.35f + Mth.sin(age * 1.4f) * 0.12f;
                rightArm.yRot = -0.45f;
                rightSleeve.copyFrom(rightArm);
            }
        }
    }

    private static final class Renderer extends HumanoidMobRenderer<CompanionEntity, PlayerModel<CompanionEntity>> {
        Renderer(EntityRendererProvider.Context context) {
            super(context, new EyronModel(context.bakeLayer(ModelLayers.PLAYER)), 0.5f);
            addLayer(new HumanoidArmorLayer<>(this,
                    new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                    new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
                    context.getModelManager()));
        }

        @Override
        public void render(CompanionEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            model.crouching = entity.isCrouching();
            model.rightArmPose = entity.getMainHandItem().isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
            model.leftArmPose = entity.isBlocking() ? HumanoidModel.ArmPose.BLOCK
                    : entity.getOffhandItem().isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
            super.render(entity, yaw, partial, pose, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(CompanionEntity entity) { return SKIN; }
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LivingMindMod.COMPANION.get(), Renderer::new);
    }

    @SubscribeEvent
    public static void screens(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(LivingMindMod.MENU.get(), CompanionScreen::new));
    }
}
