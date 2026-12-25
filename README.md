# 原著轻读 — 开发工作区（未验收）

本项目使用 Android WebView + Java 本地 EPUB/TXT 导入。

## 构建
在有 Android SDK、JDK 17 和 Gradle 8.9 的环境运行 `gradle assembleDebug`。仓库的 GitHub Actions 工作流可执行同一构建命令。

## 已执行的测试
`python tests/test_reader_ui.py`：使用 Chromium 模拟 Android 手机尺寸，测试连续滚动追加章节、分页宽度与翻页位置、前端异常。
`node --check`：检查前端 JavaScript 语法。

## 仍未完成
尚未完成 Android SDK 编译和 Android 16 真机验证。EPUB 正文仍然会被转换为纯文本，不能完整还原图片、脚注和原书排版；本源码不是可交付的最终版本。
