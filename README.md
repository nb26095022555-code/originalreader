# 原著轻读 Android

Android 8.0+，使用 Android 系统文件选择器导入 TXT/EPUB，后台读取并分段显示，避免整本书一次渲染造成界面卡死。点击词汇可选择本地简化词或按需调用 AI。阅读主题、字号和行距可调整。

## 免费云构建 APK（手机操作）
1. 在 GitHub 新建仓库，把本文件夹**内部**的文件和文件夹上传到仓库根目录（包括 `.github/workflows/build-apk.yml`）。
2. 打开仓库 Actions → Build Android APK → Run workflow。
3. 等待构建完成，打开该次运行页面，在 Artifacts 中下载 `OriginalReader-debug-apk`，解压后安装 `app-debug.apk`。

无需提供 API Key 给 GitHub。AI Key 在应用设置中填写。

## 已知限制
- 未在真实安卓设备上编译或安装验证；CI 工作流尚待首次运行。
- EPUB 使用 Android 原生 ZIP 读取并按 spine 顺序提取 XHTML；复杂排版、图片、注释、非 UTF-8 文本可能显示不完整。
- 当前是原生文件导入 + WebView 阅读界面的混合实现，并非完全原生排版引擎。
- 当前阅读进度/替换结果按分段本地保存；重新启动应用后，需再次从系统选择器打开文件，尚未实现持久书架。
- 本地词典有限；复杂词语需自行配置 AI。AI 调用依赖网络及第三方服务。
