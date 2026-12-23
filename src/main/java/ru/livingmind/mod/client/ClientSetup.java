package ru.livingmind.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import ru.livingmind.mod.CompanionEntity;
import ru.livingmind.mod.LivingMindMod;

/** Компаньон выглядит как игрок (стандартный скин Стива). */
@Mod.EventBusSubscriber(modid = LivingMindMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private static final ResourceLocation SKIN = new ResourceLocation("minecraft", "textures/entity/player/wide/steve.png");

    private static final class Renderer extends HumanoidMobRenderer<CompanionEntity, PlayerModel<CompanionEntity>> {
        Renderer(EntityRendererProvider.Context context) {
            super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
            addLayer(new HumanoidArmorLayer<>(this,
                    new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                    new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
                    context.getModelManager()));
        }

        @Override
        public void render(CompanionEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            model.crouching = entity.isCrouching();
            super.render(entity, yaw, partial, pose, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(CompanionEntity entity) { return SKIN; }
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LivingMindMod.COMPANION.get(), Renderer::new);
    }
}
