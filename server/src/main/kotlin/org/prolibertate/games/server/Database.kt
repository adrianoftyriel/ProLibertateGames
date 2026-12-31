package org.prolibertate.games.server

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement

/**
 * Single-connection SQLite wrapper with WAL mode and serialized writes.
 * SQLite handles tens of thousands of ops/sec cleanly when writes are serialized
 * in-process via [withConnection].
 */
class Database(path: String) : AutoCloseable {
    private val lock = Any()
    private val conn: Connection

    init {
        if (path != ":memory:") {
            File(path).absoluteFile.parentFile?.mkdirs()
        }
        Class.forName("org.sqlite.JDBC")
        conn = DriverManager.getConnection("jdbc:sqlite:$path")
        conn.createStatement().use { st ->
            st.execute("PRAGMA journal_mode=WAL")
            st.execute("PRAGMA foreign_keys=ON")
            st.execute("PRAGMA busy_timeout=5000")
            st.execute("PRAGMA synchronous=NORMAL")
        }
        migrate()
    }

    fun <T> withConnection(block: (Connection) -> T): T = synchronized(lock) {
        block(conn)
    }

    fun <T> transaction(block: (Connection) -> T): T = synchronized(lock) {
        val prev = conn.autoCommit
        conn.autoCommit = false
        try {
            val result = block(conn)
            conn.commit()
            result
        } catch (e: Throwable) {
            runCatching { conn.rollback() }
            throw e
        } finally {
            conn.autoCommit = prev
        }
    }

