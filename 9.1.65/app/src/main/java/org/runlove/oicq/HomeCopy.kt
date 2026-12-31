package org.runlove.oicq

// 应用文案 按界面分组 修改右侧引号里的文字即可 带 $ 的部分是实际数据显示的位置
internal object HomeCopy {
    const val 主页标题 = "OpenICQ"
    const val 已激活状态 = "已激活"
    const val 未激活状态 = "未激活"
    const val 软件版本标题 = "软件版本"
    const val QQ版本标题 = "QQ版本"
    const val 框架版本标题 = "框架版本"
    const val 安卓版本标题 = "安卓版本"
    const val 手机型号标题 = "手机型号"
    const val 框架未连接 = "未连接"
    const val 框架未适配 = "未适配"
    const val 框架读取失败 = "无法读取框架版本"
    const val QQ读取失败 = "无法读取QQ版本 请确认已安装QQ并检查应用列表权限 Root权限或框架作用域"
    const val 机型未识别 = "未识别手机名称"
    const val 正在读取 = "读取中"
    const val 未知版本 = "未知"
}

// 关于页
internal object AboutCopy {
    const val 作者 = "润|RUN"
    const val 作者说明 = "点击跳转润的网站"
    const val 感谢标题 = "感谢项目"
    const val 网页打开失败 = "无法打开网页 请检查浏览器"
    val 感谢项目 = listOf(
        "QAuxiliary" to "https://github.com/cinit/QAuxiliary",
        "MIUIX" to "https://github.com/compose-miuix-ui/miuix",
        "HyperCeiler" to "https://hyperceiler.sevtinge.com/",
        "KernelSU" to "https://kernelsu.org/",
    )
}

internal object LicenseCopy {
    const val 标题 = "开源许可"
    const val 入口说明 = "查看 Hook 源码与第三方组件的许可证"
    const val Hook标题 = "OpenICQ QQ Hook 源码"
    const val Hook说明 = "仅适用于公开的 Hook 源码中项目有权授权的部分 不适用于整个 APK"
    const val HyperCeiler标题 = "HyperCeiler"
    const val HyperCeiler说明 = "动态背景着色器"
    const val Miuix标题 = "Miuix"
    const val Miuix说明 = "界面组件库"
    const val 返回 = "返回"
    const val 关闭 = "关闭"
}

// 设置 导航和操作提示
internal object SettingsCopy {

    // 页签与标题
    const val 设置标题 = "设置"
    const val 主页页签 = "主页"
    const val 设置页签 = "设置"
    const val 关于页签 = "关于"

    // 重启菜单与提示
    const val 重启中按钮 = "重启中"
    const val 重启按钮 = "重启"
    const val 重启菜单标题 = "重启 QQ"
    const val 重启说明 = "关闭当前QQ并重新打开"
    const val 取消重启按钮 = "取消"
    const val 确认重启按钮 = "确认重启"
    const val 重启权限提示 = "请注入QQ或给予OICQ Root权限"
    const val 重启失败提示 = "重启QQ失败 请手动重启"
    const val 未检测到QQ提示 = "未检测到QQ"

    // 外观与QQ功能
    const val 外观分组 = "外观"
    const val 深色模式标题 = "深色模式"
    const val 功能分组 = "QQ功能"
    const val 机型伪装标题 = "机型伪装"
    const val 机型伪装说明 = "改写QQ读到的型号 品牌保持手机本身 品牌会不展示 所以无需修改"
    const val 机型输入提示 = "未配置则使用本机型号"
    const val 机型字符警告 = "型号不能含 & = % + 字符"
    const val 空间尾巴标题 = "QQ空间尾巴"
    const val 空间尾巴说明 = "独立于设备伪装 可填任意文字"
    const val 尾巴输入提示 = "未配置则使用本机型号"
    const val 尾巴字符警告 = "不能含 & = % + ; < > [ ] { } 字符"
    const val 尾巴使用说明 = "只修改发出去的那一次 可点击QQ空间自己的设备型号或别人的快速设置 保存后服务端就会记住这个名字 再发说说都用这个"
    fun 机型预览(厂商: String, 型号: String) = "$厂商 $型号"
    const val 夜间外观标题 = "夜间外观"
    const val 夜间外观说明 = "仅在QQ自带的夜间模式下生效 修改后需重启 QQ"
    const val 夜间版本限制 = "仅适配9.1.65(9558)"
    const val 纯黑配色标题 = "纯黑配色"
    const val 纯黑配色说明 = "移植自8.9.19"
    const val 星空顶栏标题 = "星空顶栏"
    const val 星空顶栏说明 = "消息列表和聊天界面顶部显示星空"

    // 配置文件与同步
    const val 配置文件标题 = "配置文件"
    const val 更换文件夹按钮 = "更换文件夹"
    const val 选择文件夹按钮 = "选择配置文件夹"
    const val 重读配置按钮 = "重新读取外部配置"
    const val 重试保存按钮 = "重试保存"
    const val 未同步提示 = "尚未同步"
    const val 选择目录提示 = "请选择一个目录作为配置存储目录"
    const val 外观保存失败 = "无法保存外观配置"
    const val 配置保存失败 = "无法保存QQ配置"
    const val 本地保存提示 = "已保存到模块本地 选择文件夹后可从外部编辑"
    const val 配置读写失败 = "无法读取或保存配置"
    const val 等待框架提示 = "等待框架连接"
    const val 已同步提示 = "已同步到QQ 重启QQ后生效"
    const val 未选文件夹提示 = "尚未选择文件夹 现在使用模块本地配置"
    fun 已选文件夹提示(文件名: String) = "已选择文件夹 外观由${文件名}保存"
    const val 配置自动保存提示 = "已自动保存配置"
    const val 本地自动保存提示 = "已自动保存到模块本地"
    const val 未知错误 = "未知错误"
    fun 同步失败提示(原因: String) = "同步失败：$原因"
    fun 框架不支持提示(接口版本: Int) = "框架不支持远程配置(需要API$接口版本)"

    // 主页版本信息
    fun 框架信息(名称: String?, 版本: String?, 版本号: Number, 接口版本: Number, 后缀: String) = "$名称 $版本($版本号)API $接口版本$后缀"
    fun 版本信息(名称: String, 版本号: Long) = "$名称($版本号)"
}
