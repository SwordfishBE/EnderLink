package net.enderlink;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.TitleScreen;

public class ClothNoticeClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        var parent = context.computeOnClient(client -> new TitleScreen());
        boolean missing = Boolean.getBoolean("enderlink.test.withoutCloth");
        if (FabricLoader.getInstance().isModLoaded("cloth-config") == missing) {
            throw new AssertionError("Requested Cloth Config runtime was not loaded correctly");
        }
        context.runOnClient(client -> {
            if (EnderLinkModMenuIntegration.hasCompatibleClothConfig()) {
                throw new AssertionError("Missing/older Cloth Config must not be accepted");
            }
            var screen = new EnderLinkModMenuIntegration().getModConfigScreenFactory().create(parent);
            if (!(screen instanceof AlertScreen)) {
                throw new AssertionError("Missing/older Cloth Config must show an alert");
            }
            client.setScreenAndShow(screen);
        });
        context.waitTicks(3);
        context.takeScreenshot(missing ? "enderlink-missing-cloth" : "enderlink-older-cloth");
        context.runOnClient(client -> {
            var button = client.gui.screen().children().stream().filter(Button.class::isInstance)
                .map(Button.class::cast).findFirst().orElseThrow();
            button.onPress(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0, false));
            if (client.gui.screen() != parent) {
                throw new AssertionError("Acknowledging the notice must return to the parent screen");
            }
        });
        context.setScreen(TitleScreen::new);
    }
}
