package com.example.verifybypass;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.common.config.Config;
import net.minecraftforge.common.config.ConfigManager;

import java.util.List;

public class VerifyBypassCommand extends CommandBase {
    @Override
    public String getName() {
        return "verifybypass";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/verifybypass <switch|delay|reload|status|list|openinv|license> [args...]";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
        handleCommand(args);
    }

    /**
     * Shared command handler used by both /verifybypass (CommandBase) and .vb (ClientChatEvent).
     * This ensures commands work in both standard Forge and NetEase environments.
     */
    public static void handleCommand(String[] args) {
        if (args.length == 0) {
            send("\u00a7e[VerifyBypass] \u00a77Commands:");
            send("\u00a7e[VerifyBypass] \u00a77/vb switch <modelName>  \u00a77or  \u00a77.vb switch <modelName>");
            send("\u00a7e[VerifyBypass] \u00a77/vb delay [click|close|inv] [ms]  \u00a77or  \u00a77.vb delay ...");
            send("\u00a7e[VerifyBypass] \u00a77/vb list  \u00a77or  \u00a77.vb list");
            send("\u00a7e[VerifyBypass] \u00a77/vb openinv  \u00a77or  \u00a77.vb openinv");
            send("\u00a7e[VerifyBypass] \u00a77/vb reload  \u00a77or  \u00a77.vb reload");
            send("\u00a7e[VerifyBypass] \u00a77/vb status  \u00a77or  \u00a77.vb status");
            send("\u00a7e[VerifyBypass] \u00a77Hotkey: Z = toggle AI");
            send("\u00a7e[VerifyBypass] \u00a77/vb license <key>  \u00a77or  \u00a77.vb license <key>");
            return;
        }
        String sub = args[0].toLowerCase();
        if ("switch".equals(sub)) {
            if (args.length < 2) {
                send("\u00a7c[VerifyBypass] Usage: /vb switch <modelName>");
                return;
            }
            String name = args[1];
            ModelConfig model = ModelManager.findByName(name);
            if (model == null) {
                send("\u00a7c[VerifyBypass] Unknown model: " + name + ". Use /vb list to see available models.");
                return;
            }
            ModConfig.apiType = model.name;
            ConfigManager.sync(VerifyBypassMod.MODID, Config.Type.INSTANCE);
            ModelManager.refreshActiveModel();
            send("\u00a7a[VerifyBypass] Switched to '" + model.name + "' (format=" + model.format + ")");
        } else if ("delay".equals(sub)) {
            if (args.length == 1) {
                send("\u00a7e[VerifyBypass] Current delays:");
                send("\u00a7e  click=" + ModConfig.clickDelay + "ms (between item clicks)");
                send("\u00a7e  close=" + ModConfig.closeGuiDelay + "ms (before closing GUI)");
                send("\u00a7e  inv=" + ModConfig.openInventoryDelay + "ms (before opening inventory)");
                return;
            }
            if (args.length < 3) {
                send("\u00a7c[VerifyBypass] Usage: /vb delay <click|close|inv> <ms>");
                return;
            }
            String type = args[1].toLowerCase();
            int ms;
            try {
                ms = Integer.parseInt(args[2]);
                if (ms < 0) ms = 0;
                if (ms > 10000) ms = 10000;
            } catch (NumberFormatException e) {
                send("\u00a7c[VerifyBypass] Invalid number: " + args[2]);
                return;
            }
            if ("click".equals(type)) {
                ModConfig.clickDelay = ms;
            } else if ("close".equals(type)) {
                ModConfig.closeGuiDelay = ms;
            } else if ("inv".equals(type)) {
                ModConfig.openInventoryDelay = ms;
            } else {
                send("\u00a7c[VerifyBypass] Unknown delay type: " + type);
                return;
            }
            ConfigManager.sync(VerifyBypassMod.MODID, Config.Type.INSTANCE);
            send("\u00a7a[VerifyBypass] " + type + " delay set to " + ms + "ms");
        } else if ("reload".equals(sub)) {
            ConfigManager.sync(VerifyBypassMod.MODID, Config.Type.INSTANCE);
            ModelManager.init();
            send("\u00a7a[VerifyBypass] Config reloaded. activeModel=" + (ModelManager.getActiveModel() != null ? ModelManager.getActiveModel().name : "none"));
        } else if ("openinv".equals(sub)) {
            ModConfig.openInventoryAfterVerify = !ModConfig.openInventoryAfterVerify;
            ConfigManager.sync(VerifyBypassMod.MODID, Config.Type.INSTANCE);
            String state = ModConfig.openInventoryAfterVerify ? "\u00a7aON" : "\u00a7cOFF";
            send("\u00a7a[VerifyBypass] OpenInventoryAfterVerify = " + state);
        } else if ("status".equals(sub)) {
            ModelConfig model = ModelManager.getActiveModel();
            String aiState = VerifyHandler.isAIEnabled() ? "\u00a7aON" : "\u00a7cOFF";
            send("\u00a7e[VerifyBypass] AI: " + aiState + " (Hotkey: Z)");
            if (model != null) {
                String custom = model.customPayload != null ? "\u00a7acustom" : "default";
                send("\u00a7e[VerifyBypass] Active model: " + model.name + " (" + model.format + ", stream=" + model.stream + ", payload=" + custom + ")");
            }
            send("\u00a7e[VerifyBypass] Delays: click=" + ModConfig.clickDelay + "ms, close=" + ModConfig.closeGuiDelay + "ms, inv=" + ModConfig.openInventoryDelay + "ms");
            String invState = ModConfig.openInventoryAfterVerify ? "\u00a7aON" : "\u00a7cOFF";
            send("\u00a7e[VerifyBypass] OpenInventoryAfterVerify: " + invState);
            // License status
            if (LicenseManager.isVerified()) {
                String expire = LicenseManager.getExpireTime();
                String info = buildExpireChatInfo(expire);
                send("\u00a7e[VerifyBypass] 授权状态: \u00a7a已激活" + info);
                send("\u00a7e[VerifyBypass] 卡密: " + mask(LicenseManager.getSavedKey()));
            } else {
                send("\u00a7e[VerifyBypass] 授权状态: \u00a7c未激活");
            }
        } else if ("list".equals(sub)) {
            List<String> names = ModelManager.getModelNames();
            send("\u00a7e[VerifyBypass] Available models (" + names.size() + "):");
            for (String name : names) {
                ModelConfig m = ModelManager.findByName(name);
                String marker = (m != null && m.name.equalsIgnoreCase(ModelManager.getActiveModel() != null ? ModelManager.getActiveModel().name : "")) ? "\u00a7a[ACTIVE] " : "\u00a77";
                String extra = "";
                if (m != null) {
                    extra = " stream=" + m.stream;
                    if (m.customPayload != null) extra += " customPayload";
                }
                send(marker + name + " (" + (m != null ? m.format : "?") + ")" + extra);
            }
        } else if ("license".equals(sub)) {
            if (args.length < 2) {
                if (!LicenseManager.isVerified()) {
                    net.minecraft.client.Minecraft.getMinecraft().displayGuiScreen(new GuiLicenseInput(false));
                } else {
                    String status = "\u00a7a已激活";
                    String info = buildExpireChatInfo(LicenseManager.getExpireTime());
                    send("\u00a7e[VerifyBypass] 授权状态: " + status + info);
                    send("\u00a7e[VerifyBypass] 卡密: " + mask(LicenseManager.getSavedKey()));
                }
                return;
            }
            String key = args[1];
            send("\u00a7e[VerifyBypass] Activating...");
            new Thread(() -> {
                String err = LicenseManager.activate(key);
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
                mc.addScheduledTask(() -> {
                    if (err == null) {
                        mc.player.sendMessage(new net.minecraft.util.text.TextComponentString("\u00a7a[VerifyBypass] License activated!"));
                    } else {
                        mc.player.sendMessage(new net.minecraft.util.text.TextComponentString("\u00a7c[VerifyBypass] Activation failed: " + err));
                    }
                });
            }, "VB-CmdActivate").start();
        } else {
            send("\u00a7c[VerifyBypass] Unknown subcommand: " + sub);
        }
    }

    private static void send(String msg) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc.player != null) {
            mc.player.sendMessage(new TextComponentString(msg));
        }
    }

    private static String mask(String key) {
        if (key == null || key.isEmpty()) return "(empty)";
        if (key.length() <= 8) return "****";
        return key.substring(0, 4) + "****" + key.substring(key.length() - 4);
    }

    private static String buildExpireChatInfo(String expire) {
        if (expire == null || expire.isEmpty()) return "";
        try {
            String t = expire.replace(" ", "T");
            java.time.LocalDateTime exp = java.time.LocalDateTime.parse(t);
            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            long days = java.time.temporal.ChronoUnit.DAYS.between(now, exp);
            long hours = java.time.temporal.ChronoUnit.HOURS.between(now, exp);
            if (days < 0) days = 0;
            if (hours < 0) hours = 0;
            String dateStr = expire.replace("T", " ");
            if (days > 0) {
                return " 剩余 " + days + " 天 (到期: " + dateStr + ")";
            } else if (hours > 0) {
                return " 剩余 " + hours + " 小时 (到期: " + dateStr + ")";
            } else {
                return " \u00a7c即将到期 (" + dateStr + ") 请尽快续费";
            }
        } catch (Exception e) {
            return "";
        }
    }
}
