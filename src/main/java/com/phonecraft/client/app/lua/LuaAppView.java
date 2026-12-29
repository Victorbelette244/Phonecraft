package com.phonecraft.client.app.lua;

import com.mojang.blaze3d.platform.InputConstants;
import com.phonecraft.PhoneItem;
import com.phonecraft.client.AppArea;
import com.phonecraft.client.Area;
import com.phonecraft.client.ClientConfig;
import com.phonecraft.client.ClientPhone;
import com.phonecraft.client.Device;
import com.phonecraft.client.PhoneDraw;
import com.phonecraft.client.RingtonePlayer;
import com.phonecraft.client.Theme;
import com.phonecraft.client.app.AppView;
import com.phonecraft.client.app.market.MarketApp;
import com.phonecraft.client.app.versus.VersusApp;
import com.phonecraft.client.camera.CamerasApp;
import com.phonecraft.client.game.SkylotsView;
import com.phonecraft.client.game.VoltBayView;
import com.phonecraft.client.map.MapPicture;
import com.phonecraft.client.map.Navigator;
import com.phonecraft.client.map.WorldPicture;
import com.phonecraft.data.AppInfo;
import com.phonecraft.lua.AppManifest;
import com.phonecraft.lua.DrawCommand;
import com.phonecraft.lua.LuaApp;
import com.phonecraft.lua.LuaAppException;
import com.phonecraft.network.Packets;
import com.phonecraft.network.StoreService;
import com.phonecraft.tv.MovingStructures;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Runs a Lua app on the phone's screen. When the app fails, it shows why and offers to start it again. */
public final class LuaAppView implements AppView {
    /** What the pictures of apps are made for, whatever the theme. */
    private static final int BACKGROUND = 0xFF232838;
    private static final int TICKS_BETWEEN_SAVES = 40;
    private static final int ITEM_SIZE = 16;

    private static Area restartArea() {
        return new Area(20, AppArea.height() - 26, AppArea.width() - 40, 18);
    }

    private interface Step {
        void run() throws LuaAppException;
    }

    private final AppInfo info;
    private final MapPicture mapPicture = new MapPicture();
    private final WorldPicture worldPicture = new WorldPicture();
    private final SlimePicture slimePicture = new SlimePicture();
    private LuaApp app;
    private String error;
    private int mouseX;
    private int mouseY;
    private int ticks;

    /** What shows an app: this, but some apps of the store only stand for one that is written in Java. */
    public static AppView open(AppInfo info) {
        if (info.hash().equals(StoreService.CAMERAS_HASH)) {
            return new CamerasApp();
        }
        if (info.hash().equals(StoreService.SKYLOTS_HASH)) {
            return new SkylotsView(info.name());
        }
        if (info.hash().equals(StoreService.VOLT_BAY_HASH)) {
            return new VoltBayView(info.name());
        }
        if (info.hash().equals(StoreService.VERSUS_HASH)) {
            return new VersusApp();
        }
        return info.hash().equals(StoreService.MARKET_HASH) ? new MarketApp() : new LuaAppView(info);
    }

    private LuaAppView(AppInfo info) {
        this.info = info;
        ClientPhone.loadSave(info.name());
    }

    @Override
    public void tick() {
        if (error != null) {
            return;
        }
        if (app == null) {
            String source = ClientPhone.source(info.hash());
            Map<String, String> saved = ClientPhone.save(info.name());
            if (source != null && saved != null) {
                attempt(() -> app = new LuaApp(source, screen().width(), screen().height(), saved, new Host()));
            }
            return;
        }
        attempt(app::tick);
        if (++ticks % TICKS_BETWEEN_SAVES == 0) {
            storeSave();
        }
    }

    @Override
    public boolean canBeSideways() {
        String source = ClientPhone.source(info.hash());
        return source == null || AppManifest.parse(source, info.name()).sideways();
    }

    /** The part of the app area that the app gets: all of it, or the middle for an app that only works upright. */
    private Area screen() {
        if (canBeSideways()) {
            return new Area(0, 0, AppArea.width(), AppArea.height());
        }
        return new Area((AppArea.width() - AppArea.UPRIGHT_WIDTH) / 2, (AppArea.height() - AppArea.UPRIGHT_HEIGHT) / 2,
                AppArea.UPRIGHT_WIDTH, AppArea.UPRIGHT_HEIGHT);
    }

    /** An app that can not change its size starts again, with what it stored. */
    @Override
    public void resized() {
        if (app != null && canBeSideways()) {
            attempt(() -> {
                if (!app.resize(screen().width(), screen().height())) {
                    storeSave();
                    app = null;
                }
            });
        }
    }

    private void attempt(Step step) {
        try {
            step.run();
        } catch (LuaAppException e) {
            storeSave();
            error = e.getMessage();
            app = null;
        }
    }

