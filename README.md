<p align="center">
  <img src="docs/images/cover.png" width="100%" alt="知时 ZhiShi · 离线番茄钟、应用白名单与专注统计">
</p>

<p align="center">
  <a href="https://github.com/visk2088-stack/ZhiShi/releases/tag/v1.0.0"><strong>下载 v1.0.0</strong></a>　·　
  <a href="docs/SPEC.md">功能与权限</a>　·　
  <a href="PROGRESS.md">版本记录</a>　·　
  <a href="LICENSE">MITNC-1.0</a>
</p>

**知时**是一款离线 Android 专注计时器。读书时可以只放行词典和音乐，写作时可以换一套白名单。结束后，按科目和时段回看自己的时间都花在了哪里。

## 选择安装包

| 版本 | 适用设备 | 下载 |
| --- | --- | --- |
| 通用版 | Android 15 及以上，支持 ARM64、ARMv7 和 x86_64 | [通用版 APK · 4.44 MiB](https://github.com/visk2088-stack/ZhiShi/releases/download/v1.0.0/ZhiShi-v1.0.0-Universal-Android15Plus-release.apk) |
| 小米 14 定制版 | 面向小米 14 / HyperOS 4，最低 Android 13，仅 ARM64 | [小米 14 APK · 4.39 MiB](https://github.com/visk2088-stack/ZhiShi/releases/download/v1.0.0/ZhiShi-v1.0.0-Xiaomi14-HyperOS4-release.apk) |

两个版本使用相同的包名和签名，**选一个安装即可**。更换版本前，建议先在「我的」里导出 JSON 备份。[校验文件](https://github.com/visk2088-stack/ZhiShi/releases/download/v1.0.0/SHA256SUMS.txt)可用于核对下载内容。

## 开始一次专注

<p align="center">
  <img src="docs/images/timer.png" width="31%" alt="拖动表盘调整倒计时时长">
  &nbsp;
  <img src="docs/images/subjects.png" width="31%" alt="选择科目和颜色">
  &nbsp;
  <img src="docs/images/settings.png" width="31%" alt="设置休息间隔、每日目标和白名单">
</p>

1. **选时间。** 拖动表盘设置倒计时，或切到正计时。默认番茄钟专注 25 分钟，短休 5 分钟，每 4 轮长休 15 分钟。
2. **选科目和应用。** 给本次专注选个科目，再决定允许使用哪些应用。只想计时，可以在权限提示里选择「仅计时，不锁应用」。
3. **回看记录。** 在「统计」按日、周、月或年查看专注时长、科目占比和应用使用情况。可导出 CSV，或通过 JSON 备份和恢复记录。

两个版本均未声明 `INTERNET` 权限。应用守护需要无障碍服务，使用情况访问有助于核对统计。导出的记录可能含应用名称、时间和笔记，请妥善保管。[了解各项权限和严格模式](docs/SPEC.md)

## 从源码构建

使用 JDK 21 和 Android SDK Platform 36。项目自带 Gradle 8.13 Wrapper，首次构建需联网下载依赖。设置 `ANDROID_HOME`，或用 Android Studio 打开项目并选择本机 SDK。

```sh
git clone https://github.com/visk2088-stack/ZhiShi.git
cd ZhiShi
./gradlew :app:assembleUniversalDebug :app:assembleXiaomi14Debug
./gradlew :app:testUniversalDebugUnitTest :app:testXiaomi14DebugUnitTest
```

Windows PowerShell 请将 `./gradlew` 换成 `.\gradlew.bat`。APK 位于 `app/build/outputs/apk/` 对应版本目录。

构建脚本在缺少本地发布签名配置时会使用调试签名。**自行构建的 APK 无法直接覆盖发布版**。计划卸载前请先备份数据。签名配置见 [app/build.gradle.kts](app/build.gradle.kts)。

## 许可

本项目自有代码和文档采用 [MIT + NO CLAUDE（MITNC-1.0）](LICENSE)。该许可排除 Anthropic 及条款指定的相关主体，独立用户选用工具的范围见第 2(c) 条。项目公开源码，采用自定义许可，不符合 OSI 开源定义。

第三方组件沿用各自的许可，详见 [第三方声明](docs/THIRD_PARTY.md)。
