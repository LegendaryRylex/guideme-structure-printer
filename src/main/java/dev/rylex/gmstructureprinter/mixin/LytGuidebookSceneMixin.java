package dev.rylex.gmstructureprinter.mixin;

import dev.rylex.gmstructureprinter.client.PrintSceneButton;
import guideme.document.block.LytVBox;
import guideme.document.interaction.LytWidget;
import guideme.scene.GuidebookScene;
import guideme.scene.LytGuidebookScene;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LytGuidebookScene.class)
abstract class LytGuidebookSceneMixin {
    @Shadow
    @Final
    private LytVBox toolbar;

    @Shadow
    private GuidebookScene scene;

    @Inject(method = "updateToolbar", at = @At("TAIL"))
    private void gmstructureprinter$addPrintButton(CallbackInfo ci) {
        if (scene != null && scene.getLevel().hasFilledBlocks()) {
            toolbar.append(new LytWidget(new PrintSceneButton((LytGuidebookScene) (Object) this)));
        }
    }
}
