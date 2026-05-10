package com.example.verifybypass;

import net.minecraftforge.common.config.Config;

@Config(modid = VerifyBypassMod.MODID)
public class ModConfig {
    @Config.Name("Enabled")
    @Config.Comment("Enable auto verification")
    public static boolean enabled = true;

    @Config.Name("API_Type")
    @Config.Comment("Active model name. Built-in models: DeepSeekOCR, PaddleOCR")
    public static String apiType = "DeepSeekOCR";

    @Config.Name("ClickDelayMs")
    @Config.Comment("Delay between each item click in milliseconds")
    public static int clickDelay = 50;

    @Config.Name("CloseGuiDelayMs")
    @Config.Comment("Delay before closing GUI after verification succeeds")
    public static int closeGuiDelay = 50;

    @Config.Name("OpenInventoryDelayMs")
    @Config.Comment("Delay before opening inventory after closing GUI")
    public static int openInventoryDelay = 50;

    @Config.Name("TimeoutMs")
    @Config.Comment("OCR request timeout in milliseconds")
    public static int timeout = 15000;

    @Config.Name("ClickButtons")
    @Config.Comment("If true, clicks buttons below items instead of items themselves")
    public static boolean clickButtons = false;

    @Config.Name("OpenInventoryAfterVerify")
    @Config.Comment("Automatically open inventory GUI after verification succeeds")
    public static boolean openInventoryAfterVerify = true;

    @Config.Name("Debug")
    @Config.Comment("Print debug info to console")
    public static boolean debug = false;
}    



