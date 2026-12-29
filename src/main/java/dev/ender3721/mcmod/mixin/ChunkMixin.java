package dev.ender3721.mcmod.mixin;

import dev.ender3721.mcmod.Cuts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class ChunkMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void mcmod$changed(BlockPos pos, BlockState next, boolean moving, CallbackInfoReturnable<BlockState> cir) {
        Cuts.replaced((LevelChunk)(Object)this, pos, cir.getReturnValue(), next);
    }
}
