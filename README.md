# MarkPeek

Android 上的离线 Markdown / TextPack 阅读器。无联网权限，渲染全部在本地完成。

## 功能

- 打开 `.md` 文件直接渲染：标题、列表、表格、引用块、删除线、代码、HTML、图片
- 打开 `.textpack`（TextBundle 的 ZIP 容器：`text.markdown` + `assets/` 图片，内嵌图片自动显示）
- 阅读历史、阅读位置记忆、多选批量删除
- 阅读记录按文件名即时搜索（大小写不敏感）
- 集成系统「打开方式」，可从文件管理器直接打开
- 全面屏 / 手势导航适配，深浅色主题
- 玻璃拟态界面：实时背景模糊 + 磨砂颗粒 + 边缘光

## 环境要求

- 运行：Android 8.0（API 26）及以上
- 构建：JDK 17+、Android SDK Platform 37.2

## 构建

```bash
./gradlew assembleDebug
```

Release：

```bash
./gradlew assembleRelease
```

签名配置不随仓库分发。需要签名时，在 `~/.gradle/gradle.properties`（或环境变量）中配置：

```properties
MARKPEEK_KEYSTORE_PATH=/path/to/release.keystore
MARKPEEK_STORE_PASSWORD=...
MARKPEEK_KEY_ALIAS=...
MARKPEEK_KEY_PASSWORD=...
```

没有配置 keystore 时，`debug` 变体使用系统默认 debug 签名（可直接安装），`release` 变体产出 unsigned APK。

## 技术栈

| 模块 | 选型 |
| --- | --- |
| 语言 | Kotlin |
| 界面 | Jetpack Compose + 传统 View（列表与阅读容器） |
| Markdown 渲染 | Markwon 4.6.2（Spannable，无 WebView） |
| 玻璃效果 | [Kyant0 Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) |
| 文件格式 | TextBundle v2 / ZIP（标准库 ZipInputStream） |
| 最低版本 | API 26 |

## 第三方许可

- Markwon — Apache License 2.0
- AndroidX / Jetpack Compose — Apache License 2.0
- Kyant0 Backdrop — Apache License 2.0

## 许可证

[MIT License](LICENSE)
