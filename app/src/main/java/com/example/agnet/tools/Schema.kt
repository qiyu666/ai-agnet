package com.example.agnet.tools

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/** Small DSL for building JSON-schema parameter objects without boilerplate. */
object Schema {

    fun obj(required: List<String> = emptyList(), vararg props: Pair<String, JsonObject>): JsonObject {
        val o = JsonObject()
        o.addProperty("type", "object")
        val p = JsonObject()
        props.forEach { (name, schema) -> p.add(name, schema) }
        o.add("properties", p)
        if (required.isNotEmpty()) {
            val r = JsonArray()
            required.forEach { r.add(it) }
            o.add("required", r)
        }
        return o
    }

    fun string(description: String): JsonObject = JsonObject().apply {
        addProperty("type", "string")
        addProperty("description", description)
    }

    fun int(description: String): JsonObject = JsonObject().apply {
        addProperty("type", "integer")
        addProperty("description", description)
    }

    fun bool(description: String): JsonObject = JsonObject().apply {
        addProperty("type", "boolean")
        addProperty("description", description)
    }

    fun enum(description: String, vararg values: String): JsonObject = JsonObject().apply {
        addProperty("type", "string")
        addProperty("description", description)
        val e = JsonArray()
        values.forEach { e.add(it) }
        add("enum", e)
    }
}

/** Helpers to read loosely-typed LLM arguments. */
object Args {
    fun str(args: Map<String, Any?>, key: String, default: String? = null): String? {
        val v = args[key] ?: return default
        return when (v) {
            is String -> v
            is Number -> v.toString()
            is Boolean -> v.toString()
            else -> v.toString()
        }
    }

    fun int(args: Map<String, Any?>, key: String, default: Int): Int =
        when (val v = args[key]) {
            is Number -> v.toInt()
            is String -> v.toIntOrNull() ?: default
            else -> default
        }

    fun bool(args: Map<String, Any?>, key: String, default: Boolean): Boolean =
        when (val v = args[key]) {
            is Boolean -> v
            is String -> v.equals("true", true) || v == "1"
            else -> default
        }
}
