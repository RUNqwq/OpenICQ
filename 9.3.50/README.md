# OpenICQ

把QQ拼好给你~ —— QQ 的 LSPosed 模块（现代 libxposed API 102），界面用 Miuix。

- 宿主：`com.tencent.mobileqq`，**QQ 9.3.50（versionCode 15730）**。
- 入口与作用域：`app/src/main/resources/META-INF/xposed/`（`java_init.list` → `org.runlove.oicq.OpenIcqModule`，`scope.list` → QQ）。
- 包名 / applicationId：`org.runlove.oicq`。

---

## 改应用文案

- 打开 [`HomeCopy.kt`](app/src/main/java/org/runlove/oicq/HomeCopy.kt) 然后搜索界面上看到的原文
- 修改等号右边引号里的文字 保留 `$变量` 和 `${表达式}` 改完重新构建安装
- 桌面图标名称和模块说明在 [`values.xml`](app/src/main/res/values/values.xml) 只改每项起止标签之间的文字
- 不需要修改 Hook 代码或配置键名

## 给后来维护者（含 AI）的先读须知

1. **定义了 ≠ 接进去了 ≠ 真的被调用了。** 这个项目已经多次出现「写了 hook / 写了函数但没人调用」：
   `QqModelSpoof` 曾整个没被调用，`ConfigStorage.publish()` 曾没人调用（导致 QQ 永远读旧配置）。
   新增功能后，必须 ① 在 `OpenIcqModule` 里确认调用链 ② 在 LSPosed 日志里看到对应的「已注册 / 已应用」行，才算完成。
2. **改文件前先备份并校验**，备份放 `D:\Datas\Agents\!Homs\Backups\`；临时文件放 `D:\Datas\Agents\!Homs\!Caches\`，不要放进项目根目录。
3. QQ 反编译源码在 `C:\ai\home\sources-code\QQ\Android\QQ9.3.50\`（`sources/` + `resources/`）。
   **混淆名（如 `com.qzone.reborn.feedx.presenter.bo`、`setting.main.b`）只对 15730 有效**，换 QQ 版本必须重新核对。
4. 所有 hook 都包在 `runCatching` 里，失败只写日志不崩 QQ；不要去掉这一层。
5. 日志统一 tag `OpenICQ`，消息末尾带 `(进程名)`。看日志：LSPosed 管理器导出的 `log/modules_*.log`，搜 `OpenICQ`。

---

## 功能一览（当前状态）

| 功能 | 状态 | 生效进程 | 代码 |
|---|---|---|---|
| 机型伪装（只改型号，品牌保持真机） | ✅ 已验证 | 所有 QQ 进程（main / MSF / qzone / tool / …） | `QqModelSpoof.kt` |
| QQ 空间尾巴（自定义任意文字） | ✅ 已验证（含保留大小写） | main / qzone / tool | `QqQzoneTail.kt` |
| 夜间纯黑配色（8.9.19 风格） | ✅ | 所有 QQ 进程 | `QqNightBlack.kt` |
| 星空顶栏（消息页 + 聊天页 + 状态栏延伸） | ✅ 消息页；聊天页待最终确认 | main | `QqBlackStars.kt` |
| QQ 设置页里的 OpenICQ 入口 | ✅ | main（仅 15730） | `QqSettingsEntry.kt` |
| 从模块一键重启 QQ | ✅ | main | `QqRestart.kt` |
| 在线机型（「xx 在线」） | ❌ 未做 | — | — |

### 机型伪装 `QqModelSpoof`
- 只改 **型号**：`Build.MODEL`、`SystemProperties.get("ro.product.model" / "ro.product.marketname")`、
  Pandora `com.tencent.qmethod.pandoraex.monitor.DeviceInfoMonitor.getModel()`。**品牌/厂商不改**（用户明确要求）。
- 必须在 `onPackageReady`（`Application.attach` 之前）安装：MSF / Qzone 很早就读取并缓存机型。
- QQ 空间请求里的 `m=` 字段来自 `cooperation.qzone.PlatformInfor.getDeviceInfor()` → `DeviceInfoMonitor.getModel()`，所以被一起改掉。
- 原生库直接读 `ro.product.model` 的路径 Java hook 管不到（在线机型若要做，可能要从这里入手）。
- 改 MSF 进程上报的机型可能触发 QQ 的新设备验证，测试建议用小号。

### QQ 空间尾巴 `QqQzoneTail`（设计原则：只改发出去的那一次）
- 「我的手机标识」保存时，真正发给服务器的只有 `NS_MOBILE_EXTRA.SetUserTailReq(strIdentifySqua, strDiyMemo, iDiyTag)`，
  其中 `strIdentifySqua = "strShow=<名称>;strColor=<颜色>"`。`strDeviceTail`（列表显示文字）**不会被发送**。
- 服务器按发送的 `strShow` 原样保存（大小写也保留），之后所有说说尾巴都用它。
- 所以只 hook 这个构造函数，把真实手机候选的 `strShow` 换成配置的文字；`Android` 和空值（「不显示」）不动。
- **不要**再改候选列表、本机动态显示等本地显示（用户明确要求「不自欺」；旧的 `QqDisplayAdapter`、`QqPublishTail`
  以及候选列表改写已删除，备份在 `Backups\org.runlove.oicq-20261124-094201-stars\removed\`）。
- 链路：H5 页 `QzoneDeviceTagJsPlugin.handleUserTail` → `RemoteRequestSender.setUserTail` → qzone 进程
  `com.qzone.personalize.phonetail.service.b.a(...)` → `QZoneSetUserTailRequest` → `SetUserTailReq`。
- 标签限制：不能含 `& = % + ; < > [ ] { }`（`isRequestLabel` + `DeviceSetting.isLiteralQzoneLabel`）。
- 历史教训：服务器给的候选是按机型生成并**转成小写**的（`strShow=xiaomi 17s pro`）；直接在发布说说时改 `tail_name` 无效。
- `QqQzoneTailDiagnostics` 只观察并打日志（加载回调 / 确认请求 / 确认回调 / 详情回包 / 发布尾巴），**不改任何值**。

### 夜间纯黑 `QqNightBlack`
- QQ 9 的夜间主题 id 为 `1103`（「普通黑」），颜色 token 定义在 APK 的
  `assets/business_theme_config/qui_night_config.json`（另有 `common_night_config.json` 等，见 `business_config_list.xml`）。
- 换肤引擎通过 `com.tencent.mobileqq.vas.theme.ThemeConfigParser.parseBusinessConfig(Context, String)` 解析，
  返回的 `ThemeConfigItem.getTintColorMap()` 是 `"qui_xxx.xml" -> "#RRGGBB"`。我们在返回后改这张表。
- 只在主题为 `1103` 或 `qui_common_bg_bottom_standard.xml == #0F1113` 时改，并且只改表中已有的键。
- 对照表来自 8.9.19 `assets/token_night.json`（「1002 简洁夜间模式」）：页面/列表 `#000000`、卡片 `#262626`、置顶 `#1A1A1A`。
  要调颜色就改 `QqNightBlack.overrides`。
