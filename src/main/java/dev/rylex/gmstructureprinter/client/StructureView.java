package dev.rylex.gmstructureprinter.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Vec3i;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

record StructureView(
        StructureMesh mesh,
        float yaw,
        float pitch,
        float scale,
        int x0,
        int y0,
        int x1,
        int y1,
        @Nullable ScreenRectangle scissorArea)
        implements PictureInPictureRenderState {
    @Override
    public ScreenRectangle bounds() {
        return PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea);
    }

    static final class Renderer extends PictureInPictureRenderer<StructureView> {
        Renderer(MultiBufferSource.BufferSource buffers) {
            super(buffers);
        }

        @Override
        public Class<StructureView> getRenderStateClass() {
            return StructureView.class;
        }

        @Override
        protected float getTranslateY(int height, int guiScale) {
            return height / 2F;
        }

        @Override
        protected void renderToTexture(StructureView view, PoseStack pose) {
            Minecraft minecraft = Minecraft.getInstance();
            Vec3i size = view.mesh.size();
            pose.scale(1, -1, -1);
            pose.mulPose(Axis.XP.rotationDegrees(view.pitch));
            pose.mulPose(Axis.YP.rotationDegrees(view.yaw));
            pose.translate(-size.getX() / 2F, -size.getY() / 2F, -size.getZ() / 2F);
            view.mesh.drawBlocks(
                    new Matrix4f(RenderSystem.getModelViewMatrix())
                            .mul(pose.last().pose()),
                    new Vector3f(),
                    1);
            minecraft.gameRenderer.getLighting().setupFor(Lighting.Entry.LEVEL);
            FeatureRenderDispatcher features = minecraft.gameRenderer.getFeatureRenderDispatcher();
            view.mesh.submitBlockEntities(pose, features.getSubmitNodeStorage(), new CameraRenderState());
            features.renderAllFeatures();
        }

        @Override
        protected String getTextureLabel() {
            return "structure printer preview";
        }
    }
}
