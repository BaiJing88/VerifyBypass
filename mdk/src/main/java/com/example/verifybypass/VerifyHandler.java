package com.example.verifybypass;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.zip.GZIPInputStream;

@SideOnly(Side.CLIENT)
public class VerifyHandler {

    private static String getGuiClass() {
        return OpenSourceConfig.getTargetGuiClass();
    }
    private static String getBaritoneClass() {
        return OpenSourceConfig.getBaritoneClass();
    }

    private final Set<GuiScreen> processingGuis = Collections.newSetFromMap(new WeakHashMap<>());
    private GuiScreen currentVerifyGui = null;
    private boolean ocrRunning = false;
    private boolean baritonePaused = false;

    private static volatile int aiState = IntegrityChecker.AI_STATE_ON;

    public static boolean isAIEnabled() {
        return aiState == IntegrityChecker.AI_STATE_ON;
    }

    public static void disableAI() {
        aiState = IntegrityChecker.AI_STATE_OFF;
    }

    private static void toggleAIState() {
        aiState = isAIEnabled() ? IntegrityChecker.AI_STATE_OFF : IntegrityChecker.AI_STATE_ON;
    }
    public static VerifyHandler INSTANCE;

    // 中文名称 -> registryPath 映射（人机验证只出现这些物品，以材质/注册名为准）
    private static final Map<String, String> NAME_TO_REGISTRY = new HashMap<>();
    static {
        NAME_TO_REGISTRY.put("铁锭", "iron_ingot");
        NAME_TO_REGISTRY.put("铁粒", "iron_nugget");
        NAME_TO_REGISTRY.put("金锭", "gold_ingot");
        NAME_TO_REGISTRY.put("金粒", "gold_nugget");
        NAME_TO_REGISTRY.put("水桶", "water_bucket");
        NAME_TO_REGISTRY.put("西瓜", "melon");
        NAME_TO_REGISTRY.put("骨头", "bone");
        NAME_TO_REGISTRY.put("羽毛", "feather");
        NAME_TO_REGISTRY.put("铁砧", "anvil");
        NAME_TO_REGISTRY.put("梯子", "ladder");
        NAME_TO_REGISTRY.put("雪球", "snowball");
        NAME_TO_REGISTRY.put("苹果", "apple");
        NAME_TO_REGISTRY.put("煤炭", "coal");
        NAME_TO_REGISTRY.put("熔炉", "furnace");
        NAME_TO_REGISTRY.put("剪刀", "shears");
        NAME_TO_REGISTRY.put("腐肉", "rotten_flesh");
        NAME_TO_REGISTRY.put("粘土", "clay_ball");
        NAME_TO_REGISTRY.put("黏土", "clay_ball");
        NAME_TO_REGISTRY.put("甘蔗", "reeds");
        NAME_TO_REGISTRY.put("燧石", "flint");
        NAME_TO_REGISTRY.put("小麦", "wheat");
        NAME_TO_REGISTRY.put("面包", "bread");
        NAME_TO_REGISTRY.put("箱子", "chest");
        NAME_TO_REGISTRY.put("钻石", "diamond");
        NAME_TO_REGISTRY.put("盾牌", "shield");
        NAME_TO_REGISTRY.put("皮革", "leather");
        NAME_TO_REGISTRY.put("信标", "beacon");
        NAME_TO_REGISTRY.put("鸡蛋", "egg");
        NAME_TO_REGISTRY.put("火药", "gunpowder");
        NAME_TO_REGISTRY.put("石头", "stone");
    }

    // 用于绘制点击标记
    private static final List<DrawTarget> currentDrawTargets = new ArrayList<>();
    private static final int[] DRAW_COLORS = {0xFFFF0000, 0xFF00FF00, 0xFF0000FF}; // 红、绿、蓝

    public VerifyHandler() {
        INSTANCE = this;
        SyncManager.startWatcher(enabled -> {
            Minecraft.getMinecraft().addScheduledTask(() -> {
                if (isAIEnabled() != enabled) {
                    toggleAI(true);
                }
            });
        });
    }

    private static class DrawTarget {
        final int screenX, screenY, size, color, order;
        final String name;
        DrawTarget(int screenX, int screenY, int size, int color, int order, String name) {
            this.screenX = screenX; this.screenY = screenY; this.size = size;
            this.color = color; this.order = order; this.name = name;
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ModConfig.enabled) return;
        if (!LicenseManager.isVerified()) return;
        if (event.phase != TickEvent.Phase.START) return;

        Minecraft mc = Minecraft.getMinecraft();
        GuiScreen current = mc.currentScreen;
        boolean isVerify = isVerifyScreen(current);