- 在 `onPackageReady` 注册（换肤可能在 Application 启动期间就解析）。

### 星空顶栏 / 消息页纯黑 `QqBlackStars`
- 消息页：hook `com.tencent.mobileqq.activity.home.Conversation`（15730 用 `notifyCreateView` / `notifyResume`，
  旧版用 `onCreateView` / `onResume`），给 `getTitleView()` 画 `StarHeader`，列表、Tab 栏刷成纯黑；
  列表行通过 `RecentBlackLayer` 把「普通灰底」采样替换成黑色，保留按压/选中效果。
- 聊天页：15730 是 **`com.tencent.aio.main.fragment.ChatFragment.onCreateView`**（旧版 `com.tencent.mobileqq.activity.ChatFragment`）。
  顶栏识别：类名 `AioTitleLayout` / `AIOTitleRelativeLayout` / `AioTitleLayoutSimple`，
  或「位于顶部、占满宽度、类名含 Title」的 `com.tencent.*` 控件。
  QQ 9 顶栏下有模糊层（类名含 `Blur`），显示星空时隐藏它，关闭时恢复。
- 状态栏延伸：顶栏从状态栏下方开始，于是给「到达窗口顶部的那个父 View」设置 `foreground = StarHeader`，
  只画状态栏那一条（`StarHeader.place(offset, total, limit)` 保证星星图案和顶栏连续）；聊天页 detach 时移除。
- 如果聊天页没认出顶栏，日志会打 `聊天页未找到顶栏，顶部候选: 类名@y/高度, ...`，按这里补类名。
- 两个开关：`black`（纯黑页面 + `QqNightBlack`）、`stars`（顶栏星空；关掉而 black 开着时顶栏为纯黑）。都只在 QQ 自带夜间模式下生效。

---

## 配置与同步（容易出错，务必读）

```
模块界面 MainActivity ──autoSave──> ConfigStorage.saveQq / saveUi
                                     ├─ 写 SAF 文件夹里的 QQConfig.toml / OicqConfig.toml（可选，用户可外部编辑）
                                     └─ 写模块本地 snapshot
MainActivity  LaunchedEffect(service, active.encodeQq()) ──> ConfigStorage.publish()
                                     └─ XposedService.getRemotePreferences("openicq_config")["toml"] = encodeQq()
QQ 进程 OpenIcqModule.loadConfig() <── getRemotePreferences("openicq_config")["toml"]（并监听变化）
```

