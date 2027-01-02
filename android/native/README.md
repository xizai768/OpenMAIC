# OpenMAIC Native Android

这是独立原生学习应用的 Android 实现分支，与旧的 Capacitor / WebView 移植实验（`android/experimental-port`）分开。

OpenMAIC 只作为产品与交互的研究样本，不是必须保留的代码基础。应用不内嵌 OpenMAIC 网页、Node.js Runtime 或它的 `/v1` 服务；学习流程由 Kotlin 原生实现。

## 产品方向

- Kotlin + Jetpack Compose 实现导航、设置、课程库、生成控制与课堂界面。
- 不使用 WebView 作为主界面。
- 用户自行配置 OpenAI-compatible 模型服务（Base URL、模型名、API Key），不绑定任何供应商。
- API Key 用 Android Keystore 加密保存，不写入日志，也不打进 APK。
- 本地优先：课程数据计划用 Room 保存，非敏感偏好使用 DataStore。

## 当前实现

- 原生 Compose 应用模块，底部导航：学习、课程、收藏、设置。
- 设置：模型服务 Base URL、模型名、API Key（Keystore AES-GCM 加密），以及真实的连接性测试——优先请求 `/models`，失败时回退到一次最小 `/chat/completions` 请求。
- 课程生成：输入学习主题、可选学习目标与难度，模型只输出课程大纲 JSON，应用侧解析校验后写入 Room；支持失败提示与取消生成。
- 课程库与最近学习：真实列出已保存的课程（含章节数），点开可查看章节标题与学习目标。
- 数据层：Room 保存 `courses`/`chapters`；API Key 用 Keystore 加密，非敏感设置用 DataStore。
- 课堂：从课程详情进入，按章节与 AI 老师对话；老师先讲解并提问，学习者回答后给出流式反馈；消息按章节持久化（`classroom_messages`），并记录当前章节进度；可切换章节或重试失败回合。
- 练习与即时反馈：在课程详情点“做本章练习”，AI 按章节生成 3 道题（选择题 + 简答题）；选择题本地判分，简答题由模型给出对错与反馈；展示解析与参考答案，完成后可“再练一组”；题目与作答保存在 Room（`exercises`）。
- 材料导入：创建课程和课程详情都能从系统文件选择器导入材料。支持 PDF、图片（JPG/PNG/WebP，部分设备支持 HEIC，OCR）、Word(.docx)、PowerPoint(.pptx)、Excel(.xlsx)、TXT/Markdown/CSV/HTML 和 EPUB；扫描版 PDF 会退回本机 OCR。原文只临时读入缓存，应用保存提取出的文字，并把与主题/章节相关的片段放入课程、课堂和练习提示词，材料内容按不可信参考数据限定长度与边界。单文件上限 40 MB，单个材料最多保留 120000 字。
- 老师自定义：可设置老师名字、内置头像或相册图片、教学风格（耐心引导/严谨清晰/轻松活泼/简洁高效）和补充要求；课堂提示词会使用该人设。声音可选手机系统 TTS（中文语音、语速/音调）、Fish Audio 克隆音色或通用 TTS（OpenAI 兼容 `/audio/speech`），也支持手动点读老师回复或自动朗读。名字、头像、风格、语速、音调等修改会自动保存；首次读取本机设置完成前会禁用编辑，避免默认值覆盖已有设置。Fish Audio 或通用 TTS 的 API Key 仍在点“保存老师设置”时保存，克隆成功时也会保存 Fish Audio Key。设置页可删除模型配置、自定义音色和通用 TTS 配置；删除前会弹出确认。即使当前选的是手机语音，声音卡片下方也会列出已保存的远程语音配置，可直接删除。
- 自定义音色：用一段有使用权的录音（建议 10–60 秒、清晰的单人声音，最多 20 MB）在 Fish Audio 克隆音色，再让课堂用它朗读。需要用户自己的 Fish Audio API Key（与模型 API Key 分开；Scoped Key 需包含 `tts:write` 与 models 读写权限；Keystore 加密保存），可选免费测试模型 `s3-pro-free` 或按量计费的 `s3-pro`。克隆成功后会自动保存并启用该音色；参考录音只临时复制到应用缓存，克隆成功后删除；音色模型保存在用户的 Fish Audio 账户，朗读文案会发送给 Fish Audio。播放时可调整语速和音调（在手机本地处理）。只应克隆本人或已获授权的声音。设置页“删除自定义音色”会清除本机音色设置并切回手机语音；有可用 Fish Audio API Key 时会同时删除 Fish Audio 账户中的音色模型，没有 Key 时只删除本机设置。
- 通用 TTS：在“手机语音”和“自定义音色”之外提供第三种声音模式，接入任意兼容 OpenAI `POST /audio/speech` 的自建或已授权 TTS 服务。可设置服务 Base URL、模型（可留空）、音色（可留空）、MP3/WAV 格式和可选 API Key（Keystore 加密；本地服务可留空）。服务地址、模型、音色和格式自动保存；API Key 在点“保存老师设置”时保存。地址必须以 `http://` 或 `https://` 开头且不带查询参数；未配置有效地址时，自动保存、课堂和自动朗读都会继续使用上一次有效的语音配置（手机语音、Fish 音色或之前的通用 TTS），不会切换到无效配置。试听和自动朗读会向该服务发送朗读文字，是否收费取决于服务。“删除通用 TTS 配置”会清除地址、模型、音色、格式和已保存的 API Key，并切回手机语音。
- 收藏：课程卡片、课程详情和课堂老师回复都可点星标收藏；底部“收藏”页集中展示收藏的课程和课堂片段，并可回到对应章节继续对话。
- Room 数据库已升到版本 4，并提供 1→2、2→3、3→4 迁移（`classroom_messages`、`courses.currentChapterIndex`、`exercises`、`materials`、课程/消息收藏标记），升级安装保留已有课程、课堂记录与 API Key。

