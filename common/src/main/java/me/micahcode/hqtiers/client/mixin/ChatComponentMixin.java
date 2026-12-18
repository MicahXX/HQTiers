package me.micahcode.hqtiers.client.mixin;

import me.micahcode.hqtiers.client.chat.HqTiersChatFormatter;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow
    private int chatScrollbarPos;

    @Shadow
    private boolean newMessageSinceScroll;

    @Shadow
    protected abstract void refreshTrimmedMessages();

    @Shadow
    public abstract void scrollChat(int lines);

    @Inject(method = "tick", at = @At("TAIL"))
    private void hqtiers$refreshChat(CallbackInfo ci) {
        // refresh it on new config version
        if (HqTiersChatFormatter.needsRefresh()) {
            // every line counts as a new message here and would push a scrolled up chat to the top
            int scroll = chatScrollbarPos;
            boolean newMessage = newMessageSinceScroll;
            chatScrollbarPos = 0;
            refreshTrimmedMessages();
            newMessageSinceScroll = newMessage;
            scrollChat(scroll);
        }
    }
}