- **QQ 只读 Remote Preferences，不读文件。** 文件改了但没 `publish` 就等于没改。
- 改了机型 / 主题开关后都要**彻底重启 QQ**（主页右上角「重启」），因为大多数值在进程启动时就被读取并缓存。
- `QQConfig.toml` 格式（`OpenIcqConfig.encodeQq()`）：

```toml
schemaVersion = 1

[model]          # 机型伪装（只改型号）
enabled = true
label = "Xiaomi 17S Pro"

[qzone]          # QQ 空间尾巴（只在保存「我的手机标识」时发送）
enabled = true
label = "MyGo!!!"

[theme]          # 夜间外观
black = true
stars = true
```

- `OicqConfig.toml` 只有 `dark = true/false`（模块自身界面深色模式）。
- 兼容：旧的 `[online]` 段会当作 `[model]` 读取；旧的 `[model] brand = ...` 仍能解析但**不再使用**；更早的 `openicq.json` 由 `decodeLegacy` 读取。
- 新增配置项的步骤：`OpenIcqConfig` 加字段 → `encodeQq` / `decodeQq` / `decodeSnapshot` 加读写 →
  `ConfigStorage.readFolder` 合并 → `MainActivity.autoSave` 的比较用的是 `encodeQq()`，一般自动覆盖 → QQ 侧通过 `config.xxx` 读取。

---

## 源码地图 `app/src/main/java/org/runlove/oicq/`

| 文件 | 作用 |
|---|---|
| `OpenIcqModule.kt` | Xposed 入口。`onPackageReady`：读配置、装机型伪装、装夜间纯黑；`Application.attach` 后：版本检查、装空间尾巴/诊断（main/qzone/tool）、星空和设置入口、重启监听（main） |
| `OpenIcqConfig.kt` | 配置数据类、TOML 读写、`OpenIcqSpec` 常量（适配版本号、偏好组名） |
| `ConfigStorage.kt` | SAF 文件夹读写、本地快照、`publish()` 到 Remote Preferences；`OpenIcqApp` 绑定 XposedService |
| `MainActivity.kt` | 模块界面（主页 / 设置 / 关于）。主页：激活状态卡和版本设备信息；设置：`ToggleCard` / `SwitchRow` / `LimitedField` |
| `OpenIcqVisuals.kt` | 关于页 HyperCeiler 着色器背景、导航图标 |
| `QqModelSpoof.kt` | 机型伪装 |
| `QqQzoneTail.kt` | 空间尾巴（`SetUserTailReq` 改写）及 `showOf` / `withShow` 工具函数；`DeviceIdentity` |
| `QqQzoneTailDiagnostics.kt` | 空间链路诊断日志（只读） |
| `QqQzonePublishModel.kt` | 只有 `isRequestLabel()` 在用；其中的 `install()`（改发布请求 `m=`）**未接入**，保留作参考 |
| `QqNightBlack.kt` | 夜间 token 改纯黑 |
| `QqBlackStars.kt` | 消息页/聊天页纯黑与星空，`StarHeader`、`RecentBlackLayer` |
| `QqSettingsEntry.kt` | 在 QQ 设置页插入 OpenICQ 入口（混淆类，仅 15730） |
| `QqRestart.kt` | 模块 → QQ 的重启信号（Remote Preferences `openicq_restart`） |
| `DiagnosticLog.kt` | 导出诊断日志 |

`MainActivity.FeatureCard` 目前未被使用，可删。

---

## 构建与验证

环境（本机）：JDK 21（`C:\tool\Java\Eclipse_Temurin_Jdk_21.0.13.1.2`）、Gradle 8.13（`C:\tool\Gradle\gradle-8.13`）、
Android SDK `C:\tool\Android-Sdk`、依赖缓存 `C:\ai\home\cache\gradle`。
API 102 的 `api-102.0.0.aar` 在 `C:\tool\Xposed\`；`service:102.0.0` 由 Gradle 从 Maven 解析。

```powershell
$env:JAVA_HOME = 'C:\tool\Java\Eclipse_Temurin_Jdk_21.0.13.1.2'
$env:ANDROID_HOME = 'C:\tool\Android-Sdk'
$env:GRADLE_USER_HOME = 'C:\ai\home\cache\gradle'
& 'C:\tool\Gradle\gradle-8.13\bin\gradle.bat' -p 'C:\ai\OpenICQ\org.runlove.oicq' `
  :app:assembleDebug '-PxposedApiAar=C:\tool\Xposed\api-102.0.0.aar'
pwsh -File 'C:\ai\OpenICQ\org.runlove.oicq\verify-apk.ps1' -Apk 'C:\ai\OpenICQ\OpenICQ-debug.apk'
```

