# 墨舟使用与构建指南

[返回项目首页](README.md) · [发布记录](https://github.com/kdx0101/Mozhou-Reader/releases) · [自动打包](https://github.com/kdx0101/Mozhou-Reader/actions/workflows/build-test-apk.yml)

## 书架与阅读

- 网格和列表顶部显示最近阅读。3D 轮播可以左右滑动换书，点击中间封面阅读，长按查看详情。
- 未读数按当前进度之后的章节计算。新增章节提示与未读数分开显示。书架下拉检查允许更新的在线连载书籍，当前筛选不会缩小检查范围。
- 正文中央可唤出菜单。顶部提供全文搜索、书签和更多选项。页边距与页眉页脚在排版中调整，自动翻页在进度区域开启。
- 导入前请核对书源名称、地址和分组。调整排序后点「完成」才会保存。

## 本地构建

使用 JDK 17、Android SDK 36 和项目内的 Gradle Wrapper。在 Windows PowerShell 中运行以下命令。

```powershell
.\gradlew.bat :app:assembleAppDebug -PnovelSlim=true
.\gradlew.bat :app:signingReport -PnovelSlim=true
```

macOS 或 Linux 下将 `.\gradlew.bat` 换成 `./gradlew`。成品位于 `app/build/outputs/apk/app/debug/`。默认使用本机签名。不同机器生成的调试证书通常不同，请勿直接用自己的构建包覆盖官方发布包。不要把签名文件或密码提交到仓库。

## 维护者发版

1. 在干净的工作区先运行一次 `./gradlew :app:bumpMozhouPatch`，检查 `app/mozhou-version.properties` 中的版本和版本代码。重试同一版本时无需重复递增。
2. 普通代码提交到 `main` 只触发 **Mozhou signed APK** 的构建和签名。确认测试通过后，明确要求发布正式版时，将版本文件与代码提交到 `main`，提交标题必须为 `release: V版本号`（如 `release: V1.0.5`），且与版本文件一致；提交正文填写更新说明。此提交自动触发正式发布。请勿在普通开发提交中使用该标题。
3. 工作流自动完成构建、签名和发布校验。版本号和版本代码均须高于上一版，已有标签不会被覆盖。**Artifacts** 中的 `Mozhou-signed-V版本号` 是签名测试包，`signing-input` 仅供内部任务传递文件。如果需要手动重试，也可进入 **Actions → Mozhou signed APK → Run workflow**，选择 `main`、勾选发布并填写更新说明。
4. 确认 Releases 中的稳定版本为最新版本，标签如 `V1.0.3`，附件名如 `Mozhou-V1.0.3.apk`。应用内检查读取最新稳定发布，单独推送代码不会提示用户升级。

### 签名兼容性

包名固定为 `io.legado.app.glass.debug`。签名任务在独立运行器上执行，只允许主仓库的 `main` 分支使用 `mozhou-signing` 环境。签名后校验证书 SHA-256，参考值为已发布 V1.0.2 的证书指纹。

```text
20:CB:C0:D0:17:F5:35:4E:27:D5:B1:24:EF:D5:56:46:9F:C7:9B:20:25:5E:F7:1F:46:2F:EA:65:26:AC:7B:D5
```

证书指纹用于确认发布者，安装包摘要用于核对某一次下载的文件。这两个值用途不同。请另行保留离线密钥备份。

## 项目来源

项目基于 [Legado 历史提交 da17bb2](https://github.com/gedoor/legado/commit/da17bb2bed44f30b12a524c2457e32a20b16fa41)，沿用 Room 数据库、书源解析、正文排版和翻页引擎。界面使用 Jetpack Compose 与原生 Android 控件，水墨样式由 `LakeGlass.kt`、`InkComponents.kt` 和 `InkNativeChrome.kt` 等组件提供。许可见 [LICENSE](LICENSE)。
