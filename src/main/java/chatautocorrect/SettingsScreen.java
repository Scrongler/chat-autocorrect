package chatautocorrect;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.CommonComponents;

final class SettingsScreen extends Screen {
    private final Screen parent;

    SettingsScreen(Screen parent) {
        super(Component.literal("Chat Autocorrect"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int left = width / 2 - 100;
        int top = height / 2 - 30;
        addRenderableWidget(new StringWidget(left, top - 25, 200, 20, title, font));
        addRenderableWidget(CycleButton.onOffBuilder(ChatAutocorrect.isEnabled())
            .create(left, top, 200, 20, Component.literal("Autocorrect"), (button, on) -> ChatAutocorrect.setEnabled(on)));
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
            .bounds(left, top + 30, 200, 20).build());
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
