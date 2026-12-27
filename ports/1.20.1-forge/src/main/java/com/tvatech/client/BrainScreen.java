package com.tvatech.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** A question with a few answers. Closing it any other way answers nothing. */
final class BrainScreen extends Screen {

    record Choice(String label, Runnable then) {}

    private static final int BUTTON_WIDTH = 220;
    private static final int ROW = 24;

    private final String text;
    private final List<Choice> choices;

    BrainScreen(String title, String text, List<Choice> choices) {
        super(Component.literal(title));
        this.text = text;
        this.choices = choices;
    }

    @Override
    protected void init() {
        MultiLineTextWidget heading = new MultiLineTextWidget(title, font);
        MultiLineTextWidget body = new MultiLineTextWidget(Component.literal(text), font)
                .setMaxWidth(Math.min(340, width - 30)).setCentered(true);
        int top = Math.max(8, (height - body.getHeight() - 34 - choices.size() * ROW) / 2);
        heading.setPosition((width - heading.getWidth()) / 2, top);
        body.setPosition((width - body.getWidth()) / 2, top + 18);
        addRenderableWidget(heading);
        addRenderableWidget(body);
        int y = top + 18 + body.getHeight() + 14;
        for (Choice choice : choices) {
            addRenderableWidget(Button.builder(Component.literal(choice.label()), b -> {
                TvaClient.show(null);
                choice.then().run();
            }).bounds((width - BUTTON_WIDTH) / 2, y, BUTTON_WIDTH, 20).build());
            y += ROW;
        }
    }

    @Override
    public void render(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
