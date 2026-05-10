# VerifyBypass

**版本**: v1.1.0  
**游戏版本**: Minecraft 1.12.2 (Forge 14.23.5.2860)  
**适用环境**: 网易版 Minecraft 1.12.2 + Baritone

---

## 简介

VerifyBypass 是一个 Forge 1.12.2 客户端 Mod，用于自动识别并点击服务器验证 GUI 中的验证码物品。支持多 OCR API 后端，可热切换。

---

## 功能特性

- **全自动验证**: 检测验证 GUI → 截取验证码图片 → OCR 识别 → 自动点击对应物品 → 关闭 GUI
- **多模型支持**: 支持无限个 OCR 模型配置，通过 JSON 文件自由添加/删除
- **实时热切换**: 游戏内指令 `/verifybypass switch <模型名>` 即时切换后端
- **PP OCR 专属优化**: 对 PaddleOCR 使用 NEAREST_NEIGHBOR 超分辨率放大到 480×80，文字边缘锐利
- **Baritone 集成**: 验证期间自动 pause/resume Baritone，不打断原有任务
- **坐标自适应**: 自动适配 Windows DPI 缩放，Y 轴镜像修正，物理鼠标点击精准

---

## 安装

1. 将 `VerifyBypass-1.0.0.jar` 放入 `.minecraft/mods/` 目录
2. 确保已安装 Forge 1.12.2-14.23.5.2860
3. 首次启动会自动生成配置文件

---

## 配置文件

### 1. Forge 主配置 `.minecraft/config/verifybypass.cfg`

```ini
Enabled = true
API_Type = "PaddleOCR"          # 当前选用的模型名称，必须与 models.json 中的 name 一致
ClickDelayMs = 500
TimeoutMs = 15000
ClickButtons = false
Debug = false
```

### 2. 模型配置 `.minecraft/config/verifybypass_models.json`

**这是核心配置！** 你可以在这里添加任意数量的 OCR 模型。

```json
{
  "models": [
    {
      "name": "PaddleOCR",
      "format": "paddle",
      "url": "https://your-paddle-ocr-api.com/layout-parsing",
      "key": "your-token-here"
    },
    {
      "name": "Kimi",
      "format": "openai",
      "url": "https://api.moonshot.cn/v1/chat/completions",
      "key": "sk-xxxxxxxx",
      "model": "kimi-k2.5",
      "systemPrompt": "From banner, output exactly 3 words as `w1/w2/w3`. Must match List. If unreadable, missing, or unmatched, reply only `Error 1`. No extra text."
    }
  ]
}
```

#### format 字段说明

| format | 说明 | 适用场景 |
|--------|------|----------|
| `openai` | OpenAI 兼容格式（支持图片 vision） | Kimi、硅基流动、GPT-4V 等 |
| `paddle` | 飞桨 PaddleOCR layout-parsing | 自建 PP OCR 服务 |
| `baidu` | 百度 OCR 通用文字识别 | 百度智能云 OCR |

#### 各 format 所需字段

**openai**:
- `url` - API 端点
- `key` - API Key（Bearer Token）
- `model` - 模型名称
- `systemPrompt` - 系统提示词

**paddle**:
- `url` - layout-parsing 端点
- `key` - API Token（放在 Authorization: token xxx 头中）
- 不需要 `model` 和 `systemPrompt`

**baidu**:
- `url` - 百度 OCR API 地址
- `key` - access_token
- 不需要 `model` 和 `systemPrompt`

---

## 游戏内指令

| 指令 | 说明 |
|------|------|
| 指令 | 说明 |
|------|------|
| `/verifybypass switch <模型名>` | 切换到指定模型 |
| `/verifybypass delay [click\|close\|inv] [ms]` | 查看/设置各阶段延迟 |
| `/verifybypass list` | 列出所有可用模型 |
| `/verifybypass openinv` | 切换验证后自动开背包 |
| `/verifybypass status` | 查看当前模型、延迟、AI 状态 |
| `/verifybypass reload` | 重载配置 |

---

## 工作原理

1. 检测背包/箱子 GUI 是否为验证界面（通过 Slot 数量、窗口标题、物品特征判断）
2. 提取验证码区域图片（Slot 物品栏上方）
3. 根据当前激活模型的 `format` 调用对应 OCR API
4. PP OCR 专属：图片先放大到 480×80（NEAREST_NEIGHBOR，保留硬边缘）
5. PP OCR 后处理：严格检测返回是否为 6 个汉字，自动格式化为 `XX/XX/XX`
6. 通过 registryPath 精确匹配物品（网易魔改 displayName 不影响）
7. 物理鼠标点击对应物品（Y 轴镜像修正 + DPI 自适应）
8. 成功后自动按 ESC 关闭 GUI，Baritone 恢复运行

---

## 版本历史

### v1.1.0
- 三种延迟独立可配置（默认 50ms），指令 `/verifybypass delay`
- 添加 Z 热键快速开关 AI
- AI 关闭时 Baritone 暂停，验证 GUI 被忽略
- 验证成功后可选自动打开背包
- 默认模型改为 Kimi

### v1.0.0
- 初始版本
- 支持多 OCR API（OpenAI/Kimi、PaddleOCR、BaiduOCR）
- JSON 模型配置，不限个数
- PP OCR 480×80 NEAREST_NEIGHBOR 超分辨率
- Baritone pause/resume 集成
- 游戏内指令热切换

---

## 注意事项

- **网易版 displayName 被魔改**：本 Mod 完全基于 `registryPath` 匹配物品，不使用物品显示名
- **ResourceLocation 反射**：使用 SRG 名 `func_110623_a` 获取资源路径
- **Kimi temperature 限制**：Kimi 只支持 `temperature=1`，代码中已设置为 `0.1`（实际会被拒绝，但 Kimi 会忽略此参数）
- **首次启动**：会自动在 `config/` 目录生成默认的 `verifybypass_models.json`
