package com.example.agnet.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

/** Read / write the Android clipboard. */
object ClipboardGetTool : Tool {
    override val name = "clipboard_get"
    override val description = "读取系统剪贴板当前文本。"
    override val parameters = Schema.obj()

    override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput {
        val cm = ctx.appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx.appContext)?.toString()
        return ToolOutput(text?.ifEmpty { "(剪贴板为空)" } ?: "(剪贴板为空)")
    }
}

object ClipboardSetTool : Tool {
    override val name = "clipboard_set"
    override val description = "把文本写入系统剪贴板。"
    override val parameters = Schema.obj(
        required = listOf("text"),
        "text" to Schema.string("要写入剪贴板的文本")
    )

    override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput {
        val text = Args.str(args, "text", "")!!
        val cm = ctx.appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Agnet", text))
        return ToolOutput("已复制 ${text.length} 字符到剪贴板")
    }
}
