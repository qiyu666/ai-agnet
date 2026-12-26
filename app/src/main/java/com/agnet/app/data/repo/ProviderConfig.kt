package com.agnet.app.data.repo

/** 一个已配置的 AI 供应商（可同时保存多个，聊天页可快速切换）。 */
data class ProviderConfig(
    val id: String = "",
    val name: String = "",
    /** 来自哪个预设（ProviderPreset.id），用于默认模型列表与显示。 */
    val presetId: String = "",
    val baseUrl: String = "",
    val apiKey: String = "",
    /** 当前选中的模型。 */
    val model: String = "",
    /** 用户为该供应商添加的模型列表（聊天页快速切换用）。 */
    val addedModels: List<String> = emptyList(),
    /** 通过 /models 拉取到的模型列表（缓存）。 */
    val models: List<String> = emptyList(),
    val contextTokens: Int = 0,
    val maxOutputTokens: Int = 0
)
