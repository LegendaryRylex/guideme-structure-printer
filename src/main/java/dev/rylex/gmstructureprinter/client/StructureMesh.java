package dev.rylex.gmstructureprinter.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import dev.rylex.gmstructureprinter.print.BlockDataSupport;
import dev.rylex.gmstructureprinter.print.Cell;
import dev.rylex.gmstructureprinter.print.PrintPlan;
import guideme.scene.level.GuidebookLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

public final class StructureMesh implements AutoCloseable {
    static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.BLOCK_SNIPPET)
            .withLocation(GuideMeStructurePrinter.id("pipeline/structure"))
            .withShaderDefine("ALPHA_CUTOUT", 0.1F)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .build();

    private static final int MAX_BLOCK_ENTITIES = 128;

    private final Vec3i size;
    private final List<BlockEntity> blockEntities = new ArrayList<>();

    private @Nullable GpuBuffer buffer;

    private int indexCount;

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
        Minecraft minecraft = Minecraft.getInstance();
        ModelBlockRenderer renderer =
                new ModelBlockRenderer(minecraft.options.ambientOcclusion().get(), true, minecraft.getBlockColors());
        BlockStateModelSet models = minecraft.getModelManager().getBlockStateModelSet();
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE)) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            BlockQuadOutput output = (x, y, z, quad, instance) -> {
                instance.setLightCoords(LightCoordsUtil.FULL_BRIGHT);
                builder.putBlockBakedQuad(x, y, z, quad, instance);
            };
            for (Cell cell : cells) {
                BlockPos pos = cell.pos();
                BlockState state = level.getBlockState(pos);
                if (state.getRenderShape() != RenderShape.MODEL) {
                    continue;
                }
                try {
                    renderer.tesselateBlock(
                            output,
                            pos.getX(),
                            pos.getY(),
                            pos.getZ(),
                            level,
                            pos,
                            state,
                            models.get(state),
                            state.getSeed(pos));
                } catch (RuntimeException e) {
                    GuideMeStructurePrinter.LOGGER.debug("Could not preview {}", state, e);
                }
            }
            try (MeshData mesh = builder.build()) {
                if (mesh != null) {
                    indexCount = mesh.drawState().indexCount();
                    buffer = RenderSystem.getDevice()
                            .createBuffer(() -> "Structure printer mesh", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
                }
            }
        }
    }

    /** The offset is added in the shader before the matrix, so that fog is measured from the camera. */
    public void drawBlocks(Matrix4fc modelView, Vector3fc offset, float alpha) {
        if (buffer == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
                .writeTransform(modelView, new Vector4f(1, 1, 1, alpha), offset, new Matrix4f());
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        GpuBuffer indexBuffer = indices.getBuffer(indexCount);
        AbstractTexture atlas = minecraft.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
        RenderTarget target = minecraft.getMainRenderTarget();
        GpuTextureView color = RenderSystem.outputColorTextureOverride != null
                ? RenderSystem.outputColorTextureOverride
                : target.getColorTextureView();
        GpuTextureView depth = RenderSystem.outputDepthTextureOverride != null
                ? RenderSystem.outputDepthTextureOverride
                : target.getDepthTextureView();
        try (RenderPass pass = RenderSystem.getDevice()
                .createCommandEncoder()
                .createRenderPass(
                        () -> "Structure printer preview", color, OptionalInt.empty(), depth, OptionalDouble.empty())) {
            pass.setPipeline(PIPELINE);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transforms);
            pass.bindTexture("Sampler0", atlas.getTextureView(), atlas.getSampler());
            pass.bindTexture(
                    "Sampler2",
                    minecraft.gameRenderer.lightmap(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setVertexBuffer(0, buffer);
            pass.setIndexBuffer(indexBuffer, indices.type());
            pass.drawIndexed(0, 0, indexCount, 1);
        }
    }

    public void submitBlockEntities(PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        for (BlockEntity blockEntity : blockEntities) {
            BlockPos pos = blockEntity.getBlockPos();
            pose.pushPose();
            pose.translate(pos.getX(), pos.getY(), pos.getZ());
            try {
                submit(blockEntity, pose, collector, camera);
            } catch (RuntimeException e) {
                GuideMeStructurePrinter.LOGGER.debug("Could not preview {}", blockEntity, e);
            }
            pose.popPose();
        }
    }

    private static <S extends BlockEntityRenderState> void submit(
            BlockEntity blockEntity, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        BlockEntityRenderer<BlockEntity, S> renderer =
                Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(blockEntity);
        if (renderer == null) {
            return;
        }
        S state = renderer.createRenderState();
        renderer.extractRenderState(blockEntity, state, 0, Vec3.ZERO, null);
        state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        renderer.submit(state, pose, collector, camera);
    }

    @Override
    public void close() {
        if (buffer != null) {
            buffer.close();
            buffer = null;
        }
    }
}
