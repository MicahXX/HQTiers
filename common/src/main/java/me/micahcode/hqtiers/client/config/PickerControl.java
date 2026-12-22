package me.micahcode.hqtiers.client.config;

import com.mojang.blaze3d.platform.InputConstants;
import me.micahcode.soloconfiglib.api.gui.Anim;
import me.micahcode.soloconfiglib.api.gui.Control;
import me.micahcode.soloconfiglib.api.gui.ControlContext;
import me.micahcode.soloconfiglib.api.gui.Draw;
import me.micahcode.soloconfiglib.api.gui.Sounds;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * A dropdown whose choices are worked out every time, for lists the player changes themselves,
 * like saved presets. Picking runs as one undo step.
 */
final class PickerControl extends Control {
    private final Supplier<List<Component>> names;
    private final IntSupplier selected;
    private final IntConsumer pick;
    private final Anim hover = new Anim(0);

    PickerControl(ControlContext context, Supplier<List<Component>> names, IntSupplier selected, IntConsumer pick) {
        super(context);
        this.names = names;
        this.selected = selected;
        this.pick = pick;
    }

    @Override
    protected void draw(Draw d, int mouseX, int mouseY, boolean enabled) {
        double shown = hover.approach(enabled && area.contains(mouseX, mouseY) ? 1 : 0, 30);
        d.dropdown(area, current(), shown, enabled);
    }

    private Component current() {
        List<Component> all = names.get();
        int index = selected.getAsInt();
        return index >= 0 && index < all.size() ? all.get(index) : Component.empty();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return event.button() == InputConstants.MOUSE_BUTTON_LEFT && activate();
    }

    @Override
    public boolean activate() {
        Sounds.click();
        context.dropdown(area, names.get(), null, selected.getAsInt(), index -> context.batch(() -> pick.accept(index)));
        return true;
    }

    @Override
    public boolean adjust(int direction) {
        int size = names.get().size();
        if (size == 0) return false;
        int next = Math.floorMod(selected.getAsInt() + direction, size);
        context.batch(() -> pick.accept(next));
        Sounds.click();
        return true;
    }

    @Override
    public Component narration() {
        return current();
    }
}
