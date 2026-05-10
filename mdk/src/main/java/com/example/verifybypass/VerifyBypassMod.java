package com.example.verifybypass;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.config.Config;
import net.minecraftforge.common.config.ConfigManager;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.client.event.ClientChatEvent;
import org.lwjgl.input.Keyboard;

@Mod(
    modid = VerifyBypassMod.MODID,
    name = VerifyBypassMod.NAME,
    version = VerifyBypassMod.VERSION,
    acceptedMinecraftVersions = "[1.12.2]",
    dependencies = "required-after:adventureworld",
    clientSideOnly = true
)
public class VerifyBypassMod {
    public static final String MODID = "verifybypass";
    public static final String NAME = "Verify Bypass";
    public static final String VERSION = "1.1.1";

    public static KeyBinding toggleKey;
    private static boolean swingAttempted = false;
    private static boolean constructorInitDone = false;

    public VerifyBypassMod() {
        DebugLogger.log("[VerifyBypass] ===== MOD CLASS CONSTRUCTED v" + VERSION + " =====");

        // CRITICAL FIX for NetEase:
        // NetEase triggers its own PreInit BEFORE instantiating mod classes,
        // so @Mod.EventHandler preInit/init never fire for our mod.
        // We MUST run license validation directly in the constructor.
        if (!constructorInitDone) {
            constructorInitDone = true;
            try {
                AntiHook.enforce();
                IntegrityChecker.verify();
            } catch (SecurityException se) {
                DebugLogger.err("Security check failed, aborting mod init: " + se.getMessage());
                return;
            }
            try {
                OpenSourceConfig.load();
                ConfigManager.sync(MODID, Config.Type.INSTANCE);
                if (ModConfig.apiType == null || ModConfig.apiType.isEmpty()) {
                    ModConfig.apiType = "DeepSeekOCR";
                }
                ModelManager.init();
                String cfgUrl = OpenSourceConfig.getServerBaseUrl();
                if (cfgUrl != null && !cfgUrl.isEmpty()) {
                    LicenseManager.setServerUrl(cfgUrl);
                } else {
                    String sysUrl = System.getProperty("vb.server");
                    if (sysUrl != null && !sysUrl.isEmpty()) {
                        LicenseManager.setServerUrl(sysUrl);
                    }
                }
                LicenseManager.init();

                DebugLogger.log("[VerifyBypass] Constructor init: verified=" + LicenseManager.isVerified());

                if (!LicenseManager.isVerified()) {
                    DebugLogger.log("[VerifyBypass] License not verified. Showing blocking dialog...");
                    boolean swingOk = LicenseDialog.tryShowBlockingDialog();
                    swingAttempted = true;
                    DebugLogger.log("[VerifyBypass] Dialog result: swingOk=" + swingOk + ", verified=" + LicenseManager.isVerified());
                }
            } catch (Throwable t) {
                DebugLogger.err("[VerifyBypass] Constructor init FAILED: " + t);
                DebugLogger.err("Mod init exception", t);
            }
        }
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        // Standard Forge path. On NetEase this may never fire.
        // All critical init is already done in constructor.
        DebugLogger.log("[VerifyBypass] preInit fired (Forge standard path)");
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(new VerifyHandler());
        MinecraftForge.EVENT_BUS.register(this);
        ClientCommandHandler.instance.registerCommand(new VerifyBypassCommand());

        toggleKey = new KeyBinding("key.verifybypass.toggle", Keyboard.KEY_U, "key.categories.verifybypass");
        ClientRegistry.registerKeyBinding(toggleKey);
    }

    @SubscribeEvent
    public void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent event) {
        if (event.getModID().equals(MODID)) {
            ConfigManager.sync(MODID, Config.Type.INSTANCE);
            ModelManager.refreshActiveModel();
        }
    }

    @SubscribeEvent
    public void onKeyInput(InputEvent.KeyInputEvent event) {
        if (toggleKey != null && toggleKey.isPressed()) {
            VerifyHandler.toggleAI();
        }
    }

    private boolean expiryWarned = false;
    private int licenseGuiCooldown = 0;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (LicenseManager.isVerified()) {
            expiryWarned = false;
            licenseGuiCooldown = 0;
            return;
        }

        // License expired: stop AI and warn user
        if (LicenseManager.isExpired()) {
            VerifyHandler.disableAI();
            if (!expiryWarned) {
                expiryWarned = true;
                Minecraft mc = Minecraft.getMinecraft();
                if (mc.player != null) {
                    mc.player.sendMessage(new net.minecraft.util.text.TextComponentString(
                        "\u00a7c[VerifyBypass] 卡密已过期，AI功能已停止，请前往卡网购买新卡密"
                    ));
                }
            }
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen instanceof GuiLicenseInput) {
            licenseGuiCooldown = 0;
            return;
        }

        // 只要未验证，强制弹出验证窗口（主菜单、游戏中都会弹）
        // 增加 3 秒冷却，防止用户关闭窗口后立即重弹导致闪烁
        if (licenseGuiCooldown <= 0) {
            mc.displayGuiScreen(new GuiLicenseInput(true));
            licenseGuiCooldown = 60; // 3秒冷却（20 ticks/秒）
        }
        if (licenseGuiCooldown > 0) licenseGuiCooldown--;
    }

    @SubscribeEvent
    public void onClientChat(ClientChatEvent event) {
        String msg = event.getMessage().trim();
        if (!msg.startsWith(".vb")) return;
        event.setCanceled(true);

        String content = msg.substring(3).trim();
        if (content.isEmpty()) {
            VerifyBypassCommand.handleCommand(new String[0]);
            return;
        }
        String[] args = content.split("\\s+");
        VerifyBypassCommand.handleCommand(args);
    }
}
