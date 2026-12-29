package dev.ender3721.mcmod.mixin;

import dev.ender3721.mcmod.Backpacks;
import net.minecraft.recipebook.ServerPlaceRecipe;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The recipe book indexes ingredients by item ID, then searches for an exact component match.
 * For our two upgrades only, let the normal transfer find a filled bag using its real components.
 */
@Mixin(ServerPlaceRecipe.class)
abstract class PackRecipeMixin {
    @Shadow protected Inventory inventory;
    @Unique private boolean mcmod$upgradingBag;

    @Inject(method = "recipeClicked", at = @At("HEAD"))
    private void mcmod$selectRecipe(ServerPlayer player, RecipeHolder<?> recipe, boolean all, CallbackInfo ci) {
        mcmod$upgradingBag = Backpacks.isUpgrade(recipe);
    }

    @ModifyArg(method = "moveItemToGrid", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;findSlotMatchingUnusedItem(Lnet/minecraft/world/item/ItemStack;)I"),
            index = 0)
    private ItemStack mcmod$useFilledBag(ItemStack template) {
        return mcmod$upgradingBag ? Backpacks.bookIngredient(inventory, template) : template;
    }
}
