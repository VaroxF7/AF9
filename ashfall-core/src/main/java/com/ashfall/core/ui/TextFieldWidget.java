package com.ashfall.core.ui;

import brachy.modularui.value.sync.StringSyncValue;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** A line the player types. The field itself is ModularUI's; {@link UiHost} puts it at this place. */
public class TextFieldWidget extends Widget {

    private final Supplier<String> getter;
    private final Consumer<String> setter;
    private int maxLength = 64;

    public TextFieldWidget(int x, int y, int width, int height, Supplier<String> getter, Consumer<String> setter) {
        super(x, y, width, height);
        this.getter = getter;
        this.setter = setter;
    }

    public TextFieldWidget setMaxStringLength(int length) {
        this.maxLength = length;
        return this;
    }

    brachy.modularui.widgets.textfield.TextFieldWidget make() {
        // what arrives from the client is cut again: a packet can hold anything
        return new brachy.modularui.widgets.textfield.TextFieldWidget().setMaxLength(maxLength)
                .value(new StringSyncValue(getter, text -> setter.accept(text.length() > maxLength ?
                        text.substring(0, maxLength) : text)).allowC2S());
    }
}
