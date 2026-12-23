package pl.hotbarkeeper;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;

public class HotbarConfigScreen extends Screen {
    private String info = "";

    public HotbarConfigScreen() {
        super(Text.literal("Hotbar Keeper"));
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int y = this.height / 2 + 20;

        addDrawableChild(ButtonWidget.builder(Text.literal("Zapisz pasek (sloty 1-9)"), b -> {
            if (this.client != null && this.client.player != null) {
                HotbarKeeperClient.saveFromHotbar(this.client.player.getInventory());
                info = "Zapisano!";
            }
        }).dimensions(cx - 100, y, 200, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Gotowe"), b -> close())
                .dimensions(cx - 100, y + 24, 200, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);

        int cx = this.width / 2;
        int top = this.height / 2 - 70;

        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Hotbar Keeper"), cx, top, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Uloz pasek tak jak chcesz i kliknij Zapisz"), cx, top + 12, 0xFFAAAAAA);

        // Zapisany uklad
        int x0 = cx - 99;
        int y0 = this.height / 2 - 20;
        for (int i = 0; i < 9; i++) {
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.literal(String.valueOf(i + 1)), x0 + i * 22 + 10, y0 - 12, 0xFFAAAAAA);
            Item it = HotbarKeeperClient.saved[i];
            if (it != Items.AIR) {
                context.drawItem(new ItemStack(it), x0 + i * 22 + 2, y0);
            }
        }

        if (!info.isEmpty()) {
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.literal(info), cx, this.height / 2 + 70, 0xFF55FF55);
        }
    }
}
