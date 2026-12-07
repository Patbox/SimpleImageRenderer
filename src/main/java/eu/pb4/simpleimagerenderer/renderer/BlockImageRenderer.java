package eu.pb4.simpleimagerenderer.renderer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import eu.pb4.simpleimagerenderer.util.renderregion.SingleBlockRenderRegion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.Optional;
import java.util.OptionalDouble;

public class BlockImageRenderer extends AbstractImageRenderer<BlockState> {
    private final BlockState state;
    private final SingleBlockRenderRegion pseudoRegion;
    private final BlockModelRenderState blockModelRenderState;
    private final FluidRenderer fluidRenderer;
    private TextureTarget fluidTarget;

    public BlockImageRenderer(Minecraft minecraft, int width, int height, BlockState state) {
        super(minecraft, width, height);
        this.state = state;
        this.pseudoRegion = new SingleBlockRenderRegion(this.minecraft.level, state);
        var blockModelResolver = new BlockModelResolver(minecraft.getModelManager());

        this.blockModelRenderState = new BlockModelRenderState();
        blockModelResolver.update(this.blockModelRenderState, state, BlockDisplayContext.create());
        this.fluidRenderer = new FluidRenderer(this.minecraft.getModelManager().getFluidStateModelSet());
    }

    @Override
    public void setupTexture(int width, int height) {
        super.setupTexture(width, height);
    }

    @Override
    public void close() {
        super.close();
        if (this.fluidTarget != null) {
            this.fluidTarget.destroyBuffers();
        }
    }

    @Override
    protected void renderInner(RenderConsumer<BlockState> targetConsumer, boolean preview) {
        try (var frame = this.featureRenderDispatcher.prepareFrame(this.submitNodeStorage);
             var renderPass = RenderSystem.getDevice()
                     .createCommandEncoder()
                     .createRenderPass(() -> "image", RenderPassLayouts.COLOR_DEPTH, this.renderTarget.getColorTextureView(), Optional.empty(), this.renderTarget.getDepthTextureView(), OptionalDouble.empty())
        ) {
            var poseStack = new PoseStack();
            poseStack.pushPose();

            this.multiplyPoseStack(poseStack);
            poseStack.translate(-width / 2f, width / 2f, -width / 2f);

            poseStack.scale(width, -width, width);
            var light = this.lightingType.getEntry(Lighting.Entry.LEVEL);
            minecraft.gameRenderer.lighting().setupFor(light);
            if (light == Lighting.Entry.LEVEL) {
                poseStack.last().normal().scale(1, -1, 1);
            }


            this.blockModelRenderState.submit(poseStack, this.submitNodeStorage, 0, OverlayTexture.NO_OVERLAY, 0);

            if (!this.state.getFluidState().isEmpty()) {
                var fluid = this.state.getFluidState();

                this.submitNodeStorage.submitCustomGeometry(poseStack, RenderTypes.translucentMovingBlock(), (pose, buffer) -> {
                    this.fluidRenderer.tesselate(this.pseudoRegion, BlockPos.ZERO, (layer, x, y, z, quad, tintColor, brightness, lightCoords) -> {
                        Vector3fc normalVec = quad.direction().getUnitVec3f();
                        Matrix4f matrix = pose.pose();
                        Vector3f normal = pose.transformNormal(normalVec, new Vector3f());

                        for (int vertex = 0; vertex < 4; ++vertex) {
                            Vector3fc position = quad.position(vertex);
                            long packedUv = quad.packedUV(vertex);
                            int vertexColor = ARGB.scaleRGB(tintColor, brightness);
                            Vector3f pos = matrix.transformPosition(position, new Vector3f());
                            float u = UVPair.unpackU(packedUv);
                            float v = UVPair.unpackV(packedUv);
                            buffer.addVertex(pos.x() + x, pos.y() + y, pos.z() + z, vertexColor, u, v, OverlayTexture.NO_OVERLAY, lightCoords, normal.x(), normal.y(), normal.z());
                        }
                    }, this.state, fluid);
                });
            }

            FeatureRenderDispatcher.renderAllFeatures(renderPass, frame);
        }

        targetConsumer.rendered(this.renderTarget, this.state, -1);
    }

    @Override
    public Component getTitle() {
        return this.state.getBlock().getName();
    }
}
