package chatautocorrect.mixin;

import chatautocorrect.ChatAutocorrect;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
    @Shadow protected EditBox input;

    @Inject(method = "init", at = @At("TAIL"))
    private void chatautocorrect$opened(CallbackInfo ci) {
        ChatAutocorrect.chatOpened(this, input);
    }

    @Inject(method = "moveInHistory", at = @At("HEAD"))
    private void chatautocorrect$leaving(int direction, CallbackInfo ci) {
        ChatAutocorrect.track();
    }

    // RETURN, not TAIL: going back down to the draft returns early.
    @Inject(method = "moveInHistory", at = @At("RETURN"))
    private void chatautocorrect$recalled(int direction, CallbackInfo ci) {
        ChatAutocorrect.recalled();
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void chatautocorrect$undo(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        boolean ctrlZ = event.shortcutKey() == 'z' && event.hasControlDownWithQuirk() && !event.hasShiftDown() && !event.hasAltDown();
        if (ctrlZ && ChatAutocorrect.undo()) cir.setReturnValue(true);
    }

    @ModifyArg(
        method = "keyPressed",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/ChatScreen;handleChatInput(Ljava/lang/String;Z)V"),
        index = 0
    )
    private String chatautocorrect$sending(String message) {
        return ChatAutocorrect.sending(message);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void chatautocorrect$highlight(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        ChatAutocorrect.drawHighlight(graphics);
    }
}