## 通用 TTS 接口

“通用 TTS”只依赖一个同步接口，不绑定具体服务商：

```text
POST {Base URL}/audio/speech
Authorization: Bearer {API Key}    # 可选
Content-Type: application/json

{"model":"...","input":"朗读文字","voice":"...","response_format":"mp3"}
```

- `response_format` 由设置里的“音频格式”决定，支持 `mp3` 和 `wav`。
- `model` 和 `voice` 留空时不会出现在请求体里；不同服务的字段要求以其文档为准。
- 成功响应应直接返回音频字节（如 `audio/mpeg`、`audio/wav`）。不处理异步任务、JSON 包装的 base64 音频或需要额外轮询的接口。
- 朗读文字会先清理 Markdown 并按句分块（每块最多约 700 字），逐块请求再在本机播放；语速和音调只在本机播放时调整，不会发送给服务。
- 如果 Base URL 已经是完整的 `/audio/speech` 地址，App 不会再追加路径。

## MVP 纵切

> 输入主题 → AI 生成课程大纲 → 保存 → 课堂里教师讲一段并提问 → 用户回答 → AI 反馈 → 重启后能继续。

## 里程碑

1. 原生 Compose 壳可编译、可安装（CI：`android-native.yml`）。
2. 模型服务设置、API Key 加密存储与连接性测试（完成）。
3. 课程大纲生成（结构化输出）与 Room 持久化（完成）。
4. 课堂回合循环、流式输出与本地历史（完成）。
5. 真机验证：安装、进程重启、失败路径、签名（持续进行，已覆盖安装与模型连接）。
6. 练习与即时反馈（完成）。
7. 材料导入、老师形象与声音自定义、收藏（完成）。
8. 自定义音色克隆（完成）。
9. 通用 TTS 接入（完成）。

仅编译通过不能说明模型调用、持久化或学习闭环已经可用。

## 签名与更新

CI 先用 Gradle 产出调试包，再用仓库 secrets 中的持久签名密钥（`OPENMAIC_KEYSTORE_BASE64`、
`OPENMAIC_KEYSTORE_PASSWORD`、`OPENMAIC_KEY_PASSWORD`，别名 `openmaic-release`）重签，
校验 v1/v2/v3 签名。`OPENMAIC_VERSION_CODE` 取 `github.run_number`，保证版本号递增，
所以换用持久密钥后可以覆盖安装，保留本机的 API Key 与课程数据。