        if (isVerify && currentVerifyGui == null) {
            // 验证 GUI 刚打开
            currentVerifyGui = current;
            if (!isAIEnabled()) {
                if (ModConfig.debug) {
                    DebugLogger.log("[VerifyBypass] AI is disabled, skipping verify handling");
                }
                return;
            }
            pauseBaritone();
            beginVerify(current);
        } else if (!isVerify && currentVerifyGui != null) {
            // 验证 GUI 刚关闭
            currentVerifyGui = null;
            processingGuis.clear();
            ocrRunning = false;
            currentDrawTargets.clear();
            if (baritonePaused) {
                baritonePaused = false;
                resumeBaritone();
            }
            if (ModConfig.debug) {
                DebugLogger.log("[VerifyBypass] Verify GUI closed, Baritone resumed");
            }
        }
    }

    private boolean isVerifyScreen(GuiScreen gui) {
        if (gui == null) return false;
        if (!gui.getClass().getName().equals(getGuiClass())) return false;
        try {
            Field verifyCodesField = gui.getClass().getDeclaredField("verifyCodes");
            verifyCodesField.setAccessible(true);
            List<?> verifyCodes = (List<?>) verifyCodesField.get(gui);
            return verifyCodes != null && !verifyCodes.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    private void pauseBaritone() {
        try {
            Class<?> baritoneAPIClass = Class.forName(getBaritoneClass());
            Object provider = baritoneAPIClass.getMethod("getProvider").invoke(null);
            Object primaryBaritone = provider.getClass().getMethod("getPrimaryBaritone").invoke(provider);
            Object commandManager = primaryBaritone.getClass().getMethod("getCommandManager").invoke(primaryBaritone);
            commandManager.getClass().getMethod("execute", String.class).invoke(commandManager, "pause");
            baritonePaused = true;
            if (ModConfig.debug) {
                DebugLogger.log("[VerifyBypass] Baritone paused");
            }
        } catch (ClassNotFoundException e) {
            // Baritone 未安装，忽略
        } catch (Exception e) {
            if (ModConfig.debug) DebugLogger.err("VerifyHandler exception", e);
        }
    }

    private void resumeBaritone() {
        try {
            Class<?> baritoneAPIClass = Class.forName(getBaritoneClass());
            Object provider = baritoneAPIClass.getMethod("getProvider").invoke(null);
            Object primaryBaritone = provider.getClass().getMethod("getPrimaryBaritone").invoke(provider);
            Object commandManager = primaryBaritone.getClass().getMethod("getCommandManager").invoke(primaryBaritone);
            commandManager.getClass().getMethod("execute", String.class).invoke(commandManager, "resume");
            if (ModConfig.debug) {
                DebugLogger.log("[VerifyBypass] Baritone resumed");
            }
        } catch (ClassNotFoundException e) {
            // Baritone 未安装，忽略
        } catch (Exception e) {
            if (ModConfig.debug) DebugLogger.err("VerifyHandler exception", e);
        }
    }

    private void beginVerify(GuiScreen gui) {
        try {
            Field itemLabelsField = gui.getClass().getDeclaredField("itemLabels");
            itemLabelsField.setAccessible(true);
            List<?> itemLabels = (List<?>) itemLabelsField.get(gui);
            if (itemLabels == null || itemLabels.isEmpty()) return;

            if (ModConfig.debug) {
                DebugLogger.log("[VerifyBypass] === All Items Debug (count=" + itemLabels.size() + ") ===");
                for (Object itemLabel : itemLabels) {
                    printItemDebugInfo(itemLabel);
                }
                DebugLogger.log("[VerifyBypass] === End All Items Debug ===");
            }

            Field verifyCodesField = gui.getClass().getDeclaredField("verifyCodes");
            verifyCodesField.setAccessible(true);
            List<?> verifyCodes = (List<?>) verifyCodesField.get(gui);
            if (verifyCodes == null || verifyCodes.isEmpty()) return;

            Object verifyCode = verifyCodes.get(0);

            // 尝试文本验证码（无需 OCR）
            Field contentField = verifyCode.getClass().getDeclaredField("content");
            contentField.setAccessible(true);
            String textContent = (String) contentField.get(verifyCode);
            if (textContent != null && !textContent.isEmpty()) {
                ocrRunning = true;
                processResult(gui, textContent, itemLabels, 0);
                return;
            }

            BufferedImage image = extractImage(verifyCode);
            if (image == null) return;

            if (ModConfig.debug) {
                DebugLogger.log("[VerifyBypass] GUI opened, items=" + itemLabels.size() + ", starting OCR...");
            }

            ocrRunning = true;
            OCRService.recognize(image, (text, tokens) -> {
                Minecraft.getMinecraft().addScheduledTask(() -> {
                    ocrRunning = false;
                    // OCR 失败时始终关闭 GUI 并恢复 Baritone，不管 GUI 是否还在
                    if (text == null || text.isEmpty()) {
                        sendChat("\u00a7c[\u9a8c\u8bc1\u52a9\u624b] OCR \u8bc6\u522b\u5931\u8d25\uff0c\u81ea\u52a8\u5173\u95ed");
                        closeGui();
                        resumeBaritone();
                        return;
                    }
                    // GUI 可能已关闭，检查是否还是同一个 GUI
                    if (gui != currentVerifyGui) {
                        if (ModConfig.debug) {
                            DebugLogger.log("[VerifyBypass] GUI closed before OCR done, ignoring result");
                        }
                        return;
                    }
                    // DeepSeek OCR 后处理：无提示词约束，必须严格校验为 6 个汉字并切分为 w1/w2/w3
                    final String finalText;
                    if (OCRService.isDeepSeekOCR(ModelManager.getActiveModel())) {
                        String normalized = normalizeDeepSeekResult(text);
                        if (normalized == null) {
                            sendChat("\u00a7c[\u9a8c\u8bc1\u52a9\u624b] DeepSeek \u8bc6\u522b\u7ed3\u679c\u5f02\u5e38\uff0c\u91cd\u65b0\u5f00\u59cb\u9a8c\u8bc1");
                            closeGui();
                            resumeBaritone();
                            return;
                        }
                        finalText = normalized;
                        sendChat("\u00a7e[\u9a8c\u8bc1\u52a9\u624b] DeepSeek \u6821\u51c6: " + finalText);
                    } else {
                        // 在聊天框打印 AI 原始回复，方便排查是 AI 问题还是匹配问题
                        sendChat("\u00a7e[\u9a8c\u8bc1\u52a9\u624b] AI\u8bc6\u522b: " + text);
                        finalText = text;
                    }
                    if (ModConfig.debug) {
                        DebugLogger.log("[VerifyBypass] OCR result: " + finalText);
                    }
                    processResult(gui, finalText, itemLabels, tokens);
                });
            });

        } catch (Exception e) {
            ocrRunning = false;
            DebugLogger.err("VerifyHandler exception", e);
        }
    }

    private String normalizeDeepSeekResult(String text) {
        if (text == null) return null;
        DebugLogger.log("[VerifyBypass] DeepSeek raw text before normalize: " + text);
        // 提取 <|ref|> 标签内的文本（DeepSeek OCR 的 grounding 格式）
        String extracted = text;
        int refStart = text.indexOf("<|ref|>");
        int refEnd = text.indexOf("<|/ref|>");
        if (refStart >= 0 && refEnd > refStart) {
            extracted = text.substring(refStart + 7, refEnd);
        }
        // 去除所有空白字符和常见干扰符号
        String cleaned = extracted.replaceAll("\\s+", "").replaceAll("[^\\u4e00-\\u9fa5]", "");
        DebugLogger.log("[VerifyBypass] DeepSeek extracted chars: '" + extracted + "', cleaned Chinese: '" + cleaned + "', length=" + cleaned.length());
        // 必须是 6 个中文字符（3 个中文词，每词 2 字）
        if (cleaned.length() != 6) {
            return null;
        }
        // 按每 2 个字切开
        String w1 = cleaned.substring(0, 2);
        String w2 = cleaned.substring(2, 4);
        String w3 = cleaned.substring(4, 6);
        // 检查每个词是否都在已知列表中
        if (!NAME_TO_REGISTRY.containsKey(w1) || !NAME_TO_REGISTRY.containsKey(w2) || !NAME_TO_REGISTRY.containsKey(w3)) {
            DebugLogger.log("[VerifyBypass] DeepSeek word not in list: w1=" + w1 + ", w2=" + w2 + ", w3=" + w3);
            return null;
        }
        DebugLogger.log("[VerifyBypass] DeepSeek normalized: " + w1 + "/" + w2 + "/" + w3);
        return w1 + "/" + w2 + "/" + w3;
    }

    private BufferedImage extractImage(Object verifyCode) {
        try {
            Field contentTextureField = verifyCode.getClass().getDeclaredField("contentTexture");
            contentTextureField.setAccessible(true);
            byte[] contentTexture = (byte[]) contentTextureField.get(verifyCode);
            if (contentTexture != null && contentTexture.length > 0) {
                return ImageIO.read(new GZIPInputStream(new ByteArrayInputStream(contentTexture)));
            }
        } catch (Exception e) {
            DebugLogger.err("VerifyHandler exception", e);
        }
        return null;
    }

    private void processResult(GuiScreen gui, String text, List<?> itemLabels, int tokens) {
        try {
            String[] words = text.split("[/\\,\\s\u3001]+");
            List<String> wordList = new ArrayList<>();
            for (String w : words) {
                w = w.trim();
                if (!w.isEmpty()) wordList.add(w);
            }
            if (wordList.size() < 3) {
                sendChat("\u00a7c[\u9a8c\u8bc1\u52a9\u624b] OCR \u7ed3\u679c\u683c\u5f0f\u4e0d\u6b63\u786e\uff0c\u81ea\u52a8\u5173\u95ed");
                closeGui();
                return;
            }

            List<Object> sortedItems = new ArrayList<>(itemLabels);
            sortedItems.sort((a, b) -> {
                try {
                    Method getX = a.getClass().getMethod("getX");
                    int xA = (Integer) getX.invoke(a);
                    int xB = (Integer) getX.invoke(b);
                    return Integer.compare(xA, xB);
                } catch (Exception e) {
                    return 0;
                }
            });

            if (ModConfig.debug) {
                DebugLogger.log("[VerifyBypass] Words to match: " + wordList);
            }
            // 新的匹配策略：对每个 word，在所有物品中找最佳匹配，避免子串误匹配和重复匹配
            List<ItemMatch> matches = matchAllItems(sortedItems, wordList);

            if (ModConfig.debug) {
                DebugLogger.log("[VerifyBypass] Matches count=" + matches.size() + ", matches=" + matches);
            }

            if (matches.size() < 3) {
                sendChat("\u00a7c[\u9a8c\u8bc1\u52a9\u624b] \u53ea\u5339\u914d\u5230 " + matches.size() + " \u4e2a\u7269\u54c1\uff0c\u81ea\u52a8\u5173\u95ed");
                closeGui();
                return;
            }

            List<ItemMatch> toClick = matches;

            // 计算绘制坐标和点击坐标
            currentDrawTargets.clear();
            try {
                Field leftField = gui.getClass().getField("left");
                Field topField = gui.getClass().getField("top");
                int left = (Integer) leftField.get(gui);
                int top = (Integer) topField.get(gui);
                for (int i = 0; i < toClick.size(); i++) {
                    ItemMatch match = toClick.get(i);
                    for (Object itemLabel : sortedItems) {
                        Method getIdMethod = itemLabel.getClass().getMethod("getId");
                        String id = (String) getIdMethod.invoke(itemLabel);
                        if (!id.equals(match.id)) continue;
                        Method getX = itemLabel.getClass().getMethod("getX");
                        Method getY = itemLabel.getClass().getMethod("getY");
                        int x = (Integer) getX.invoke(itemLabel);
                        int y = (Integer) getY.invoke(itemLabel);
                        float scale = 1.0f;
                        try {
                            Method getScale = itemLabel.getClass().getMethod("getScale");
                            scale = (Float) getScale.invoke(itemLabel);
                        } catch (Exception ignored) {}
                        int size = Math.round(16.0f * scale);
                        int boxX = left + x;
                        int boxY = top + y;
                        // 方框保持在原位置
                        currentDrawTargets.add(new DrawTarget(boxX, boxY, size, DRAW_COLORS[i % DRAW_COLORS.length], i + 1, match.displayName));
                        // 点击坐标 = 十字架中心
                        match.clickX = boxX + size / 2;
                        match.clickY = boxY + size * 5 / 4;
                        break;
                    }
                }
            } catch (Exception e) {
                DebugLogger.err("VerifyHandler exception", e);
            }

            if (ModConfig.clickButtons) {
                Field buttonsField = getButtonListField(gui);
                buttonsField.setAccessible(true);
                List<?> buttons = (List<?>) buttonsField.get(gui);
                clickButtonsSeq(gui, toClick, sortedItems, buttons, 0, tokens);
            } else {
                clickItemsSeq(gui, toClick, 0, tokens);
            }

        } catch (Exception e) {
            DebugLogger.err("VerifyHandler exception", e);
            sendChat("\u00a7c[\u9a8c\u8bc1\u52a9\u624b] \u5904\u7406\u9a8c\u8bc1\u65f6\u51fa\u9519\uff0c\u81ea\u52a8\u5173\u95ed");
            closeGui();
        }
    }

    private Field getButtonListField(GuiScreen gui) {
        Class<?> clazz = gui.getClass();
        while (clazz != null) {
            try {
                return clazz.getDeclaredField("field_146292_n");
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            }
        }
        return null;
    }

    /**
     * 对每个 word，通过映射表转换为 registryPath，在物品中精确匹配。
     * 只比较 registryPath（材质），完全忽略被网易魔改的 displayName。
     * 确保每个 word 只匹配一个物品，每个物品只被一个 word 匹配。
     */
    private List<ItemMatch> matchAllItems(List<Object> sortedItems, List<String> words) {
        List<ItemMatch> matches = new ArrayList<>();
        Set<String> usedItemIds = new HashSet<>();

        // 预提取所有物品信息（只关心 registryPath）
        List<ItemInfo> itemInfos = new ArrayList<>();
        for (Object itemLabel : sortedItems) {
            try {
                Field itemStackField = itemLabel.getClass().getDeclaredField("itemStack");
                itemStackField.setAccessible(true);
                ItemStack stack = (ItemStack) itemStackField.get(itemLabel);
                if (stack == null) continue;

                Method getIdMethod = itemLabel.getClass().getMethod("getId");
                String id = (String) getIdMethod.invoke(itemLabel);

                String registryPath = getRegistryPath(stack);

                itemInfos.add(new ItemInfo(id, registryPath));
            } catch (Exception e) {
                DebugLogger.err("VerifyHandler exception", e);
            }
        }

        if (ModConfig.debug) {
            for (ItemInfo info : itemInfos) {
                DebugLogger.log("[VerifyBypass] ItemInfo id=" + info.id + " registryPath=" + info.registryPath);
            }
        }

        for (int wordIdx = 0; wordIdx < words.size(); wordIdx++) {
            String word = words.get(wordIdx);
            String targetRegistry = NAME_TO_REGISTRY.get(word);
            if (targetRegistry == null || targetRegistry.isEmpty()) {
                if (ModConfig.debug) {
                    DebugLogger.log("[VerifyBypass] No registry mapping for word='" + word + "'");
                }
                continue;
            }

            ItemMatch bestMatch = null;
            ItemInfo bestInfo = null;

            for (ItemInfo info : itemInfos) {
                if (usedItemIds.contains(info.id)) continue;

                if (targetRegistry.equalsIgnoreCase(info.registryPath)) {
                    bestMatch = new ItemMatch(info.id, wordIdx, info.registryPath);
                    bestInfo = info;
                    break; // 精确匹配，直接命中
                }
            }

            if (bestMatch != null) {
                matches.add(bestMatch);
                usedItemIds.add(bestInfo.id);
                if (ModConfig.debug) {
                    DebugLogger.log("[VerifyBypass] Match word='" + word + "' -> registry='" + targetRegistry + "' -> id=" + bestMatch.id);
                }
            } else {
                if (ModConfig.debug) {
                    DebugLogger.log("[VerifyBypass] No item found for word='" + word + "' registry='" + targetRegistry + "'");
                }
            }
        }

        // 按 wordIndex 排序，确保点击顺序和 OCR 词顺序一致
        matches.sort(Comparator.comparingInt(m -> m.wordIndex));
        return matches;
    }

    private static class ItemInfo {
        final String id, registryPath;
        ItemInfo(String id, String registryPath) {
            this.id = id; this.registryPath = registryPath;
        }
    }

    /**
     * 获取 ItemStack 的 registry path（如 "bone", "anvil"）。
     * 使用 SRG 名 func_110623_a 反射 ResourceLocation.getPath()，适配 obfuscated 环境。
     */
    private String getRegistryPath(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return "";
        try {
            Method getRegistryName = stack.getItem().getClass().getMethod("getRegistryName");
            Object resLoc = getRegistryName.invoke(stack.getItem());
            if (resLoc == null) return "";

            // 先尝试 SRG 名（obfuscated 环境）
            try {
                Method getPath = resLoc.getClass().getMethod("func_110623_a");
                return (String) getPath.invoke(resLoc);
            } catch (Exception ignored) {}

            // 再尝试正常名（deobfuscated 环境）
            try {
                Method getPath = resLoc.getClass().getMethod("getResourcePath");
                return (String) getPath.invoke(resLoc);
            } catch (Exception ignored) {}

            // 最后尝试 getPath()
            try {
                Method getPath = resLoc.getClass().getMethod("getPath");
                return (String) getPath.invoke(resLoc);
            } catch (Exception ignored) {}

        } catch (Exception e) {
            if (ModConfig.debug) {
                DebugLogger.log("[VerifyBypass] getRegistryPath failed: " + e);
            }
        }
        return "";
    }

    private String getItemDisplayName(ItemStack stack) {
        // Try multiple method names due to obfuscation differences
        String[] methodNames = {"getDisplayName", "func_82833_r"};
        for (String name : methodNames) {
            try {
                Method m = ItemStack.class.getMethod(name);
                return (String) m.invoke(stack);
            } catch (Exception ignored) {
            }
        }
        // Fallback: try Item.getItemStackDisplayName
        try {
            Method m = stack.getItem().getClass().getMethod("func_77653_i", ItemStack.class);
            return (String) m.invoke(stack.getItem(), stack);
        } catch (Exception ignored) {
        }
        // Last resort
        return stack.toString();
    }

    private void printItemDebugInfo(Object itemLabel) {
        try {
            Field itemStackField = itemLabel.getClass().getDeclaredField("itemStack");
            itemStackField.setAccessible(true);
            ItemStack stack = (ItemStack) itemStackField.get(itemLabel);
            if (stack == null) {
                DebugLogger.log("[VerifyBypass] === Item Debug (null stack) ===");
                return;
            }
            Method getIdMethod = itemLabel.getClass().getMethod("getId");
            String id = (String) getIdMethod.invoke(itemLabel);

            DebugLogger.log("[VerifyBypass] === Item Debug id=" + id + " ===");
            // displayName
            String displayName = getItemDisplayName(stack);
            DebugLogger.log("[VerifyBypass]   displayName: " + displayName);
            // registryName
            try {
                Method getRegistryName = stack.getItem().getClass().getMethod("getRegistryName");
                Object resLoc = getRegistryName.invoke(stack.getItem());
                DebugLogger.log("[VerifyBypass]   registryName: " + resLoc);
                try {
                    Method getPath = resLoc.getClass().getMethod("getResourcePath");
                    DebugLogger.log("[VerifyBypass]   resourcePath: " + getPath.invoke(resLoc));
                } catch (Exception ignored) {}
            } catch (Exception ignored) {}
            // unlocalizedName
            try {
                Method getUnlocalizedName = stack.getItem().getClass().getMethod("getUnlocalizedName");
                DebugLogger.log("[VerifyBypass]   unlocalizedName: " + getUnlocalizedName.invoke(stack.getItem()));
            } catch (Exception e) {
                try {
                    Method getUnlocalizedName = stack.getItem().getClass().getMethod("func_77657_t");
                    DebugLogger.log("[VerifyBypass]   unlocalizedName(SRG): " + getUnlocalizedName.invoke(stack.getItem()));
                } catch (Exception ignored) {}
            }
            // itemDamage / metadata
            try {
                Method getItemDamage = ItemStack.class.getMethod("getItemDamage");
                DebugLogger.log("[VerifyBypass]   itemDamage: " + getItemDamage.invoke(stack));
            } catch (Exception ignored) {}
            DebugLogger.log("[VerifyBypass] === End Item Debug ===");
        } catch (Exception e) {
            DebugLogger.err("VerifyHandler exception", e);
        }
    }

    private void clickItemsSeq(GuiScreen gui, List<ItemMatch> matches, int index, int tokens) {
        if (!isAIEnabled()) return;
        if (index >= matches.size()) {
            sendChat("\u00a7a[\u9a8c\u8bc1\u52a9\u624b] \u9a8c\u8bc1\u5b8c\u6210\uff01\u672c\u6b21\u6d88\u8017 Token: " + tokens);
            playSuccessSound();
            // 先关 GUI，关完再开背包，避免两个 Timer 时序冲突
            scheduleNext(() -> {
                closeGui();
                if (ModConfig.openInventoryAfterVerify) {
                    scheduleNext(() -> openInventory(), ModConfig.openInventoryDelay);
                }
            }, ModConfig.closeGuiDelay);
            return;
        }

        ItemMatch match = matches.get(index);

        // 保险1: 网易 response 反射
        try {
            Method responseMethod = gui.getClass().getMethod("response", Object[].class);
            Object[] params = new Object[]{
                    "responseType", "element",
                    "id", match.id,
                    "elementType", "item_label",
                    "mouseButton", 0
            };
            responseMethod.invoke(gui, new Object[]{params});
            if (ModConfig.debug) {
                DebugLogger.log("[VerifyBypass] [response] " + match.displayName + " id=" + match.id);
            }
        } catch (Exception ignored) {}

        // 保险2: Minecraft mouseClicked 反射（纯游戏内点击，不抢鼠标）
        try {
            Method m = gui.getClass().getMethod("func_73864_a", int.class, int.class, int.class);
            m.invoke(gui, match.clickX, match.clickY, 0);
            if (ModConfig.debug) {
                DebugLogger.log("[VerifyBypass] [mouseClicked] (" + match.clickX + ", " + match.clickY + ")");
            }
        } catch (Exception ignored) {}

        scheduleNext(() -> clickItemsSeq(gui, matches, index + 1, tokens));
    }

    private void clickButtonsSeq(GuiScreen gui, List<ItemMatch> matches, List<?> sortedItems, List<?> buttons, int index, int tokens) {
        if (!isAIEnabled()) return;
        if (index >= matches.size()) {
            sendChat("\u00a7a[\u9a8c\u8bc1\u52a9\u624b] \u9a8c\u8bc1\u5b8c\u6210\uff01\u672c\u6b21\u6d88\u8017 Token: " + tokens);
            playSuccessSound();
            // 先关 GUI，关完再开背包，避免两个 Timer 时序冲突
            scheduleNext(() -> {
                closeGui();
                if (ModConfig.openInventoryAfterVerify) {
                    scheduleNext(() -> openInventory(), ModConfig.openInventoryDelay);
                }
            }, ModConfig.closeGuiDelay);
            return;
        }

        ItemMatch match = matches.get(index);
        try {
            Object targetButton = findButtonForItem(buttons, match, sortedItems);

            if (targetButton != null) {
                Method getElementIdMethod = targetButton.getClass().getMethod("getElementId");
                String buttonId = (String) getElementIdMethod.invoke(targetButton);

                Method responseMethod = gui.getClass().getMethod("response", Object[].class);
                Object[] params = new Object[]{
                        "responseType", "element",
                        "id", buttonId,
                        "elementType", "button"
                };
                responseMethod.invoke(gui, new Object[]{params});

                if (ModConfig.debug) {
                    DebugLogger.log("[VerifyBypass] response button: " + buttonId);
                }
            } else {
                Method responseMethod = gui.getClass().getMethod("response", Object[].class);
                Object[] params = new Object[]{
                        "responseType", "element",
                        "id", match.id,
                        "elementType", "item_label",
                        "mouseButton", 0
                };
                responseMethod.invoke(gui, new Object[]{params});
            }

            scheduleNext(() -> clickButtonsSeq(gui, matches, sortedItems, buttons, index + 1, tokens));
        } catch (Exception e) {
            DebugLogger.err("VerifyHandler exception", e);
        }
    }

    private Object findButtonForItem(List<?> buttons, ItemMatch match, List<?> sortedItems) {
        try {
            int itemIndex = -1;
            for (int i = 0; i < sortedItems.size(); i++) {
                Method getId = sortedItems.get(i).getClass().getMethod("getId");
                String id = (String) getId.invoke(sortedItems.get(i));
                if (id != null && id.equals(match.id)) {
                    itemIndex = i;
                    break;
                }
            }
            if (itemIndex < 0) return null;

            List<Object> guiButtons = new ArrayList<>();
            for (Object btn : buttons) {
                if (btn.getClass().getName().contains("CGuiButton")) {
                    guiButtons.add(btn);
                }
            }
            guiButtons.sort((a, b) -> {
                try {
                    Field xField = getXField(a);
                    xField.setAccessible(true);
                    int xA = (Integer) xField.get(a);
                    int xB = (Integer) xField.get(b);
                    return Integer.compare(xA, xB);
                } catch (Exception e) {
                    return 0;
                }
            });

            if (itemIndex < guiButtons.size()) {
                return guiButtons.get(itemIndex);
            }
        } catch (Exception e) {
            DebugLogger.err("VerifyHandler exception", e);
        }
        return null;
    }

    private Field getXField(Object obj) {
        Class<?> clazz = obj.getClass();
        while (clazz != null) {
            try {
                return clazz.getDeclaredField("field_146128_h");
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            }
        }
        return null;
    }

    private void scheduleNext(Runnable task) {
        scheduleNext(task, ModConfig.clickDelay);
    }

    private void scheduleNext(Runnable task, long delayMs) {
        new Timer().schedule(new TimerTask() {
            @Override
            public void run() {
                Minecraft.getMinecraft().addScheduledTask(task);
            }
        }, delayMs);
    }

    public static void toggleAI() {
        toggleAI(false);
    }

    public static void toggleAI(boolean fromSync) {
        toggleAIState();
        Minecraft mc = Minecraft.getMinecraft();

        if (!fromSync) {
            SyncManager.setState(isAIEnabled());
        }

        if (isAIEnabled()) {
            if (mc.player != null) {
                mc.player.sendMessage(new TextComponentString("\u00a7a[VerifyBypass] AI \u5df2\u5f00\u542f"));
            }
            try {
                Class<?> baritoneAPIClass = Class.forName(getBaritoneClass());
                Object provider = baritoneAPIClass.getMethod("getProvider").invoke(null);
                Object primaryBaritone = provider.getClass().getMethod("getPrimaryBaritone").invoke(provider);
                Object commandManager = primaryBaritone.getClass().getMethod("getCommandManager").invoke(primaryBaritone);
                commandManager.getClass().getMethod("execute", String.class).invoke(commandManager, "resume");
            } catch (ClassNotFoundException ignored) {
            } catch (Exception e) {
                if (ModConfig.debug) DebugLogger.err("VerifyHandler exception", e);
            }
        } else {
            if (mc.player != null) {
                mc.player.sendMessage(new TextComponentString("\u00a7c[VerifyBypass] AI \u5df2\u5173\u95ed\uff0c\u4eba\u673a\u9a8c\u8bc1\u5c06\u4e0d\u518d\u81ea\u52a8\u5904\u7406"));
            }
            // \u5173\u95ed AI \u65f6\u6e05\u7406\u6240\u6709\u9a8c\u8bc1\u72b6\u6001
            if (INSTANCE != null) {
                if (INSTANCE.currentVerifyGui != null) {
                    INSTANCE.closeGui();
                    INSTANCE.currentVerifyGui = null;
                }
                INSTANCE.ocrRunning = false;
                INSTANCE.processingGuis.clear();
                INSTANCE.currentDrawTargets.clear();
            }
            try {
                Class<?> baritoneAPIClass = Class.forName(getBaritoneClass());
                Object provider = baritoneAPIClass.getMethod("getProvider").invoke(null);
                Object primaryBaritone = provider.getClass().getMethod("getPrimaryBaritone").invoke(provider);
                Object commandManager = primaryBaritone.getClass().getMethod("getCommandManager").invoke(primaryBaritone);
                commandManager.getClass().getMethod("execute", String.class).invoke(commandManager, "pause");
            } catch (ClassNotFoundException ignored) {
            } catch (Exception e) {
                if (ModConfig.debug) DebugLogger.err("VerifyHandler exception", e);
            }
        }
    }

    private void playSuccessSound() {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.player != null) {
                mc.player.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
            }
        } catch (Exception e) {
            DebugLogger.err("VerifyHandler exception", e);
        }
    }