    private void storeSave() {
        Map<String, String> changes = app == null ? null : app.takeChanges();
        if (changes != null) {
            ClientPhone.keepSave(info.name(), changes);
            ClientPhone.send(number -> new Packets.StoreSave(number, info.name(), changes));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Area screen = screen();
        this.mouseX = mouseX - screen.x();
        this.mouseY = mouseY - screen.y();
        if (error != null) {
            renderError(graphics);
        } else if (app == null) {
            PhoneDraw.centered(graphics, Component.translatable("phonecraft.lua.loading"), AppArea.width() / 2, AppArea.height() / 2 - 6, AppArea.width(), Theme.muted(), false);
        } else {
            graphics.pose().pushPose();
            graphics.pose().translate(screen.x(), screen.y(), 0);
            graphics.fill(0, 0, screen.width(), screen.height(), BACKGROUND);
            renderPicture(graphics);
            graphics.pose().popPose();
            // An app can draw past its edges.
            graphics.fill(0, 0, screen.x(), AppArea.height(), Theme.field());
            graphics.fill(screen.x() + screen.width(), 0, AppArea.width(), AppArea.height(), Theme.field());
            graphics.fill(screen.x(), 0, screen.x() + screen.width(), screen.y(), Theme.field());
            graphics.fill(screen.x(), screen.y() + screen.height(), screen.x() + screen.width(), AppArea.height(), Theme.field());
        }
    }

    private void renderPicture(GuiGraphics graphics) {
        for (DrawCommand command : app.picture()) {
            switch (command) {
                case DrawCommand.Rect rect -> graphics.fill(rect.x(), rect.y(), rect.x() + rect.width(), rect.y() + rect.height(), rect.color());
                case DrawCommand.Item item -> renderItem(graphics, item);
                case DrawCommand.Slime slime -> slimePicture.draw(graphics, slime);
                case DrawCommand.Map map -> mapPicture.draw(graphics, map);
                case DrawCommand.World world -> worldPicture.draw(graphics, world);
                case DrawCommand.Text text -> PhoneDraw.scaled(graphics, Component.literal(text.text()), text.x(), text.y(), text.scale(), text.color());
                case DrawCommand.Button button -> PhoneDraw.button(graphics,
                        new Area(button.x(), button.y(), button.width(), button.height()), Component.literal(button.label()), mouseX, mouseY);
            }
        }
    }

    /** The flat texture of an item, from the player's resource pack. */
    private static void renderItem(GuiGraphics graphics, DrawCommand.Item item) {
        ResourceLocation id = ResourceLocation.tryParse(item.name());
        ItemStack stack = id == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.get(id).getDefaultInstance();
        if (!stack.isEmpty()) {
            TextureAtlasSprite texture = Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(stack).getParticleIcon(ModelData.EMPTY);
            graphics.blit(item.x(), item.y(), 0, ITEM_SIZE * item.scale(), ITEM_SIZE * item.scale(), texture);
        }
    }

    private void renderError(GuiGraphics graphics) {
        PhoneDraw.header(graphics, Component.literal(info.name()));
        PhoneDraw.centered(graphics, Component.translatable("phonecraft.lua.stopped"), AppArea.width() / 2, 26, AppArea.width() - 8, 0xFFE0485A, false);
        int y = 42;
        for (FormattedCharSequence line : PhoneDraw.wrap(error, AppArea.width() - 12)) {
            if (y < restartArea().y() - 10) {
                PhoneDraw.line(graphics, line, 6, y, Theme.text());
            }
            y += 9;
        }
        PhoneDraw.button(graphics, restartArea(), Component.translatable("phonecraft.lua.restart"), mouseX + screen().x(), mouseY + screen().y());
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (error != null) {
            if (restartArea().contains(x, y)) {
                RingtonePlayer.tap();
                error = null;
            }
        } else if (app != null && button == 0) {
            attempt(() -> app.tap((int) x - screen().x(), (int) y - screen().y()));
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double moveX, double moveY) {
        if (app != null) {
            attempt(() -> app.drag(moveX, moveY));
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (app != null) {
            attempt(() -> app.scroll((int) Math.signum(amount)));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (app != null) {
            String name = InputConstants.getKey(key, scanCode).getName().replace("key.keyboard.", "");
            attempt(() -> app.key(name));
        }
        return true;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (app != null) {
            attempt(() -> app.typed(String.valueOf(character)));
        }
        return true;
    }

    @Override
    public boolean back() {
        boolean[] handled = {false};
        if (app != null) {
            attempt(() -> handled[0] = app.back());
        }
        return handled[0];
    }

    @Override
    public void closed() {
        mapPicture.close();
        worldPicture.close();
        storeSave();
    }

    private final class Host implements LuaApp.Host {
        private final Minecraft minecraft = Minecraft.getInstance();
        private final PhoneBank bank = PhoneBank.forApp(ClientPhone.source(info.hash()));

        @Override
        public int textWidth(String text) {
            return PhoneDraw.width(Component.literal(text));
        }

        @Override
        public String number() {
            return Device.current().number().map(PhoneItem::format).orElse("");
        }

        @Override
        public long dayTime() {
            return minecraft.level.getDayTime();
        }

        @Override
        public String playerName() {
            return minecraft.player.getGameProfile().getName();
        }

        @Override
        public double[] position() {
            Vec3 position = minecraft.player.position();
            return new double[] {position.x, position.y, position.z};
        }

        @Override
        public String dimension() {
            return minecraft.level.dimension().location().toString();
        }

        @Override
        public float health() {
            return minecraft.player.getHealth();
        }

        @Override
        public float direction() {
            return Mth.positiveModulo(MovingStructures.yaw(minecraft.player) + 180, 360);
        }

        @Override
        public int mouseX() {
            return mouseX;
        }

        @Override
        public int mouseY() {
            return mouseY;
        }

        @Override
        public void notice(String text) {
            ClientPhone.showNotice(Component.literal(text));
        }

        @Override
        public void note(String instrument, int note) {
            RingtonePlayer.note(instrument, note);
        }

        @Override
        public int[] placeAt(int x, int y) {
            return worldPicture.placeAt(x, y);
        }

        @Override
        public void startRoute(int x, int z) {
            Navigator.start(x, z);
        }

        @Override
        public void stopRoute() {
            Navigator.stop();
        }

        @Override
        public LuaApp.Route route() {
            return Navigator.route();
        }

        @Override
        public boolean hasRouteArrows() {
            return ClientConfig.ROUTE_ARROWS.get();
        }

        @Override
        public void showRouteArrows(boolean shown) {
            ClientConfig.showRouteArrows(shown);
        }

        @Override
        public LuaApp.Bank bank() {
            return bank;
        }
    }
}
