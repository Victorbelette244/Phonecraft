package com.phonecraft.client.app.browser;

import com.cinemamod.mcef.MCEF;
import com.cinemamod.mcef.MCEFBrowser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.phonecraft.client.Area;
import com.phonecraft.client.app.AppView.FullScreen;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefRequestHandlerAdapter;
import org.cef.handler.CefResourceRequestHandler;
import org.cef.handler.CefResourceRequestHandlerAdapter;
import org.cef.misc.BoolRef;
import org.cef.misc.CefCursorType;
import org.cef.network.CefRequest;
import org.joml.Matrix4f;

/** A web page drawn by the MCEF mod. Only this class touches that mod, so it must not be used when it is missing. */
final class WebView {
    /**
     * Links that want a new window do nothing in MCEF, so they get to open in the same page. MCEF does not tell either
     * when something on the page goes into full screen, so the page writes that to its console.
     */
    private static final String PREPARE = """
            if (!window.phonecraftReady) {
                window.phonecraftReady = true;
                document.addEventListener("click", event => {
                    const link = event.target.closest && event.target.closest("a[target]");
                    if (link) link.target = "_top";
                }, true);
                // Something in a frame of another site does not show its size. It is most likely a wide video.
                document.addEventListener("fullscreenchange", () => {
                    const full = document.fullscreenElement;
                    const video = full && (full.matches("video") ? full : full.querySelector("video"));
                    const tall = video && video.videoHeight > video.videoWidth;
                    console.info("phonecraft:" + (!full ? "NO" : tall ? "TALL" : "WIDE"));
                });
            }
            """;

    /**
     * What phones say about themselves, with the version of Chromium that MCEF has. Sites choose their version by this. Some
     * only look at it in their scripts, so those get the same answer. That a page can be touched is not among it, because
     * the player still has a mouse.
     */
    private static final String PHONE_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/116.0.0.0 Mobile Safari/537.36";
    private static final String PREPARE_PHONE = """
            if (!window.phonecraftPhone) {
                window.phonecraftPhone = true;
                const say = (name, value) => Object.defineProperty(navigator, name, {get: () => value, configurable: true});
                const brands = [{brand: "Chromium", version: "116"}];
                say("userAgent", "%1$s");
                say("appVersion", "%1$s".substring(8));
                say("platform", "Linux armv8l");
                say("userAgentData", {brands, mobile: true, platform: "Android",
                    getHighEntropyValues: async () => ({brands, mobile: true, platform: "Android", platformVersion: "10.0.0", model: ""})});
            }
            """.formatted(PHONE_AGENT);
    /** How wide phones are, in the measure that websites use. */
    private static final double PHONE_WIDTH = 412;

    /** How much larger a page shows with each zoom level of Chromium. */
    private static final double ZOOM_STEP = 1.2;

    /** The pages in use, by what MCEF calls them. Its events come on another thread. */
    private static final Map<CefBrowser, WebView> OPEN = Collections.synchronizedMap(new WeakHashMap<>());
    private static boolean listening;

    private final MCEFBrowser browser;
    private volatile int width;
    private int height;
    private volatile boolean failed;
    private volatile int size = 100;
    private volatile boolean mobile;
    /** The address that is on its way, or null once something loads. Until then the browser still has the old one. */
    private volatile String next;
    private volatile FullScreen fullScreen = FullScreen.NO;
    /** The shape that the page gives the mouse, for a laptop, which draws its own. */
    private BrowserCursor.Shape pageShape = BrowserCursor.Shape.ARROW;

    /** The size is in pixels of the page. Mobile is for the phone version of websites. */
    WebView(String url, int width, int height, boolean mobile) {
        if (!listening) {
            listening = true;
            listen();
        }
        this.width = width;
        this.height = height;
        this.mobile = mobile;
        browser = MCEF.createBrowser(url, false, width, height);
        // By itself, MCEF frees the mouse from the game whenever the shape changes.
        browser.setCursorChangeListener(shape -> Minecraft.getInstance().execute(() -> {
            CefCursorType type = CefCursorType.fromId(shape);
            pageShape = type == CefCursorType.HAND ? BrowserCursor.Shape.HAND : type == CefCursorType.IBEAM ? BrowserCursor.Shape.TEXT : BrowserCursor.Shape.ARROW;
            BrowserCursor.show(() -> browser.setCursor(type));
        }));
        OPEN.put(browser, this);
    }

    private static void listen() {
        MCEF.getClient().addLoadHandler(new CefLoadHandlerAdapter() {
            @Override
            public void onLoadStart(CefBrowser browser, CefFrame frame, CefRequest.TransitionType type) {
                setFailed(browser, frame, false);
                if (frame.isMain()) {
                    setFullScreen(browser, FullScreen.NO);
                }
                prepare(browser);
            }

            @Override
            public void onLoadEnd(CefBrowser browser, CefFrame frame, int status) {
                prepare(browser);
            }

            @Override
            public void onLoadError(CefBrowser browser, CefFrame frame, ErrorCode code, String text, String url) {
                if (code != ErrorCode.ERR_ABORTED) { // The player went elsewhere before it had loaded.
                    setFailed(browser, frame, true);
                }
            }
        });
        MCEF.getClient().getHandle().addRequestHandler(new CefRequestHandlerAdapter() {
            @Override
            public CefResourceRequestHandler getResourceRequestHandler(CefBrowser browser, CefFrame frame, CefRequest request,
                    boolean isNavigation, boolean isDownload, String initiator, BoolRef disableDefaultHandling) {
                WebView view = browser == null ? null : OPEN.get(browser);
                return view != null && view.mobile ? AS_PHONE : null;
            }
        });
        MCEF.getClient().addDisplayHandler(new CefDisplayHandlerAdapter() {
            @Override
            public boolean onConsoleMessage(CefBrowser browser, CefSettings.LogSeverity severity, String message, String source, int line) {
                for (FullScreen value : FullScreen.values()) {
                    if (message.equals("phonecraft:" + value)) {
                        setFullScreen(browser, value);
                        return true;
                    }
                }
                return false;
            }
        });
    }

