package org.prolibertate.games.mcp

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Result of handling a single MCP Streamable HTTP POST body.
 * When [body] is null, the HTTP layer should return `202 Accepted` (notification).
 */
data class McpHttpResponse(
    val statusCode: Int,
    val body: String?,
)

/**
 * Stateless MCP JSON-RPC 2.0 protocol handler implementing the Streamable HTTP
 * transport (`2025-03-26`, backward-compatible with `2024-11-05`).
 */
class McpProtocolHandler(
    private val service: GameInspectorService,
    private val serverName: String,
    private val serverVersion: String,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val prettyJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun handleJson(rawBody: String): McpHttpResponse {
        val parsed = runCatching { json.parseToJsonElement(rawBody) }.getOrElse {
            return McpHttpResponse(
                statusCode = 400,
                body = json.encodeToString(rpcError(JsonNull, -32700, "Parse error: invalid JSON")),
            )
        }
        return when (parsed) {
            is JsonObject -> {
                val reply = handleSingle(parsed)
                if (reply == null) McpHttpResponse(202, null)
                else McpHttpResponse(200, json.encodeToString(reply))
            }
            is JsonArray -> {
                if (parsed.isEmpty()) {
                    McpHttpResponse(400, json.encodeToString(rpcError(JsonNull, -32600, "Empty batch")))
                } else {
                    val replies = buildJsonArray {
                        for (item in parsed) {
                            val obj = item as? JsonObject
                            if (obj == null) {
                                add(rpcError(JsonNull, -32600, "Invalid Request"))
                            } else {
                                handleSingle(obj)?.let { add(it) }
                            }
                        }
                    }
                    if (replies.isEmpty()) McpHttpResponse(202, null)
                    else McpHttpResponse(200, json.encodeToString(replies))
                }
            }
            else -> McpHttpResponse(
                statusCode = 400,
                body = json.encodeToString(rpcError(JsonNull, -32600, "Invalid Request")),
            )
        }
    }

    private fun handleSingle(req: JsonObject): JsonObject? {
        val id: JsonElement? = req["id"]
        val method = req.str("method")
            ?: return if (id == null) null else rpcError(id, -32600, "Missing method")

        val params = req.obj("params") ?: buildJsonObject {}
        val isNotification = id == null || id is JsonNull && method.startsWith("notifications/")

        return when (method) {
            "initialize" -> {
                val clientProto = params.str("protocolVersion")
                val chosenProto = if (clientProto == "2024-11-05" || clientProto == "2025-03-26") {
                    clientProto
                } else {
                    "2025-03-26"
                }
                val result = buildJsonObject {
                    put("protocolVersion", chosenProto)
                    putJsonObject("capabilities") {
                        putJsonObject("tools") {
                            put("listChanged", false)
                        }
                    }
                    putJsonObject("serverInfo") {
                        put("name", serverName)
                        put("version", serverVersion)
                    }
                    put(
                        "instructions",
                        "Read-only game state inspector for Pro Libertate Games. Start with list_games, then call explain_game, get_game_state, get_move_history, get_legal_moves, or check_move.",
                    )
                }
                if (id == null) null else rpcResult(id, result)
            }

            "notifications/initialized", "notifications/cancelled" -> null

            "ping" -> if (isNotification) null else rpcResult(id!!, buildJsonObject {})

            "tools/list" -> {
                if (isNotification) return null
                rpcResult(id!!, buildJsonObject { put("tools", service.listTools()) })
            }

            "tools/call" -> {
                if (isNotification) return null
                val name = params.str("name")
                    ?: return rpcError(id!!, -32602, "Missing tool name")
                val args = params.obj("arguments") ?: buildJsonObject {}
                val toolResult = service.callTool(name, args)
                val text = prettyJson.encodeToString(toolResult.jsonPayload)
                val result = buildJsonObject {
                    putJsonArray("content") {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", text)
                        })
                    }
                    put("structuredContent", toolResult.jsonPayload)
                    put("isError", toolResult.isError)
                }
                rpcResult(id!!, result)
            }

            else -> {
                if (isNotification) null else rpcError(id!!, -32601, "Method not found: $method")
            }
        }
    }

    private fun rpcResult(id: JsonElement, result: JsonObject): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }

    private fun rpcError(id: JsonElement, code: Int, message: String): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        putJsonObject("error") {
            put("code", code)
            put("message", message)
        }
    }
}