    private void closeGui() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player != null) {
            mc.player.closeScreen();
        }
    }

    private void openInventory() {
        if (!ModConfig.openInventoryAfterVerify) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player != null) {
            mc.displayGuiScreen(new GuiInventory(mc.player));
        }
    }

    private void sendChat(String message) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player != null) {
            mc.player.sendMessage(new TextComponentString(message));
        }
    }

    private static class ItemMatch {
        final String id;
        final int wordIndex;
        final String displayName;
        int clickX = -1;
        int clickY = -1;

        ItemMatch(String id, int wordIndex, String displayName) {
            this.id = id;
            this.wordIndex = wordIndex;
            this.displayName = displayName;
        }

        @Override
        public String toString() {
            return "ItemMatch{id='" + id + "', wordIndex=" + wordIndex + ", displayName='" + displayName + "', click=(" + clickX + "," + clickY + ")}";
        }
    }

    @SubscribeEvent
    public void onDrawScreen(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (currentDrawTargets.isEmpty()) return;
        GuiScreen gui = event.getGui();
        if (gui == null || !gui.getClass().getName().equals(getGuiClass())) return;

        Minecraft mc = Minecraft.getMinecraft();
        ScaledResolution sr = new ScaledResolution(mc);
        int factor = sr.getScaleFactor();

        GlStateManager.pushMatrix();
        GlStateManager.translate(0, 0, 500); // 确保在最上层

        for (DrawTarget dt : currentDrawTargets) {
            int x = dt.screenX;
            int y = dt.screenY;
            int s = dt.size;
            int c = dt.color;

            // 画外框（保持在原位置）
            drawBorder(x, y, x + s, y + s, c);

            // 十字架和点击位置向下偏移 size * 5/4（超出方框底部）
            int offsetY = s * 5 / 4;
            int cx = x + s / 2;
            int cy = y + offsetY;

            // 画中心十字架（标识实际点击位置）
            int crossLen = Math.max(s / 2 + 4, 10);
            int crossThick = 2;
            int crossColor = 0xFFFFFFFF; // 白色十字
            // 水平线
            GuiScreen.drawRect(cx - crossLen, cy - crossThick / 2, cx + crossLen, cy + crossThick / 2, crossColor);
            // 垂直线
            GuiScreen.drawRect(cx - crossThick / 2, cy - crossLen, cx + crossThick / 2, cy + crossLen, crossColor);
            // 中心点
            GuiScreen.drawRect(cx - 2, cy - 2, cx + 2, cy + 2, c);

            // 画序号背景（放在偏移后的位置旁）
            String label = String.valueOf(dt.order);
            int labelWidth = mc.fontRenderer.getStringWidth(label);
            GuiScreen.drawRect(x - 2, cy - 12, x + labelWidth + 2, cy, 0xAA000000);
            mc.fontRenderer.drawStringWithShadow(label, x, cy - 10, c);
        }

        GlStateManager.popMatrix();
    }

    private void drawBorder(int left, int top, int right, int bottom, int color) {
        // 上
        GuiScreen.drawRect(left, top, right, top + 2, color);
        // 下
        GuiScreen.drawRect(left, bottom - 2, right, bottom, color);
        // 左
        GuiScreen.drawRect(left, top, left + 2, bottom, color);
        // 右
        GuiScreen.drawRect(right - 2, top, right, bottom, color);
    }
}
