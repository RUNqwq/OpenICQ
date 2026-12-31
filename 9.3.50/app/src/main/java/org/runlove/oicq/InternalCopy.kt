package org.runlove.oicq

// 非界面常用文案和内部格式
internal object InternalCopy {
    const val 图标描述 = "OpenICQ 企鹅"
    const val 功能未适配说明 = "未适配 · 可保存配置，不会应用到 QQ"
    const val 显示名称提示 = "显示名称（保留大小写）"
    const val 名称预览标题 = "名称预览"
    const val 错误分隔符 = "；"
    fun 导出成功提示(路径: String) = "已导出：$路径"
    fun 导出失败提示(原因: String) = "导出失败：$原因"
    fun 未适配后缀(提示: String) = " $提示"
}

// 配置校验与日志导出提示
internal object ValidationCopy {
    const val 设备名称无效 = "设备名称无效（限 64 字，不含换行或控制字符）"
    const val 不支持的旧配置版本 = "不支持的旧配置版本"
    const val 配置文件过大 = "配置文件过大"
    const val 配置文件包含空字符 = "配置文件包含无效的空字符"
    fun 配置节名称为空(line: Int) = "第 $line 行的配置节名称为空"
    fun 配置行无法解析(line: Int) = "第 $line 行无法解析"
    fun 配置键名为空(line: Int) = "第 $line 行的键名为空"
    fun 重复定义字段(line: Int, field: String) = "第 $line 行重复定义 $field"
    fun 不支持的配置格式(version: String?) = "不支持的配置格式：$version"
    fun 应为布尔值(key: String) = "$key 应为 true/false"
    fun 应为字符串(key: String) = "$key 应为字符串"
    fun 包含未转义引号(key: String) = "$key 包含未转义的引号"
    fun 包含不支持的转义(key: String) = "$key 包含不支持的转义"

    const val 没有模块日志 = "没有模块日志。复现后请从 QQ 设置里的 OpenICQ 入口进入。"
    const val 无法读取配置目录 = "无法读取配置目录"
    const val 日志目录名称冲突 = "配置目录已有一个名为 Log 的文件"
    const val 无法创建日志目录 = "无法创建 Log 目录"
    const val 无法创建日志文件 = "无法创建日志文件"
    const val 无法打开日志文件 = "无法打开日志文件"
}

// 配置文件读写提示
internal object StorageCopy {
    const val 无法打开文件 = "无法打开文件"
    const val 没有写入权限 = "所选文件夹没有写入权限，请重新选择并授权"
    const val 校验失败 = "写入后校验失败，请检查文件管理器或存储空间"
    const val 无法打开写入流 = "无法打开写入流"
    const val 无法创建文件 = "无法创建文件"
    const val 无法列出所选文件夹 = "无法列出所选文件夹"
    const val 编码无效 = "文件编码无法识别，请保存为 UTF-8"
    const val 文件夹只读 = "文件夹仅获读取权限，如需保存请重新授权"
    fun 读取文件夹失败(原因: String) = "无法读取所选文件夹：$原因"
    fun 缺少配置项(文件: String) = "$文件 没有对应的配置项"
    fun 读取失败(文件: String, 原因: String) = "$文件：$原因"
    fun 旧配置失败(原因: String?) = "旧合并配置：$原因"
    fun 已读取(文件: List<String>) = "读取 ${文件.joinToString(" + ")}"
    fun 未找到(文件: String) = "未找到 $文件"
    fun 保留本地值(原因: List<String>) = "${原因.joinToString(InternalCopy.错误分隔符)}，保留对应的本地值"
    fun 保存失败(文件: String, 原因: String) = "无法保存 $文件：$原因"
}
