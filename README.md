# ⚠️ 该项目已停止支持 / Project Discontinued

> **本仓库作为历史代码开源留存，项目已完全停止维护。不再接受 Issues、PR、功能请求或技术支持。使用者需自行承担全部风险与责任。**
>
> **This repository is provided as-is for historical reference only. The project is fully discontinued. No Issues, PRs, feature requests, or technical support will be accepted. Use at your own risk.**

---

# VerifyBypass (Open-Source)

Minecraft Forge 1.12.2 客户端模组 + Spring Boot 授权服务端。

用于自动处理 AdventureWorld 模组的人机验证系统：通过 OCR/Vision API 识别验证码图片，并自动按顺序点击对应物品通过验证。

**开源版与商业版的区别**：
- 功能零删减，代码完整保留
- 所有第三方服务配置（AI API Key、服务器地址、AES 密钥等）需使用者自行填写
- **本项目不提供任何第三方 API 服务、不提供授权服务器、不提供卡密销售**

---

## 目录结构

```
mdk/                          # 客户端（Forge Mod）
├── src/main/java/com/example/verifybypass/
│   ├── VerifyBypassMod.java      # 模组入口
│   ├── VerifyHandler.java        # 核心逻辑：GUI监听、反射、点击序列
│   ├── OCRService.java           # OCR API HTTP 请求（含三级 Key 回退）
│   ├── ModelManager.java         # 模型管理（从配置动态加载）
│   ├── ModelConfig.java          # 模型配置数据结构
│   ├── ModConfig.java            # Forge 游戏内配置系统
│   ├── OpenSourceConfig.java     # 开源版统一配置加载器
│   ├── SecureConfig.java         # 运行时字符串解密（XOR 分片）
│   ├── LicenseManager.java       # 授权验证、HWID、心跳
│   ├── AntiDebug.java            # 反调试检测
│   ├── AntiHook.java             # 反 Hook 检测（Xposed/Frida/ByteBuddy）
│   ├── IntegrityChecker.java     # 关键类完整性校验
│   ├── DebugLogger.java          # 条件日志
│   └── VerifyBypassCommand.java  # /vb 命令
├── build.gradle                  # Gradle 构建 + Allatori 混淆
├── allatori.xml                  # Allatori 9.7 Demo 混淆配置
├── opensource.example.json       # 开源版配置模板
└── verifybypass-server/          # 服务端（Spring Boot）
    ├── src/main/resources/application.properties  # 服务端配置模板
    ├── src/main/java/com/verifybypass/server/
    └── pom.xml                   # Maven 构建
```

---

## 客户端构建

**要求：JDK 8**（`JAVA_HOME` 必须指向 `jdk1.8.0_202`，ForgeGradle 3.+ 不支持 JDK 17+）

```batch
set JAVA_HOME=C:\Program Files\Java\jdk1.8.0_202
gradlew.bat build --no-daemon
```

构建产物在 `mdk/build/libs/` 下。

如需 Allatori 混淆 + 自动部署：
```batch
gradlew.bat deployAll --no-daemon
```

---

## 服务端构建

**要求：JDK 17**

```batch
cd mdk\verifybypass-server
mvn package
java -jar target\verifybypass-server-1.0.0.jar
```

首次启动前，务必修改 `application.properties` 中的密钥：
```properties
verifybypass.aes-key=ChangeMeTo16CharKey
verifybypass.jwt-secret=ChangeMeToYourJwtSecretKeyHere
verifybypass.admin-key=ChangeMeToYourAdminKey
```

---

## 配置说明（开源版）

### 客户端配置

复制模板到游戏配置目录：
```
mdk/opensource.example.json
  → .minecraft/config/verifybypass/opensource.json
```

首次启动时如果配置不存在，模组会自动生成一份空模板。

**必须自行填写的配置项**：

| 配置项 | 说明 |
|--------|------|
| `server.baseUrl` | 你自己的授权服务器地址 |
| `server.aesKey` | 与服务器端一致的 16 字符 AES 密钥 |
| `models[].url` | AI API 地址（OpenAI 兼容格式或 PaddleOCR 格式） |
| `models[].key` | AI API Key（必填，支持 key/key2/key3 三级回退） |
| `models[].model` | 模型名称（如 `moonshot-v1-8k`、`gpt-4o` 等） |

支持任意 `format: "openai"` 的 API（Kimi、DeepSeek、GPT、自建服务等），也支持 `format: "paddle"` 的 OCR 服务。

### 服务端配置

编辑 `verifybypass-server/src/main/resources/application.properties`：

```properties
server.port=8088
verifybypass.aes-key=你的16字符AES密钥
verifybypass.jwt-secret=你的JWT密钥
verifybypass.admin-key=你的管理员密钥
```

---

## 游戏内命令

| 命令 | 说明 |
|------|------|
| `/vb switch <model>` | 切换模型 |
| `/vb status` | 查看当前状态 |
| `/vb list` | 列出可用模型 |
| `/vb delay <click\|close\|inv> <ms>` | 设置延迟 |
| `/vb openinv` | 切换自动开背包 |
| `/vb license` | 查看或输入授权卡密 |

---

## 安全机制（代码保留，使用者自行评估）

- **字符串加密**：`SecureConfig` 分片 XOR + Base64 运行时解密
- **反调试**：JVM 参数检测、Instrumentation 检测、JDWP 检测、定时攻击检测
- **反 Hook**：Xposed、Frida、Substrate、ByteBuddy、Jacoco 运行时检测
- **完整性校验**：启动时校验关键类 SHA-256 哈希
- **授权验证**：HWID 绑定、JWT Token、心跳、Nonce/Timestamp 防重放

---

## 免责声明

1. 本项目仅作为技术研究与学习交流用途开源。
2. **使用本代码进行的一切行为（包括但不限于搭建授权服务器、销售卡密、修改游戏行为）与原作者无关，原作者不承担任何法律责任。**
3. 本代码按原样（AS-IS）提供，不附带任何形式的担保。
4. 请遵守 Minecraft 最终用户许可协议（EULA）及相关法律法规。

---

## 许可证

本项目代码按原样开源，未附加特定开源许可证。您可自由查看、学习，但需自行承担使用风险。
