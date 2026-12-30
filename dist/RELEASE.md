知时提供番茄钟、正计时、科目标签、应用白名单和本地统计。支持 JSON 备份与恢复、CSV 导出和 60 / 90 / 120 Hz 刷新率偏好。

### 选择安装包

| 安装包 | 适用设备 |
| --- | --- |
| [**通用版 APK**](https://github.com/visk2088-stack/ZhiShi/releases/download/v1.0.0/ZhiShi-v1.0.0-Universal-Android15Plus-release.apk) | Android 15 及以上，支持 arm64-v8a、armeabi-v7a、x86_64 |
| [**小米 14 APK**](https://github.com/visk2088-stack/ZhiShi/releases/download/v1.0.0/ZhiShi-v1.0.0-Xiaomi14-HyperOS4-release.apk) | 小米 14 / HyperOS 4 定制版，最低 Android 13，仅 arm64-v8a |

两版使用相同包名和签名，请任选其一。初次使用可以选择「仅计时，不锁应用」。开启应用守护需授予无障碍权限，详见[功能与权限](https://github.com/visk2088-stack/ZhiShi/blob/v1.0.0/docs/SPEC.md)。

### 发布校验

- 两个版本各通过 18 项单元测试。签名、16 KB 对齐均已验证，均未声明联网权限。
- [源码包](https://github.com/visk2088-stack/ZhiShi/releases/download/v1.0.0/ZhiShi-v1.0.0-SourceCode.zip)包含工程源码、Gradle Wrapper 和文档，不含发布密钥。[SHA256SUMS.txt](https://github.com/visk2088-stack/ZhiShi/releases/download/v1.0.0/SHA256SUMS.txt) 可用于核对两个 APK 和此源码包。
- 项目许可为 [MIT + NO CLAUDE (MITNC-1.0)](https://github.com/visk2088-stack/ZhiShi/blob/v1.0.0/LICENSE)。
