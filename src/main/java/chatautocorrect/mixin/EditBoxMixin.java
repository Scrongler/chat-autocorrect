package chatautocorrect.mixin;

import chatautocorrect.ChatAutocorrect;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EditBox.class)
abstract class EditBoxMixin {
    @Inject(method = "charTyped", at = @At("RETURN"))
    private void chatautocorrect$typed(CharacterEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (event.codepoint() == ' ' && cir.getReturnValueZ()) ChatAutocorrect.spaceTyped((EditBox) (Object) this);
    }
}
