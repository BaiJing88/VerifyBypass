package com.example.verifybypass;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.text.TextComponentString;
import org.lwjgl.input.Keyboard;

import java.io.IOException;

public class GuiLicenseInput extends GuiScreen {
    private final boolean gateMode;
    private GuiTextField keyField;
    private GuiButton activateBtn;
    private String statusMsg = "";
    private int statusColor = 0xFFFFFF;
    private String expireMsg = "";
    private volatile boolean activating = false;

    public GuiLicenseInput(boolean gateMode) {
        this.gateMode = gateMode;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        int boxW = 300;
        int boxH = 22;
        keyField = new GuiTextField(0, fontRenderer, width / 2 - boxW / 2, height / 2 - 20, boxW, boxH);
        keyField.setMaxStringLength(64);
        keyField.setFocused(true);
        if (!LicenseManager.getSavedKey().isEmpty()) {
            keyField.setText(LicenseManager.getSavedKey());
        }
        activateBtn = new GuiButton(1, width / 2 - 80, height / 2 + 20, 160, 22, "激活卡密");
        buttonList.add(activateBtn);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 1) {
            doActivate();
        }
    }

    private synchronized void doActivate() {
        String key = keyField.getText().trim();
        if (key.isEmpty()) {
            statusMsg = "请输入卡密";
            statusColor = 0xFF5555;
            return;
        }
        if (activating) {
            statusMsg = "正在验证中，请勿重复点击";
            statusColor = 0xFF5555;
            return;
        }
        activating = true;
        statusMsg = "正在连接服务器，请稍候（最多5秒）...";
        statusColor = 0xFFFF55;
        expireMsg = "";
        activateBtn.enabled = false;

        // 启动一个定时器，每秒更新等待时间，让用户知道没卡死
        final java.util.Timer[] statusTimer = new java.util.Timer[1];
        statusTimer[0] = new java.util.Timer("VB-StatusTick");
        statusTimer[0].scheduleAtFixedRate(new java.util.TimerTask() {
            int waited = 0;
            @Override
            public void run() {
                waited++;
                mc.addScheduledTask(() -> {
                    if (activating) {
                        statusMsg = "正在验证，已等待 " + waited + " 秒...";
                    }
                });
            }
        }, 1000, 1000);

        new Thread(() -> {
            final String[] errHolder = new String[1];
            try {
                errHolder[0] = LicenseManager.activate(key);
            } catch (Throwable t) {
                DebugLogger.err("License activate thread crashed", t);
                errHolder[0] = "Network error: " + t.getClass().getSimpleName();
            }
            mc.addScheduledTask(() -> {
                try {
                    statusTimer[0].cancel();
                    String err = errHolder[0];
                    activating = false;
                    activateBtn.enabled = true;
                    if (err == null) {
                        statusMsg = "\u00a7a激活成功！" + buildExpireInfo();
                        statusColor = 0x55FF55;
                        expireMsg = "";
                        // 延迟1.5秒关闭验证窗口，让用户看清成功提示
                        // 网易版会直接进入服务器，不要强制跳主菜单，直接关闭GUI即可
                        new java.util.Timer("VB-SuccessDelay").schedule(new java.util.TimerTask() {
                            @Override
                            public void run() {
                                mc.addScheduledTask(() -> {
                                    if (!gateMode && mc.player != null) {
                                        mc.player.sendMessage(new TextComponentString("\u00a7a[VerifyBypass] 卡密激活成功！" + buildExpireInfo()));
                                    }
                                    mc.displayGuiScreen(null);
                                });
                            }
                        }, 1500);
                    } else {
                        statusMsg = "\u00a7c激活失败: " + translateError(err);
                        statusColor = 0xFF5555;
                        if (err.contains("expired") || err.contains("过期")) {
                            expireMsg = "\u00a7c卡密已过期，请前往卡网购买新卡密";
                        }
                    }
                } catch (Throwable t) {
                    DebugLogger.err("Activate UI callback crashed", t);
                }
            });
        }, "VB-LicenseActivate").start();
    }

    private String buildExpireInfo() {
        String expire = LicenseManager.getExpireTime();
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
                return "剩余 " + days + " 天 (到期: " + dateStr + ")";
            } else if (hours > 0) {
                return "剩余 " + hours + " 小时 (到期: " + dateStr + ")";
            } else {
                return "即将到期 (" + dateStr + ")";
            }
        } catch (Exception e) {
            return "";
        }
    }

    private String translateError(String err) {
        switch (err) {
            case "Invalid key": return "卡密不存在";
            case "Key disabled": return "卡密已被禁用";
            case "Key expired": return "卡密已过期";
            case "HWID mismatch": return "设备不匹配（请勿换机使用）";
            case "Client hash mismatch": return "客户端文件被篡改";
            case "Decryption error": return "通信加密异常";
            default:
                if (err.startsWith("Network error")) return "网络连接失败";
                return err;
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE && gateMode) {
            return;
        }
        keyField.textboxKeyTyped(typedChar, keyCode);
        if (keyCode == Keyboard.KEY_RETURN) {
            doActivate();
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        keyField.mouseClicked(mouseX, mouseY, mouseButton);
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawRect(0, 0, width, height, 0xDD0B0F19);
        drawRect(width / 2 - 100, height / 2 - 82, width / 2 + 100, height / 2 - 80, 0xFF38BDF8);
        drawCenteredString(fontRenderer, "VerifyBypass 授权验证", width / 2, height / 2 - 75, 0x38BDF8);
        drawCenteredString(fontRenderer, "请输入卡密以继续使用", width / 2, height / 2 - 55, 0xAAAAAA);
        if (gateMode) {
            drawCenteredString(fontRenderer, "\u00a7c未验证用户无法进入游戏", width / 2, height / 2 - 42, 0xFF5555);
        }
        keyField.drawTextBox();
        if (!statusMsg.isEmpty()) {
            drawCenteredString(fontRenderer, statusMsg, width / 2, height / 2 + 55, statusColor);
        }
        if (!expireMsg.isEmpty()) {
            drawCenteredString(fontRenderer, expireMsg, width / 2, height / 2 + 68, 0xFF5555);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return true;
    }
}
