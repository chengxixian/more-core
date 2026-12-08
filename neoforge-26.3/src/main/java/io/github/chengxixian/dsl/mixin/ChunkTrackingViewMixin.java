package io.github.chengxixian.dsl.mixin;

import io.github.chengxixian.dsl.core.domain.DomainPartitioner;
import net.minecraft.server.level.ChunkTrackingView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkTrackingView.Positioned.class)
public abstract class ChunkTrackingViewMixin {
    @Inject(method = "contains(IIZ)Z", at = @At("HEAD"), cancellable = true)
    private void dsl$filterOutOfDomainTracking(
            int x,
            int z,
            boolean includeOuterChunksAdjacentToViewBorder,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!DomainPartitioner.isOwnedByCurrentNode(x, z)) {
            cir.setReturnValue(false);
        }
    }
}