    private fun migrate() = transaction { c ->
        c.createStatement().use { st ->
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS users (
                    id TEXT PRIMARY KEY,
                    username TEXT NOT NULL UNIQUE COLLATE NOCASE,
                    email TEXT,
                    display_name TEXT NOT NULL,
                    password_hash TEXT NOT NULL,
                    role TEXT NOT NULL DEFAULT 'USER',
                    disabled INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS sessions (
                    token_hash TEXT PRIMARY KEY,
                    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                    expires_at INTEGER NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS invites (
                    id TEXT PRIMARY KEY,
                    token_hash TEXT NOT NULL UNIQUE,
                    label TEXT NOT NULL DEFAULT '',
                    role TEXT NOT NULL DEFAULT 'USER',
                    created_by TEXT REFERENCES users(id) ON DELETE SET NULL,
                    used_by TEXT REFERENCES users(id) ON DELETE SET NULL,
                    expires_at INTEGER NOT NULL,
                    created_at INTEGER NOT NULL,
                    used_at INTEGER
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS rooms (
                    code TEXT PRIMARY KEY,
                    kind TEXT NOT NULL DEFAULT 'GAME',
                    game_id TEXT NOT NULL DEFAULT '',
                    options_json TEXT NOT NULL DEFAULT '{}',
                    ai_difficulty TEXT NOT NULL DEFAULT 'MEDIUM',
                    seed INTEGER NOT NULL DEFAULT 0,
                    host_user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                    status TEXT NOT NULL DEFAULT 'LOBBY',
                    state_json TEXT,
                    summary TEXT NOT NULL DEFAULT '',
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS room_seats (
                    room_code TEXT NOT NULL REFERENCES rooms(code) ON DELETE CASCADE,
                    seat INTEGER NOT NULL,
                    user_id TEXT REFERENCES users(id) ON DELETE SET NULL,
                    display_name TEXT NOT NULL,
                    kind TEXT NOT NULL,
                    team INTEGER NOT NULL,
                    PRIMARY KEY (room_code, seat)
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS score_sheets (
                    room_code TEXT PRIMARY KEY REFERENCES rooms(code) ON DELETE CASCADE,
                    revision INTEGER NOT NULL DEFAULT 0,
                    sheet_json TEXT NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS mcp_tokens (
                    id TEXT PRIMARY KEY,
                    token_hash TEXT NOT NULL UNIQUE,
                    label TEXT NOT NULL DEFAULT '',
                    created_by TEXT REFERENCES users(id) ON DELETE SET NULL,
                    created_at INTEGER NOT NULL,
                    last_used_at INTEGER,
                    revoked_at INTEGER
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS debug_snapshots (
                    id TEXT PRIMARY KEY,
                    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                    game_id TEXT NOT NULL,
                    note TEXT NOT NULL DEFAULT '',
                    config_json TEXT NOT NULL,
                    local_seat INTEGER NOT NULL DEFAULT 0,
                    state_json TEXT NOT NULL,
                    history_json TEXT NOT NULL DEFAULT '[]',
                    summary TEXT NOT NULL DEFAULT '',
                    created_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS server_settings (
                    key TEXT PRIMARY KEY,
                    value TEXT NOT NULL
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS mfa_challenges (
                    token_hash TEXT PRIMARY KEY,
                    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                    kind TEXT NOT NULL,
                    expires_at INTEGER NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_sessions_user ON sessions(user_id)")
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_room_seats_user ON room_seats(user_id)")
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_rooms_status ON rooms(status, updated_at)")
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_debug_snapshots_created ON debug_snapshots(created_at)")
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_mfa_challenges_user ON mfa_challenges(user_id)")

            // Additive columns on users for TOTP MFA (safe on existing SQLite DBs).
            val userCols = st.executeQuery("PRAGMA table_info(users)").use { rs ->
                buildSet { while (rs.next()) add(rs.getString("name")) }
            }
            if ("totp_secret" !in userCols) {
                st.executeUpdate("ALTER TABLE users ADD COLUMN totp_secret TEXT")
            }
            if ("totp_enabled" !in userCols) {
                st.executeUpdate("ALTER TABLE users ADD COLUMN totp_enabled INTEGER NOT NULL DEFAULT 0")
            }
            if ("totp_pending_secret" !in userCols) {
                st.executeUpdate("ALTER TABLE users ADD COLUMN totp_pending_secret TEXT")
            }
            if ("totp_last_step" !in userCols) {
                st.executeUpdate("ALTER TABLE users ADD COLUMN totp_last_step INTEGER")
            }

            // Additive ready flag on room_seats for lobby ready-check.
            val seatCols = st.executeQuery("PRAGMA table_info(room_seats)").use { rs ->
                buildSet { while (rs.next()) add(rs.getString("name")) }
            }
            if ("ready" !in seatCols) {
                st.executeUpdate("ALTER TABLE room_seats ADD COLUMN ready INTEGER NOT NULL DEFAULT 0")
            }

            // Additive attempts counter and per-challenge pending_secret on mfa_challenges.
            val challengeCols = st.executeQuery("PRAGMA table_info(mfa_challenges)").use { rs ->
                buildSet { while (rs.next()) add(rs.getString("name")) }
            }
            if ("attempts" !in challengeCols) {
                st.executeUpdate("ALTER TABLE mfa_challenges ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0")
            }
            if ("pending_secret" !in challengeCols) {
                st.executeUpdate("ALTER TABLE mfa_challenges ADD COLUMN pending_secret TEXT")
            }

            // Additive expiry on mcp_tokens.
            val mcpCols = st.executeQuery("PRAGMA table_info(mcp_tokens)").use { rs ->
                buildSet { while (rs.next()) add(rs.getString("name")) }
            }
            if ("expires_at" !in mcpCols) {
                st.executeUpdate("ALTER TABLE mcp_tokens ADD COLUMN expires_at INTEGER")
            }

            // Scorekeeper membership table (join-with-room-code access control).
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS score_room_members (
                    room_code TEXT NOT NULL REFERENCES rooms(code) ON DELETE CASCADE,
                    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                    joined_at INTEGER NOT NULL,
                    PRIMARY KEY (room_code, user_id)
                )
                """.trimIndent(),
            )
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_score_members_user ON score_room_members(user_id)")
            // Backfill existing scorekeeper room hosts so they keep access.
            st.executeUpdate(
                """
                INSERT OR IGNORE INTO score_room_members(room_code, user_id, joined_at)
                SELECT code, host_user_id, created_at FROM rooms WHERE kind = 'SCOREKEEPER'
                """.trimIndent(),
            )
        }
    }

    override fun close() = synchronized(lock) {
        runCatching { conn.close() }
        Unit
    }
}

internal inline fun <T> PreparedStatement.useExec(block: (PreparedStatement) -> T): T = use(block)
