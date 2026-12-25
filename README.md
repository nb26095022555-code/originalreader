# 原著轻读 v0.3

Android 本地 EPUB/TXT 阅读器：独立书架、章节目录、阅读进度、沉浸式界面、排版设置、单词替换、可选 AI 句法分析。

构建：推送到 GitHub main 分支后，Actions 运行 `Build Android APK`，在 Artifacts 下载 APK ZIP。

注意：本版本是重构测试版；尚未在真实 Android 16 设备上验证。EPUB 目前使用 spine 顺序生成目录标题，优先读取各章节 h1-h3，未完整支持 EPUB nav/NCX、多媒体与复杂排版。TXT 以章节标题识别，超长内容分段。阅读进度按章节和滚动位置保存。原有应用同包名，可覆盖安装，但旧版临时阅读内容不会自动迁移。
