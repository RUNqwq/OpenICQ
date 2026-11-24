package org.runlove.oicq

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
}
