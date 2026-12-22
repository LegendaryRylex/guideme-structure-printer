package dev.rylex.gmstructureprinter.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import dev.rylex.gmstructureprinter.print.BlockDataSupport;
import dev.rylex.gmstructureprinter.print.Cell;
import dev.rylex.gmstructureprinter.print.PrintPlan;
import guideme.scene.level.GuidebookLevel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

public final class StructureMesh implements AutoCloseable {
    private static final int MAX_BLOCK_ENTITIES = 128;

    private final Vec3i size;
    private final List<BlockEntity> blockEntities = new ArrayList<>();

    @Nullable
    private VertexBuffer buffer;

    public StructureMesh(PrintPlan plan) {
        size = plan.size();
        GuidebookLevel level = new GuidebookLevel(Minecraft.getInstance().level.registryAccess());
        List<Cell> cells = new ArrayList<>();
        plan.units().forEach(unit -> cells.addAll(unit.cells()));
        for (Cell cell : cells) {
            level.setBlock(cell.pos(), cell.state(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            BlockDataSupport support =
                    BlockDataSupport.Registry.find(cell.state().getBlock());
            BlockEntity blockEntity = level.getBlockEntity(cell.pos());
            if (support != null && blockEntity != null) {
                support.apply(blockEntity, cell.parts(), null);
            }
            if (blockEntity != null && blockEntities.size() < MAX_BLOCK_ENTITIES) {
                blockEntities.add(blockEntity);
            }
        }
        for (Cell cell : cells) {
            level.prepareLighting(cell.pos());
            BlockDataSupport support =
                    BlockDataSupport.Registry.find(cell.state().getBlock());
            BlockEntity blockEntity = level.getBlockEntity(cell.pos());
            if (support != null && blockEntity != null) {
                support.joinPreview(blockEntity);
            }
        }
        build(level, cells);
    }

    public Vec3i size() {
        return size;
    }

    private void build(GuidebookLevel level, List<Cell> cells) {
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        RandomSource random = RandomSource.create();
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE)) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            VertexConsumer bright = new FullBright(builder);
            PoseStack pose = new PoseStack();
            for (Cell cell : cells) {
                BlockPos pos = cell.pos();
                BlockState state = level.getBlockState(pos);
                if (state.getRenderShape() != RenderShape.MODEL) {
                    continue;
                }
                pose.pushPose();
                pose.translate(pos.getX(), pos.getY(), pos.getZ());
                try {
                    BakedModel model = dispatcher.getBlockModel(state);
                    BlockEntity blockEntity = level.getBlockEntity(pos);
                    ModelData own = blockEntity == null ? ModelData.EMPTY : blockEntity.getModelData();
                    ModelData data = model.getModelData(level, pos, state, own);
                    random.setSeed(state.getSeed(pos));
                    for (RenderType type : model.getRenderTypes(state, random, data)) {
                        dispatcher.renderBatched(state, pos, level, pose, bright, true, random, data, type);
                    }
                } catch (RuntimeException e) {
                    GuideMeStructurePrinter.LOGGER.debug("Could not preview {}", state, e);
                }
                pose.popPose();
            }
            MeshData mesh = builder.build();
            if (mesh != null) {
                buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind();
                buffer.upload(mesh);
                VertexBuffer.unbind();
            }
        }
    }

    public void drawBlocks(Matrix4f modelView, Matrix4f projection, float alpha) {
        if (buffer == null) {
            return;
        }
        RenderSystem.setShader(GameRenderer::getRendertypeCutoutShader);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.setShaderColor(1, 1, 1, alpha);
        ShaderInstance shader = RenderSystem.getShader();
        if (shader.CHUNK_OFFSET != null) {
            shader.CHUNK_OFFSET.set(0F, 0F, 0F);
        }
        buffer.bind();
        buffer.drawWithShader(modelView, projection, shader);
        VertexBuffer.unbind();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        Minecraft.getInstance().gameRenderer.lightTexture().turnOffLightLayer();
    }

    public void drawBlockEntities(PoseStack pose, MultiBufferSource buffers) {
        var dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        for (BlockEntity blockEntity : blockEntities) {
            BlockEntityRenderer<BlockEntity> renderer = dispatcher.getRenderer(blockEntity);
            if (renderer == null) {
                continue;
            }
            BlockPos pos = blockEntity.getBlockPos();
            pose.pushPose();
            pose.translate(pos.getX(), pos.getY(), pos.getZ());
            try {
                renderer.render(blockEntity, 0, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            } catch (RuntimeException e) {
                GuideMeStructurePrinter.LOGGER.debug("Could not preview {}", blockEntity, e);
            }
            pose.popPose();
        }
    }

    @Override
    public void close() {
        if (buffer != null) {
            buffer.close();
            buffer = null;
        }
    }

    private record FullBright(VertexConsumer inner) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            inner.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            inner.setColor(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            inner.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            inner.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            inner.setUv2(240, 240);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            inner.setNormal(x, y, z);
            return this;
        }
    }
}
