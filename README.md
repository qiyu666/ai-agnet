# Agentic — 安卓 AI 开发 Agent

一个用 **Kotlin + Jetpack Compose** 写的安卓 AI Agent：界面现代、流式对话、工具调用、多模型、可自定义外观。
支持任意 **OpenAI 兼容** 接口（OpenAI / DeepSeek / Kimi / 通义千问 / 智谱 / Groq / OpenRouter / Ollama / 自建端点）。

## ✨ 功能

- **流式对话**：SSE 逐字输出，可随时停止
- **Markdown 渲染**：标题、列表、引用、表格结构、行内样式，代码块带语言标签与一键复制
- **多对话管理**：新建 / 重命名 / 删除 / 搜索 / 导出与导入 JSON 备份
- **Agent 模式**（function calling 多步循环）：
  - `calculator` 计算器（四则、括号、乘方、sqrt/sin/cos/log 等）
  - `get_current_time` 当前时间（可指定时区）
  - `web_search` 联网搜索（SearXNG）
  - `read_url` 读取网页正文
  - 工具调用过程以卡片展示，折叠式「深度思考」面板
- **AI 编程 / 工作区**（内置 proot，arm64）：
  - 文件工具：`list_dir`、`read_file`、`write_file`、`delete_file`、`move_file`、`make_dir`、`search_files`（限定在应用工作区）
  - 终端：`execute_shell` 在用户安装的 rootfs 里以 `proot -0` 执行命令（python3/node/gcc/git/apt/apk…），工作区挂载到 `/root/workspace`
  - `list_roots` 查看已安装 rootfs；首页「终端」按钮进入**工作区**页：下载 Alpine / Ubuntu / Arch rootfs（清华/阿里镜像或自定义 URL）、设为默认、删除、内置终端（持久 shell 会话：跨命令保留目录/环境，输出实时流式，可重启/清屏；AI 的 execute_shell 与 Git 面板仍走一次性执行）
  - rootfs 由用户自行下载（Alpine 约 4MB、Ubuntu 约 30MB、Arch 约 830MB），解压到应用私有目录
- **多模型预设**：OpenAI、DeepSeek、Kimi、通义千问、智谱、Groq、OpenRouter、Ollama、自定义 Base URL
- **深度思考**：显示 `reasoning_content`（DeepSeek R1 等）
- **语音输入**：调用系统语音识别（中文）
- **外观**：现代化 Material 3 风格（无边框大圆角卡片、首页 Hero 卡 + 快捷入口、悬浮药丸输入栏、全局圆润形状与更大字号层级），5 套主题预设含 **Material You 动态取色**（Android 12+）；融合 jieapi/aicode 的设计语言 —— 4 套主题预设（品牌蓝 / 咖啡 / 石墨 / 森林，浅深双模式）、扁平文档流式聊天（用户药丸、1px 细线分隔、代码内容卡）、7 套终端配色（Termius / GitHub / Dracula / One Dark / Monokai 等），边到边界面
- **可调参数**：temperature、top_p、最大 Token、系统提示词、最大代理步数
- **隐私**：API Key 与对话只保存在本机（Room + 本地 JSON），不经过任何第三方服务器

## 🚀 构建 APK（GitHub Actions）

1. 在 GitHub 新建仓库，把本项目推到 `main`（或 `master`）分支。
2. 推送后 **Actions → Build APK** 自动开始（也可在 Actions 页手动 Run workflow）。
3. 构建完成后，在运行详情页底部 **Artifacts** 下载 `Agentic-APK`：
   - `app-debug.apk`：调试签名，可直接安装测试；
   - 如果配置了签名 Secrets，还会多一个已签名的 release 包。

### 可选：把默认 API 配置写进 APK（Secrets）

想让装好就能直接用，可以在 **Secrets** 里再添加这几个（都可选）：

| Secret | 示例 |
| --- | --- |
| `LLM_API_KEY` | `sk-xxxx` |
| `LLM_BASE_URL` | `https://api.deepseek.com/v1` |
| `LLM_MODEL` | `deepseek-chat` |
| `LLM_PROVIDER` | `deepseek` |

构建时这些值会写进 APK 的默认配置，首次打开无需再填。
⚠️ 注意：写在 APK 里的 Key 可以被反编译提取，请只在自己的仓库/设备使用；如果是公开仓库，建议不配置，改为首次打开时手动填写。

### 可选：正式签名（Secrets，推荐配置）

**签名密钥不进仓库**：CI 从 Secrets 读取 keystore，debug 与 release 都用它签名，这样每次构建的 APK 签名一致、可以直接覆盖安装（没配 Secrets 时 AGP 会用临时调试密钥，签名每次都变）。

在本机生成 keystore：

```bash
keytool -genkeypair -v -keystore release.jks -alias agentic -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 release.jks > release.b64   # macOS 用 base64 -i release.jks -o release.b64
```

在仓库 **Settings → Secrets and variables → Actions** 添加：

| Secret | 内容 |
| --- | --- |
| `KEYSTORE_BASE64` | `release.b64` 的全文 |
| `KEYSTORE_PASSWORD` | keystore 密码 |
| `KEY_ALIAS` | `agentic` |
| `KEY_PASSWORD` | key 密码 |

之后 workflow 会自动构建并上传已签名的 release APK。

### 本地构建（可选）

