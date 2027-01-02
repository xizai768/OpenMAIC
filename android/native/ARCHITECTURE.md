# 原生 Android 学习应用：技术架构草案

## 1. 技术方向

- Kotlin + Jetpack Compose：全部主要界面与课堂交互。
- AndroidX ViewModel + Kotlin Coroutines / Flow：状态管理与异步任务。
- Room：课程、章节、消息、练习、笔记、学习事件等结构化数据。
- DataStore：非敏感偏好设置。
- Android Keystore：保护本地加密密钥；API Key 使用加密存储，禁止写入普通日志。
- OkHttp：HTTP、流式响应和 SSE。
- WorkManager：可恢复的后台任务，例如文件索引、导出和非实时生成。
- PDF / 图片 / 音频等导入通过 Android 原生文件选择器和系统权限机制完成。

版本号与依赖在实际构建时锁定并通过 CI 验证；本文件不把尚未测试的依赖版本视为最终决定。

## 2. 分层

### UI 层
Compose Screens、可复用原生组件、Navigation、ViewModel。
UI 只消费状态并发送用户意图，不直接拼接 API 请求。

### Domain 层
- LearningTask：学习目标和约束。
- CoursePlan：课程大纲、章节、目标与练习。
- ClassroomSession：课堂状态、发言、板书和当前活动。
- TeachingOrchestrator：协调教师、提问者、审查者和助教。
- AssessmentEngine：组织练习、评分标准和反馈。
- LearningProfile：用户明确提供并允许保存的学习偏好与阶段记录。

### Data 层
Repository 统一协调 Room、本地文件、模型服务和可选远端服务。
所有重要学习状态先落本地，再执行可重试的网络工作。

### AI Provider 层
采用 Provider Adapter：
- OpenAI-compatible Chat Completions / Responses（按供应商实际兼容能力适配）
- 可扩展的其他供应商适配器
- 模型列表、流式输出、超时、重试、取消和错误映射

不能假设所有供应商都完全兼容同一 API。每个适配器必须有独立测试和能力声明。

## 3. 多角色编排

不依赖多个模型“自由聊天”。由应用侧 Orchestrator 控制流程：

1. 教师读取学习目标与课程当前状态。
2. 教师生成当前教学任务和需要的角色意见。
3. 只有在确有价值时才调用提问者、审查者或助教。
4. Orchestrator 检查输出结构、重复内容和冲突。
5. 教师整合成面向学习者的内容，并附带练习或下一步。
6. 用户回答后，根据答案与评分标准更新课程状态。

每次调用记录角色、模型、输入上下文摘要、输出、耗时、错误和成本估计（若供应商提供），但不记录明文密钥。

## 4. 流式课堂状态

建议定义明确状态：
- idle
- preparing
- teaching
- waiting_for_learner
- evaluating
- paused
- completed
- failed / retryable

每个事件包含 sessionId、sequence、timestamp、eventType 和 payload。客户端按序应用事件，避免网络重连后重复插入消息。

## 5. 核心本地数据模型（初稿）

- ProviderConfig：供应商类型、名称、Base URL、模型、密钥引用、能力配置。
- LearningTask：主题、目标、水平、约束、创建时间。
- Course：标题、描述、状态、当前章节、创建/更新时间。
- CourseSection：顺序、学习目标、内容块、完成状态。
- ClassroomSession：课程关联、状态、最后事件序号。
- ClassroomMessage：角色、内容块、引用、时间和序号。
- Exercise：题目、题型、评分标准、参考解答。
- Submission：用户作答、评分、反馈、重试记录。
- LearningEvent：开始、暂停、回答、完成、掌握度变化等事件。
- Material：文件元数据、路径、处理状态、摘要和引用定位。
- Note：用户笔记及其课程/章节关联。

内容块应结构化表达 text、markdown、math、image、table、code、quiz、citation 等类型，避免把所有内容压成纯文本。

## 6. 安全与隐私

- API Key 不进入源码、APK 资源、崩溃日志或分析事件。
- 网络请求默认 HTTPS；仅开发环境允许显式配置 HTTP。
- 本地数据库和密钥采取适当保护；提供清除数据和导出能力。
- 上传材料前向用户说明用途；删除材料时清理相关缓存与索引。
- 不在未获用户同意时把学习记录发送到非必要的第三方服务。

## 7. 本地能力与远端能力边界

首期核心学习闭环应尽可能只依赖 Android 应用和用户配置的模型 API：
- 本地：界面、课程数据、学习进度、对话编排、练习记录、笔记和基础文件管理。
- 模型 API：解释、生成课程大纲、角色协作、反馈和问答。
- 可选远端服务：大型文件解析、联网检索、图像/视频生成、代码沙箱、跨设备同步。

不把旧 Next.js / Node.js Runtime / PGlite 作为原生应用的强制启动依赖。旧项目可以作为能力与协议参考，只有在某个服务确实有复用价值时才单独评估。

## 8. 工程模块建议

- app：Application、导航、主题、依赖注入。
- core:model：领域模型与序列化结构。
- core:database：Room 与迁移。
- core:network：HTTP、SSE、错误模型。
- core:security：密钥加密和隐私控制。
- data：Repository 实现。
- ai:provider：供应商适配器。
- learning:orchestrator：教学流程和角色调度。
- feature:home
- feature:course-builder
- feature:classroom
- feature:library
- feature:materials
- feature:settings
- feature:progress

当前原生 Compose 分支的单模块工程只是启动骨架，后续应按需要拆分模块，不应把现有占位界面当成产品设计定稿。

## 9. 开发阶段与质量门槛

### 阶段 A：产品与交互原型
明确主流程、课堂信息层级、状态和关键组件；完成无后端的可点击原生原型。

### 阶段 B：可靠的学习闭环
接入一种经过真实验证的模型接口；完成课程生成、编辑、课堂对话、练习反馈和 Room 持久化。

### 阶段 C：多角色教学
引入 Orchestrator、角色策略、结构化输出校验、取消/重试和成本控制。

### 阶段 D：材料与多模态
加入 PDF/图片导入、内容引用、板书、公式、语音等。

### 阶段 E：高级工具
按真实需求加入代码沙箱、媒体生成、联网资料和同步服务。

每个阶段都要有自动化测试；涉及设备能力的部分必须在真实 Android 设备上验收。CI 构建成功不等于真实设备体验通过。
