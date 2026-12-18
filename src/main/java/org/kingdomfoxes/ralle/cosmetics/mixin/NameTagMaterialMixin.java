package org.kingdomfoxes.ralle.cosmetics.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.NameTagFeatureRenderer;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.kingdomfoxes.ralle.RalleClient;
import org.kingdomfoxes.ralle.cosmetics.LiquidComponentTint;
import org.kingdomfoxes.ralle.cosmetics.NameplateRenderScope;
import org.kingdomfoxes.ralle.cosmetics.NameplateStyle;
import org.kingdomfoxes.ralle.cosmetics.WorldNameplateBounds;
import org.kingdomfoxes.ralle.cosmetics.WorldNameplateRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Shared final submission path used by both Minecraft and Wynntils replacement tags. */
@Mixin(NameTagFeatureRenderer.Storage.class)
abstract class NameTagMaterialMixin {
    @Shadow @Final List<SubmitNodeStorage.NameTagSubmit> nameTagSubmitsSeethrough;
    @Shadow @Final List<SubmitNodeStorage.NameTagSubmit> nameTagSubmitsNormal;
    @Unique private static final Logger ralle$logger = LoggerFactory.getLogger("RALLE/Nameplates");
    @Unique private static boolean ralle$reportedFailure;

    @WrapMethod(method = "add", require = 1)
    private void ralle$routeFinalLabel(PoseStack pose, Vec3 attachment, int y, Component label, boolean seeThrough,
                                       int light, double distance, CameraRenderState camera, Operation<Void> original) {
        var scope = NameplateRenderScope.current();
        if (scope == null || attachment == null || !scope.decorates(label)) {
            original.call(pose, attachment, y, label, seeThrough, light, distance, camera);
            return;
        }
        Component tinted;
        try {
            float seconds = RalleClient.context().cosmeticTextures().seconds(scope.style(), System.nanoTime());
            tinted = LiquidComponentTint.lettering(label, scope.ign(), scope.style(), seconds);
        } catch (RuntimeException failure) {
            ralle$warn(failure);
            original.call(pose, attachment, y, label, seeThrough, light, distance, camera);
            return;
        }
        // Even a replacement label now follows this route, exactly once, after material geometry.
        scope.submit(tinted, () -> scope.collector().order(1)
                .submitNameTag(pose, attachment, y, tinted, seeThrough, light, distance, camera));
    }

    @ModifyArg(method = "add", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SubmitNodeStorage$NameTagSubmit;<init>(Lorg/joml/Matrix4f;FFLnet/minecraft/network/chat/Component;IIID)V"),
            index = 6, require = 3)
    private int ralle$replaceVanillaBackground(Matrix4f pose, float x, float y, Component label,
                                              int light, int color, int background, double distance) {
        var scope = NameplateRenderScope.current();
        // Capture this in the deferred submissions, for both normal and see-through passes.
        // This runs after opacity hooks (including Wynntils); a later render callback has no scope.
        return scope != null && scope.submittingLabel() == label ? 0 : background;
    }

    @Inject(method = "add", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V", shift = At.Shift.BEFORE), require = 1)
    private void ralle$fitPlateToFinalPose(PoseStack pose, Vec3 attachment, int y, Component label, boolean seeThrough,
                                          int light, double distance, CameraRenderState camera, CallbackInfo ci) {
        var scope = NameplateRenderScope.current();
        if (scope == null || scope.submittingLabel() != label) return;
        try {
            var appearance = scope.appearance();
            var font = Minecraft.getInstance().font;
            var bounds = WorldNameplateBounds.measure(font, label, y);
            long now = System.nanoTime();
            var textures = RalleClient.context().cosmeticTextures();
            // Reserve the entire wave envelope so individual offsets never move the frame.
            if (scope.style().effect() == NameplateStyle.Effect.DESPITE) {
                bounds = new WorldNameplateBounds(bounds.left(), bounds.right(),
                        Math.min(bounds.top(), y - 4), Math.max(bounds.bottom(), y + 13));
            }
            if (LiquidComponentTint.custom(scope.style())) {
                float seconds = textures.seconds(scope.style(), now);
                var segments = LiquidComponentTint.outlinedSegments(label, scope.ign(), scope.style(), seconds);
                ralle$expandOutlinedSegments(this.nameTagSubmitsNormal, label, segments, font, false);
                if (seeThrough) ralle$expandOutlinedSegments(this.nameTagSubmitsSeethrough, label, segments, font, true);
            }
            var texture = textures.texture(scope.style(), appearance.resolution(), now);
            // At this anchor vanilla has applied the final attachment, camera rotation and scale,
            // including Wynntils' scale hook. The plate and glyphs therefore share the same pose.
            WorldNameplateRenderer.submit(scope.collector().order(0), pose, texture, bounds, seeThrough, light,
                    scope.style().uMax(bounds.right() - bounds.left(), bounds.bottom() - bounds.top()));
        } catch (RuntimeException failure) {
            ralle$warn(failure);
        }
    }

    @Unique
    private static void ralle$expandOutlinedSegments(List<SubmitNodeStorage.NameTagSubmit> list, Component label,
                                                     List<LiquidComponentTint.WaveSegment> segments,
                                                     net.minecraft.client.gui.Font font, boolean seeThroughPass) {
        if (list.isEmpty()) return;
        var base = list.getLast();
        if (base.text() != label) return;
        list.removeLast();
        // Match BakedSheetGlyph's +0.03f shadow-to-glyph Z separation so 3D normal-pass outlines never Z-fight
        // with foreground glyphs, and emit all outlines before all text so neighbor outlines never clip a letter.
        Matrix4f outlinePose = base.pose();
        Matrix4f textPose = new Matrix4f(base.pose()).translate(0f, 0f, 0.03f);
        int alpha = base.color() >>> 24;
        int outlineColor = seeThroughPass && alpha > 0x2a
                ? ((Math.max(0x2a, alpha / 3) << 24) | (base.color() & 0xffffff))
                : base.color();

        float cursorX = base.x();
        for (var segment : segments) {
            if (segment.outline() != null) {
                float y = base.y() + segment.dy();
                for (float[] offset : LiquidComponentTint.OUTLINE_OFFSETS) {
                    list.add(new SubmitNodeStorage.NameTagSubmit(outlinePose, cursorX + offset[0], y + offset[1],
                            segment.outline(), base.lightCoords(), outlineColor, base.backgroundColor(),
                            base.distanceToCameraSq()));
                }
            }
            cursorX += font.width(segment.text());
        }

        cursorX = base.x();
        for (var segment : segments) {
            float y = base.y() + segment.dy();
            // Non-outlined static runs use vanilla shadows, which BakedSheetGlyph already lifts by +0.03f.
            Matrix4f pose = segment.outline() != null ? textPose : outlinePose;
            list.add(new SubmitNodeStorage.NameTagSubmit(pose, cursorX, y,
                    segment.text(), base.lightCoords(), base.color(), base.backgroundColor(),
                    base.distanceToCameraSq()));
            cursorX += font.width(segment.text());
        }
    }

    @Unique private static void ralle$warn(RuntimeException failure) {
        if (!ralle$reportedFailure) {
            ralle$reportedFailure = true;
            ralle$logger.warn("Could not decorate a supporter nameplate; keeping vanilla lettering", failure);
        }
    }
}
