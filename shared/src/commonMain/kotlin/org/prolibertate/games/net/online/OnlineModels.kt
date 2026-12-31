package org.prolibertate.games.net.online

import kotlinx.serialization.Serializable
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.PlayerSlot

const val ONLINE_ROOM_CODE_LEN = 6

@Serializable
enum class UserRole { USER, ADMIN }

@Serializable
enum class MfaPolicy { OPTIONAL, REQUIRED_ADMINS, REQUIRED_ALL }

@Serializable
data class AuthUser(
    val id: String,
    val username: String,
    val displayName: String,
    val role: UserRole = UserRole.USER,
    val disabled: Boolean = false,
    val mfaEnabled: Boolean = false,
    val mfaRequiredByPolicy: Boolean = false,
)

@Serializable
data class AuthStatusResponse(
    val setupRequired: Boolean,
    val user: AuthUser? = null,
    val mfaPolicy: MfaPolicy = MfaPolicy.OPTIONAL,
)

@Serializable
data class SetupAdminRequest(
    val username: String,
    val displayName: String,
    val password: String,
)

@Serializable
data class LoginRequest(
    val username: String,
    val password: String,
    val totpCode: String? = null,
)

@Serializable
data class LoginResponse(
    val user: AuthUser? = null,
    val token: String? = null,
    val mfaRequired: Boolean = false,
    val mfaEnrollmentRequired: Boolean = false,
    val challengeToken: String? = null,
    val totpSecret: String? = null,
    val otpauthUri: String? = null,
)

@Serializable
data class MfaVerifyRequest(
    val challengeToken: String,
    val code: String,
)

@Serializable
data class MfaSetupRequest(
    val currentPassword: String = "",
    val currentTotpCode: String = "",
)

@Serializable
data class MfaSetupResponse(
    val secret: String,
    val otpauthUri: String,
)

@Serializable
data class MfaCodeRequest(
    val code: String,
    val currentPassword: String = "",
    val currentTotpCode: String = "",
)

@Serializable
data class MfaDisableRequest(
    val password: String,
)

@Serializable
data class AdminSecuritySettingsDto(
    val mfaPolicy: MfaPolicy,
)

@Serializable
data class ApiErrorResponse(val error: String)

@Serializable
enum class RoomStatus { LOBBY, PLAYING, FINISHED }

@Serializable
enum class RoomKind { GAME, SCOREKEEPER }

@Serializable
data class RoomSeatDto(
    val seat: Int,
    val userId: String? = null,
    val name: String,
    val team: Int,
    val isAi: Boolean,
    val isHost: Boolean = false,
    val online: Boolean = false,
    val ready: Boolean = false,
)

@Serializable
data class RoomSummary(
    val code: String,
    val kind: RoomKind = RoomKind.GAME,
    val gameId: String = "",
    val hostUserId: String,
    val hostName: String,
    val optionsJson: String = "{}",
    val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    val status: RoomStatus = RoomStatus.LOBBY,
    val summary: String = "",
    val seats: List<RoomSeatDto> = emptyList(),
    val mySeat: Int? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class CreateRoomRequest(
    val gameId: String,
    val optionsJson: String = "{}",
    val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
)

@Serializable
data class UpdateRoomRequest(
    val gameId: String? = null,
    val optionsJson: String? = null,
    val aiDifficulty: AiDifficulty? = null,
)

@Serializable
data class SetRoomReadyRequest(
    val ready: Boolean,
)

@Serializable
data class SwapSeatsRequest(
    val seatA: Int,
    val seatB: Int,
)

@Serializable
data class CreateScoreRoomRequest(
    val title: String = "",
)

@Serializable
data class RoomActionResponse(
    val room: RoomSummary,
    val tableConfigSeats: List<PlayerSlot> = emptyList(),
    val seed: Long = 0L,
)

@Serializable
data class AdminUserDto(
    val id: String,
    val username: String,
    val email: String? = null,
    val displayName: String,
    val role: UserRole,
    val disabled: Boolean,
    val mfaEnabled: Boolean = false,
    val createdAtMillis: Long,
)

@Serializable
data class AdminCreateUserRequest(
    val username: String,
    val email: String? = null,
    val displayName: String,
    val password: String,
    val role: UserRole = UserRole.USER,
)

@Serializable
data class AdminUpdateUserRequest(
    val displayName: String? = null,
    val role: UserRole? = null,
    val disabled: Boolean? = null,
    val newPassword: String? = null,
    val resetMfa: Boolean? = null,
)

@Serializable
data class AdminInviteDto(
    val id: String,
    val label: String,
    val role: UserRole,
    val expiresAtMillis: Long,
    val used: Boolean,
    val usedByUsername: String? = null,
    val createdAtMillis: Long,
)

@Serializable
data class AdminCreateInviteRequest(
    val label: String = "",
    val role: UserRole = UserRole.USER,
    val expiresInHours: Int = 168,
)

@Serializable
data class AdminCreateInviteResponse(
    val invite: AdminInviteDto,
    val code: String,
    val url: String,
)

@Serializable
data class AcceptInviteRequest(
    val code: String,
    val username: String,
    val displayName: String,
    val password: String,
)

/** Normalises a typed room code (trim, uppercase, alphanumeric). */
fun normalizeRoomCode(raw: String): String =
    raw.trim().uppercase().filter { it.isLetterOrDigit() }

/**
 * Extracts an online room code from either a bare 6-character code or a URL
 * containing `/room/CODE`, `/score/CODE`, or `?room=CODE` / `?score=CODE`.
 */
fun parseOnlineRoomInput(raw: String): Pair<RoomKind, String>? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val lower = trimmed.lowercase()
    val scorePath = Regex("""/score/([a-z0-9]{4,12})""", RegexOption.IGNORE_CASE).find(trimmed)
    if (scorePath != null) return RoomKind.SCOREKEEPER to normalizeRoomCode(scorePath.groupValues[1])
    val roomPath = Regex("""/room/([a-z0-9]{4,12})""", RegexOption.IGNORE_CASE).find(trimmed)
    if (roomPath != null) return RoomKind.GAME to normalizeRoomCode(roomPath.groupValues[1])
    val scoreQuery = Regex("""[?&]score=([a-z0-9]{4,12})""", RegexOption.IGNORE_CASE).find(trimmed)
    if (scoreQuery != null) return RoomKind.SCOREKEEPER to normalizeRoomCode(scoreQuery.groupValues[1])
    val roomQuery = Regex("""[?&]room=([a-z0-9]{4,12})""", RegexOption.IGNORE_CASE).find(trimmed)
    if (roomQuery != null) return RoomKind.GAME to normalizeRoomCode(roomQuery.groupValues[1])
    if (!lower.contains("://") && !lower.contains('/')) {
        val code = normalizeRoomCode(trimmed)
        if (code.length in 4..12) return RoomKind.GAME to code
    }
    return null
}
