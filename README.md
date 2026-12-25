# ai-agnet — 安卓本地 Agent

为安卓开发的 ai-agnet 开发工具。

一个功能完善的 **Android 原生 AI Agent 应用**（Kotlin + Jetpack Compose）。
它连接任意 OpenAI 兼容的大模型接口，并通过工具调用在手机上读写文件、执行终端 / proot 命令、搜索文件、读写剪贴板、抓取网页，同时统计 token 用量。

## 功能

| 模块 | 说明 |
|---|---|
| 对话 (Agent 循环) | ReAct 式循环：模型 → 工具 → 结果回传 → 继续推理，支持流式输出、停止、清空 |
| 文件工具 | `read_file` 读（带行号）、`write_file` 写/追加、`delete_file` 删除、`list_dir` 列目录、`move_file` 移动/重命名、`make_dir` 新建目录 |
| 终端 | `execute_shell` 在手机上执行 shell；支持 **proot 模式**（选中已安装 rootfs 后以模拟 root 执行） |
| 搜索 | `search_files` 递归搜索文件内容 / 文件名（支持正则） |
| 剪贴板 | `clipboard_get` / `clipboard_set` |
| Token 统计 | 顶部实时估算 + 「Token」页：会话总量、按角色分布、累计 prompt/completion、LLM 调用次数、各工具调用次数 |
| 模型 / rootfs 管理 | 设置里一键**拉取模型列表**、**查询上下文/最大输出**（自动回填 max_tokens）；**内置 Alpine rootfs**，可下载 Debian/Ubuntu/Arch/Alpine（清华/阿里源）并设为 proot 默认 |
| 新会话 | 对话页顶栏「＋ 新会话」一键开新对话 |
| 网页 | `web_fetch` 抓取网页并粗略去 HTML 标签 |
| UI | 底部导航：对话 / 文件 / 终端 / Token / 设置；文件浏览可预览、删除、新建；运行日志可查 |
| 持久化 | API 配置、工作目录、shell、proot rootfs 等保存到 `filesDir/settings.json`；日志按月写入 `filesDir/log/` |

## 技术栈

- Kotlin 1.9.24，Android Gradle Plugin 8.4.0，Gradle 8.6
- Jetpack Compose（Material3，深色主题）
- OkHttp + 手写 SSE 解析（兼容 OpenAI / DeepSeek / Ollama `/v1` / vLLM / LM Studio）
- Gson、Kotlin Coroutines
- `minSdk 26`，`targetSdk 34`

## 目录结构

```
agnet/
├── app/src/main/java/com/example/agnet/
│   ├── agent/Agent.kt            # ReAct 工具调用循环
│   ├── data/                     # 数据模型、TokenCounter、配置存储、日志
│   ├── llm/                      # LlmClient 接口 + OpenAI 兼容流式客户端
│   ├── tools/                    # 工具接口、注册表、各类工具实现
│   ├── ui/                       # 主题、导航、各页面 Compose UI
│   └── viewmodel/                # 会话状态与统计
├── app/src/main/res/             # 图标、主题、字符串
├── app/build.gradle.kts
└── settings.gradle.kts
```

## 构建

需要 JDK 17、Android SDK（platform 34 + build-tools）和网络访问 Maven。

```bash
# 方式一：Android Studio 打开 agnet 目录，Sync 后直接 Run
# 方式二：命令行
cd agnet
gradle wrapper          # 生成完整 gradle-wrapper（本仓库只有 wrapper 骨架）
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

> 本仓库的 `gradlew` 只是占位脚本（环境无网络无法拉取官方 wrapper jar）。
> 用 Android Studio 打开或先执行 `gradle wrapper` 即可。

## 首次使用

1. 打开「设置」：
   - **Base URL**：如 `https://api.openai.com/v1`、`https://api.deepseek.com/v1`、`http://127.0.0.1:11434/v1`（Ollama）
   - **API Key**：对应服务的密钥
   - **模型名称**：如 `gpt-4o-mini`、`deepseek-chat`
2. 按需设置工作目录（留空则使用应用私有外部目录）。
3. 回到「对话」直接下指令，例如：

   - `列出工作目录里最大的 5 个文件`
   - `帮我把 notes.md 里的 TODO 改成已完成`
   - `在 proot 里安装 python3 并运行 hello.py`
   - `统计这段文字的 token 数：...`

## proot 终端

「设置 → 环境」里填写：

- **proot rootfs 目录**：如 `/data/data/<你的proot应用>/files/ubuntu`
- **proot 可执行文件**：默认 `proot`（PATH 中可找到）或绝对路径

之后：

- 在「终端」页打开 proot 开关，命令会以 `proot -r <rootfs> -0 -b /dev -b /proc -b /sys -w /root ...` 执行；
- 对话里可让模型调用 `execute_shell` 并带 `proot: true` 参数。

> proot 二进制与 rootfs 需由设备/其他应用提供，Agnet 本身不内置 rootfs。
> 未配置 rootfs 时自动退回普通 shell（`/system/bin/sh`）。

## 安全与限制

- 工具会按你的授权在你的工作目录与可访问范围内操作真实文件，请谨慎让模型执行删除 / 覆盖类指令。
- token 为**本地启发式估算**（中文≈1.3 token/字，拉丁≈4 字符/token），与官方计费存在偏差，仅作预算参考。
- `web_fetch` 仅支持 http(s)，返回文本会按 `max_chars` 截断。
- `autoApproveShell` 目前仅是标记位，方便后续接入审批流程。

## License

MIT
