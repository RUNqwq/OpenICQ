# OpenICQ QQ Hook 源码

看不懂英文 GitHub太难用了 所以我把源代码上传到了网盘里
[自己找](https://www.123pan.com/s/eJWtVv-2g3E)

这里公开 OpenICQ 的 QQ Hook 源码和相关配置定义 不包含完整 OpenICQ 应用 不能直接从本仓库构建完整 APK

## 源码目录

| 文件 | 用途 |
| --- | --- |
| `OpenIcqModule.kt` | 模块入口和各功能的注册流程 |
| `QqModelSpoof.kt` | QQ 读取机型名称时的设备型号伪装 |
| `QqQzoneTail.kt` | 保存 QQ 空间手机标识时应用自定义尾巴 |
| `QqNightBlack.kt` | QQ 夜间模式纯黑配色 |
| `QqBlackStars.kt` | 消息和聊天页面的纯黑外观与星空顶栏 |
| `QqQzoneTailDiagnostics.kt` | QQ 空间尾巴诊断 |
| `QqQzonePublishModel.kt` | 字符校验和未接入模块入口的历史实现 |
| `QqSettingsEntry.kt` | QQ 设置中跳转 OpenICQ 设置的入口 |
| `QqRestartSignal.kt` | QQ 进程内的重启信号接收端 |
| `OpenIcqConfig.kt` / `ValidationCopy.kt` | 配置协议和校验提示 |

Kotlin 文件位于 [`src/main/java/org/runlove/oicq/`](src/main/java/org/runlove/oicq/) 模块入口和 QQ 作用域声明位于 [`src/main/resources/META-INF/xposed/`](src/main/resources/META-INF/xposed/)

## 兼容与集成

- 使用 libxposed API 102 目标应用为 Android QQ (`com.tencent.mobileqq`)
- 主要适配 QQ `9.1.65 (9558)` 夜间界面也包含 QQ `8.9.63 (4194)` 的兼容逻辑(我没让AI兼容8.9.63 AI自己就去兼容了 不清楚是什么情况。。)
- QQ 宿主的内部类与方法可能随版本变化 不保证其他版本可用
- 模块从框架提供的远程偏好设置读取 QQ 配置 本仓库不包含发送配置的应用界面
- 设置跳转需要完整应用提供 `org.runlove.oicq.MainActivity` 和 `org.runlove.oicq.OPEN_SETTINGS` 本仓库不包含该 Activity
- 不包含 QQ 安装包 提取文件 OpenICQ 正式安装包或签名密钥

## 许可证

本仓库中我有权授权的代码适用 [CC0 1.0 Universal](LICENSE.md)

第三方代码和资源仍遵循各自的许可证 本声明不适用于完整 OpenICQ APK