    private static final CefResourceRequestHandler AS_PHONE = new CefResourceRequestHandlerAdapter() {
        @Override
        public boolean onBeforeResourceLoad(CefBrowser browser, CefFrame frame, CefRequest request) {
            request.setHeaderByName("User-Agent", PHONE_AGENT, true);
            request.setHeaderByName("Sec-CH-UA-Mobile", "?1", true);
            request.setHeaderByName("Sec-CH-UA-Platform", "\"Android\"", true);
            return false; // Go on with it.
        }
    };

    private static void setFullScreen(CefBrowser browser, FullScreen value) {
        WebView view = OPEN.get(browser);
        if (view != null) {
            view.fullScreen = value;
        }
    }

    private static void prepare(CefBrowser browser) {
        WebView view = OPEN.get(browser);
        if (view != null) {
            if (view.mobile) {
                browser.executeJavaScript(PREPARE_PHONE, "", 0);
            }
            browser.executeJavaScript(PREPARE, "", 0);
            view.zoom(); // The browser remembers this for each website, and not for each page that is open.
        }
    }

    private static void setFailed(CefBrowser browser, CefFrame frame, boolean failed) {
        WebView view = OPEN.get(browser);
        if (view != null && frame.isMain()) {
            view.failed = failed;
            view.next = null;
        }
    }

    BrowserCursor.Shape pageShape() {
        return pageShape;
    }

    FullScreen fullScreen() {
        return fullScreen;
    }

    void leaveFullScreen() {
        fullScreen = FullScreen.NO;
        browser.executeJavaScript("if (document.fullscreenElement) document.exitFullscreen();", "", 0);
    }

    /** Whether the page could not be opened. */
    boolean hasFailed() {
        return failed;
    }

    boolean isLoading() {
        return browser.isLoading();
    }

    static boolean isReady() {
        return MCEF.isInitialized();
    }

    void resize(int newWidth, int newHeight) {
        if (newWidth != width || newHeight != height) {
            width = newWidth;
            height = newHeight;
            browser.resize(width, height);
            zoom();
        }
    }

    /** Loads the page again in the other version of the website, if that changes. */
    void setMobile(boolean wanted) {
        if (wanted != mobile) {
            mobile = wanted;
            zoom();
            String url = next == null ? address() : next;
            if (WebAddress.isAllowed(url)) {
                load(wanted ? url : WebAddress.desktop(url));
            }
        }
    }

    /** How large everything on the page shows, in percent. */
    void setSize(int percent) {
        if (percent != size) {
            size = percent;
            zoom();
        }
    }

    private void zoom() {
        // With the phone version, a larger screen shows everything larger instead of more of it.
        double fit = mobile ? Math.max(1, width / PHONE_WIDTH) : 1;
        browser.setZoomLevel(Math.log(fit * size / 100) / Math.log(ZOOM_STEP));
    }

    void draw(GuiGraphics graphics, Area area) {
        graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), 0xFFFFFFFF);
        int texture = browser.getRenderer().getTextureID();
        if (texture == 0) {
            return; // Nothing has been painted yet.
        }
        graphics.flush();
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        Matrix4f pose = graphics.pose().last().pose();
        int right = area.x() + area.width();
        int bottom = area.y() + area.height();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.addVertex(pose, area.x(), area.y(), 0).setUv(0, 0);
        buffer.addVertex(pose, area.x(), bottom, 0).setUv(0, 1);
        buffer.addVertex(pose, right, bottom, 0).setUv(1, 1);
        buffer.addVertex(pose, right, area.y(), 0).setUv(1, 0);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    String address() {
        return browser.getURL();
    }

    void load(String url) {
        failed = false;
        next = url;
        browser.loadURL(url);
    }

    boolean goBack() {
        boolean can = browser.canGoBack();
        if (can) {
            browser.goBack();
        }
        return can;
    }

    void focus(boolean focused) {
        browser.setFocus(focused);
    }

    void mouseMoved(int x, int y) {
        browser.sendMouseMove(x, y);
    }

    void mousePressed(int x, int y, int button) {
        browser.sendMousePress(x, y, button);
    }

    void mouseReleased(int x, int y, int button) {
        browser.sendMouseRelease(x, y, button);
    }

    void scrolled(int x, int y, double amount) {
        browser.sendMouseWheel(x, y, amount, 0);
    }

    void keyPressed(int key, int scanCode, int modifiers) {
        browser.sendKeyPress(key, scanCode, modifiers);
    }

    void keyReleased(int key, int scanCode, int modifiers) {
        browser.sendKeyRelease(key, scanCode, modifiers);
    }

    void charTyped(char character, int modifiers) {
        browser.sendKeyTyped(character, modifiers);
    }

    void close() {
        browser.close();
    }
}
