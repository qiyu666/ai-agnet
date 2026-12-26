package com.agnet.app.agent

import com.agnet.app.App
import com.google.gson.JsonObject

private fun JsonObject.memStr(key: String, def: String = ""): String {
    val el = get(key) ?: return def
    return if (el.isJsonPrimitive) el.asString else def
}

private fun JsonObject.memLong(key: String, def: Long = 0L): Long {
    val el = get(key) ?: return def
    return runCatching { if (el.isJsonPrimitive) el.asLong else def }.getOrDefault(def)
}

/** 保存一条长期记忆（跨对话生效）。 */
class SaveMemoryTool(private val app: App) : AgentTool {
    override val name = "save_memory"
    override val description =
        "保存一条值得长期记住的信息（用户偏好、项目背景、重要结论、约定）。下次对话会自动带上。不要保存密码/API Key 等敏感信息。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "content" to mapOf("type" to "string", "description" to "要记住的内容（一句话或一小段）")
        ),
        "required" to listOf("content")
    )

    override suspend fun run(args: JsonObject): String {
        val content = args.memStr("content").trim()
        if (content.isEmpty()) return "缺少 content 参数"
        val id = app.memoryRepo.add(content)
        return if (id > 0) "已保存记忆 #$id：${content.take(80)}" else "保存失败"
    }
}

/** 列出当前所有长期记忆。 */
class ListMemoriesTool(private val app: App) : AgentTool {
    override val name = "list_memories"
    override val description = "列出当前保存的所有长期记忆。"
    override val parameters = mapOf("type" to "object", "properties" to emptyMap<String, Any?>())

    override suspend fun run(args: JsonObject): String {
        val list = app.memoryRepo.all()
        if (list.isEmpty()) return "目前没有保存任何长期记忆。"
        val sb = StringBuilder("长期记忆（共 ${list.size} 条）：\n")
        list.forEach { m -> sb.append("#").append(m.id).append("  ").append(m.content).append('\n') }
        return sb.toString().trimEnd()
    }
}

/** 删除一条长期记忆。 */
class DeleteMemoryTool(private val app: App) : AgentTool {
    override val name = "delete_memory"
    override val description = "按编号删除一条长期记忆（编号可用 list_memories 查看）。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "id" to mapOf("type" to "integer", "description" to "记忆编号")
        ),
        "required" to listOf("id")
    )

    override suspend fun run(args: JsonObject): String {
        val id = args.memLong("id")
        if (id <= 0L) return "缺少有效的 id 参数"
        app.memoryRepo.delete(id)
        return "已删除记忆 #$id"
    }
}
