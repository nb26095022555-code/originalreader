原著轻读 Android WebView 工程（尚未编译/测试）
使用 Android Studio 打开本目录，等待 Gradle 同步，然后 Build > Build APK(s)。
说明：这是原有 HTML 阅读器的 Android 封装，不是完整原生重写。
需要互联网权限用于 AI 接口和 EPUB 解析库。首次 EPUB 导入需要联网。
重要限制：部分 Android WebView 对 file:// 页面发起跨域 AI 请求可能受 CORS 限制；实际设备测试前不能保证 AI 接口可用。
