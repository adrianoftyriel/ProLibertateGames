package org.prolibertate.games.server

import java.io.File

data class ServerConfig(
    val host: String,
    val port: Int,
    val dbPath: String,
    val staticDir: File,
    val audioDir: File,
    val publicUrl: String,
    val trustProxy: Boolean,
    val sessionTtlDays: Long,
    val finishedRoomTtlHours: Long,
    val setupToken: String = "",
) {
    companion object {
        fun fromEnv(): ServerConfig = ServerConfig(
            host = System.getenv("PLG_HOST")?.takeIf { it.isNotBlank() } ?: "0.0.0.0",
            port = System.getenv("PLG_PORT")?.toIntOrNull() ?: 8080,
            dbPath = System.getenv("PLG_DB_PATH")?.takeIf { it.isNotBlank() } ?: "data/plg.db",
            staticDir = File(System.getenv("PLG_STATIC_DIR")?.takeIf { it.isNotBlank() } ?: "web"),
            audioDir = File(System.getenv("PLG_AUDIO_DIR")?.takeIf { it.isNotBlank() } ?: "audio"),
            publicUrl = System.getenv("PLG_PUBLIC_URL")?.trim()?.trimEnd('/').orEmpty(),
            trustProxy = System.getenv("PLG_TRUST_PROXY")?.equals("false", ignoreCase = true) != true,
            sessionTtlDays = System.getenv("PLG_SESSION_TTL_DAYS")?.toLongOrNull()?.coerceIn(1L, 365L) ?: 30L,
            finishedRoomTtlHours = System.getenv("PLG_FINISHED_ROOM_TTL_HOURS")?.toLongOrNull()?.coerceIn(1L, 720L) ?: 72L,
            setupToken = System.getenv("PLG_SETUP_TOKEN")?.trim().orEmpty(),
        )
    }
}