输出：`app/build/outputs/apk/debug/app-debug.apk`。
`verify-apk.ps1` 里有一份「必须打包的类」清单，删/改名类时同步更新。
`编译OpenICQ.cmd --no-pause` 可一次完成构建、复制和正式签名；签名脚本支持 `OPENICQ_KEYSTORE_PASSWORD` 环境变量。

### 真机验证清单（看 `OpenICQ` 日志）
1. 每个进程启动时：`已读取配置 (进程)：型号=…，空间尾巴=…，纯黑=…，星空=…` —— 值不对说明没 `publish`。
2. `型号伪装=… 生效(…SystemProperties=true, Pandora=true, Build.MODEL=true)`。
3. `已注册夜间纯黑主题 (main)` → `夜间纯黑已应用：主题 1103 改写 N 个颜色`。
4. `QQ 纯黑星空已应用到消息页`、`聊天顶栏星空已应用（状态栏延伸=true）`。
5. 空间尾巴：在「我的手机标识」选手机候选保存后，`空间保存尾巴: squa=… → 发送 strShow=<配置>;…`。
   最终效果只能从**另一个账号**看说说尾巴确认。

---

## 待办 / 已知问题
- 在线机型（「xx 在线」）：未做。需要在 MSF 进程找登录/状态上报里的机型字段，并确认原生库是否直接读系统属性。
- 聊天页顶栏识别依赖类名启发式，QQ 换版本后先看「顶部候选」日志。
- 适配新 QQ 版本：改 `OpenIcqSpec.VERSION_NAME/VERSION_CODE`，并逐个核对上面列出的类名/方法名/混淆名。

> **2026-11-24 修复说明（空间尾巴）**：保存链路有三跳，`QqQzoneTail` 现在三处都改写（幂等）：
> ① `QzoneDeviceTagJsPlugin.handleJsRequest`（H5 所在 WebView 进程，JS 方法 `SetUserTail`，改 JSON 里的 `strIdentifySqua`）
> ② `RemoteRequestSender.setUserTail(diy, tail, icon, squa)`（同进程，跨进程发往 :qzone 前）
> ③ `SetUserTailReq(squa, diy, tag)` 构造（:qzone，真正发往服务器）。
> 安装不再限制进程（类不存在时静默跳过）。日志：`空间网页调用 …`、`空间候选（只读）= …`、`空间尾巴/网页已改写`、`空间尾巴/转发`、`空间保存尾巴:`。
> 如果三条都没出现，说明 H5 根本没发起保存（例如点的是「当前已选中」的那一项），换一个候选再点。
## 空间尾巴：当前最终方案（2026-11-24 22:3x 真机确认「完美大小写」）
> 以本节为准，上文旧描述（「不改本地显示」「已删除 QqDisplayAdapter」）已过时。

服务器规则（日志实测）：
- 候选由**每个空间请求**的设备信息 `f=<厂商>&m=<型号>` 生成，内容为 `小写(f + " " + m)`；保存的 `strShow` 只有和候选忽略大小写一致才被接受；发说说时设备信息也要一致，否则回退成默认机型。
- 服务器**强制小写**存储/展示，客户端无法让别人看到大写。

实现（`QqQzoneTail.kt` + `QqDisplayAdapter.kt`）：
1. `QZoneRequest.getDeviceInfo()`：所有空间请求的 `f/m` 换成空间尾巴（`splitLabel`：首个空格前为 f，其余为 m；单个词则 f 为空）。QQ 设置页/登录不是空间请求，不受影响。→ 别人看到的内容 = 输入内容（小写）。
2. 保存链路三处改写 `strShow`：`QzoneDeviceTagJsPlugin.handleJsRequest` → `RemoteRequestSender.setUserTail` → `SetUserTailReq`。
3. 本机大小写：H5 候选列表（`onWebEvent` 的 `restoreListCase`）和本人说说尾巴（`QqDisplayAdapter`，混淆类 `com.qzone.reborn.feedx.presenter.bo.z`）按配置大小写显示；**只在与配置仅差大小写时替换**，其他设备的旧说说不动。
4. 诊断：`确认回调: 服务器保存的尾巴=「…」` 读取 `SetUserTailRsp.strTailNoIcon/strTailName`。

> **2027-01-01 适配 QQ 9.3.50（15730）**：版本门禁切到 9.3.50/15730；空间显示改为 `presenter.bo.z` 与 `CellReferInfo` V2；设置入口改为 `setting.main.b.f`、`processor.i` 主构造与 `B` 监听器、`processor.b` 的 Kotlin 默认参数构造；`AppRuntime` 不再硬编码包名，改从 `BaseApplicationImpl.getRuntime()` 的返回类型解析。静态已对照 9.3.50 源码核对 hook 签名，APK 已构建并通过签名/打包校验；真机行为和主题配色仍需安装后验证。