需要 JDK 17、Gradle 8.7 与 Android SDK 34，在 `local.properties` 里写 `sdk.dir=/path/to/android-sdk`，执行：

```bash
./gradlew assembleDebug      # 有 wrapper 时
# 或
gradle assembleDebug
```

## 📱 使用

1. 安装并打开 App → 选择模型服务（如 DeepSeek）→ 填 API Key → **开始使用**。
2. 在设置里可在 **Agent 模式 / 标准模式** 间切换（Agent 模式会调用工具）。
3. 设置页可改 Base URL、模型、temperature / top_p / 最大 Token、系统提示词、外观与 SearXNG 实例。
4. 联网搜索默认使用 `https://searx.be`；公共实例常限流，建议自建 SearXNG 并在设置里填写（需要开启 JSON 输出）。

## 🎨 界面设计

外观部分融合了 [jieapi/AiCode](https://github.com/jieapi/AiCode)（MIT）的设计语言，但没有照搬其实现：
- 4 套主题预设（品牌蓝 / 咖啡 / 石墨 / 森林），每套含浅色与深色种子色，其余 Material 色槽由种子推导
- 扁平文档流式聊天：用户消息是主题容器色药丸，助手正文直接铺在页面底上，1px 细线做唯一分隔，代码/内容块才升级为带描边的卡片
- 7 套终端配色（Termius 深蓝 / GitHub 亮 / Dracula / One Dark / Monokai / GitHub 深 / 跟随外观）


- **文件管理器**（抽屉 → 文件管理）：浏览工作目录、新建文件/文件夹、重命名、删除；文本编辑保存；图片预览（自动降采样）、音频播放（mp3/wav/m4a 等）、视频播放（mp4/webm 等）
- **长期记忆**（抽屉 → 长期记忆）：记忆管理页 + AI 工具 `save_memory` / `list_memories` / `delete_memory`，记忆自动注入系统提示词
- **上下文压缩**：自动（接近上下文窗口时）与手动（聊天菜单「压缩上下文」）把旧消息总结为摘要；顶部显示 token 估算/窗口；摘要对备份导入导出兼容
- **工作目录**：设置里可自定义绝对路径（默认 `filesDir/workspace`），文件工具/终端/文件管理器共用
- **多 AI 供应商**：设置里可添加/保存多个供应商（各自独立的 Base URL、API Key、token 上限），每个供应商可添加多个模型（手动填写或从 /models 获取后点选加入，可移除），随时切换；配置自动兼容旧版单供应商数据
- **聊天页快速切换模型**：聊天顶栏的模型芯片点开即可跨供应商切换模型（显示各供应商已添加的模型列表）
- **模型能力**：设置里「获取模型列表」按钮（输入 Base URL + API Key 后可用）通过 `GET /models` 拉取模型；「自动检测上限」/模型元数据填上下文窗口与最大输出 token，并用于 max_tokens 与自动压缩判断
- **Git 面板**（工作区页）：初始化、状态、暂存全部、提交、日志、一键安装 git（在 rootfs 内执行）
- **界面**：侧边抽屉（类似 DSH Go）：新建对话、对话列表、文件管理、终端/Linux、长期记忆、设置；首页汉堡菜单打开

## ⚠️ 说明

- **AI 编程 / proot 需要 arm64 设备**（APK 内置 `arm64-v8a` 的 proot，其余 ABI 不打包）；`targetSdk` 设为 28 是为了允许在应用数据目录执行 rootfs 内的程序（Android 10+ 对 targetSdk ≥ 29 的应用禁止此行为，Termux 同理）。
- 首次使用编程功能前，请打开首页右上角「工作区」→ 下载一个 rootfs（Alpine 最小）。
- 文件工具只能访问应用工作区（`/data/data/com.agnet.app/files/workspace`）；AI 的 shell 命令只会在 rootfs 内执行。
- 「最大 Token」默认 **10,000,000**，表示不显式限制：大于 999,999 时请求不会携带 `max_tokens`（多数服务会拒绝超大值），实际上限由模型决定；想硬性限制可改成如 4096。
- 部分推理模型不支持工具调用（如 deepseek-reasoner），此时请关闭 Agent 模式或换模型。
- 语音输入依赖系统语音服务，部分设备可能不支持中文识别。
- 网络权限、录音权限在首次使用时请求；`usesCleartextTraffic` 已开启以便连接局域网 Ollama。

## 🗂 项目结构

```
app/src/main/java/com/agnet/app/
├── App.kt                  # Application：数据库、仓库、客户端
├── MainActivity.kt         # 入口与页面路由
├── api/                    # OpenAI 兼容客户端（SSE 流式 + 非流式兜底）、DTO、模型预设
├── agent/Tools.kt          # 工具：计算器/时间/搜索/读网页
├── data/                   # Room 实体/DAO、对话仓库、设置仓库
└── ui/
    ├── theme/Theme.kt      # 配色、强调色、主题
    ├── Markdown.kt         # 自研 Markdown 解析与渲染、代码块
    ├── chat/               # ChatScreen / ChatViewModel（Agent 循环）
    ├── HomeScreen.kt       # 对话列表、搜索、备份
    ├── SettingsScreen.kt   # 全部设置
    ├── WelcomeScreen.kt    # 首次配置引导
    └── Backup.kt           # 导入导出
```
