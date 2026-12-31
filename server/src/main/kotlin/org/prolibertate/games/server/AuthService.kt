package org.prolibertate.games.server

import org.prolibertate.games.mcp.AdminCreateMcpTokenResponse
import org.prolibertate.games.mcp.McpTokenDto
import org.prolibertate.games.net.online.AdminCreateInviteRequest
import org.prolibertate.games.net.online.AdminCreateInviteResponse
import org.prolibertate.games.net.online.AdminCreateUserRequest
import org.prolibertate.games.net.online.AdminInviteDto
import org.prolibertate.games.net.online.AdminUpdateUserRequest
import org.prolibertate.games.net.online.AdminUserDto
import org.prolibertate.games.net.online.AuthUser
import org.prolibertate.games.net.online.LoginResponse
import org.prolibertate.games.net.online.MfaPolicy
import org.prolibertate.games.net.online.MfaSetupResponse
import org.prolibertate.games.net.online.UserRole
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class AuthException(val statusCode: Int, message: String) : RuntimeException(message)

class AuthService(
    private val db: Database,
    private val sessionTtlDays: Long,
) {
    /** Optional callback invoked when sessions are revoked (tokenHash == null revokes all sessions for userId). */
    @Volatile
    var onSessionsRevoked: ((userId: String, tokenHash: String?) -> Unit)? = null

    private val loginAttempts = ConcurrentHashMap<String, MutableList<Long>>()
    private val accountFailures = ConcurrentHashMap<String, MutableList<Long>>()
    private val totpFailures = ConcurrentHashMap<String, MutableList<Long>>()
    private val dummyPasswordHash: String by lazy { Crypto.hashPassword(UUID.randomUUID().toString()) }
    private val rateCheckCount = java.util.concurrent.atomic.AtomicInteger(0)

    fun isSetupRequired(): Boolean = db.withConnection { c ->
        c.createStatement().use { st ->
            st.executeQuery("SELECT COUNT(*) FROM users").use { rs ->
                rs.next() && rs.getInt(1) == 0
            }
        }
    }

    /** Creates the initial admin account strictly on first run (when 0 users exist). */
    fun setupFirstAdmin(username: String, displayName: String, password: String): Pair<AuthUser, String> {
        val cleanUser = validateUsername(username)
        val cleanDisplay = displayName.trim().ifBlank { cleanUser }.take(64)
        validatePassword(password)

        val now = System.currentTimeMillis()
        val userId = UUID.randomUUID().toString()
        val hash = Crypto.hashPassword(password)
        val token = Crypto.newToken()
        val tokenHash = Crypto.sha256Hex(token)
        val expiresAt = now + sessionTtlDays * 86_400_000L

        db.transaction { c ->
            val count = c.createStatement().use { st ->
                st.executeQuery("SELECT COUNT(*) FROM users").use { rs -> if (rs.next()) rs.getInt(1) else 0 }
            }
            if (count > 0) throw AuthException(409, "Initial admin setup is already complete.")

            c.prepareStatement(
                "INSERT INTO users(id, username, display_name, password_hash, role, disabled, created_at) VALUES(?,?,?,?,?,0,?)",
            ).use { ps ->
                ps.setString(1, userId)
                ps.setString(2, cleanUser)
                ps.setString(3, cleanDisplay)
                ps.setString(4, hash)
                ps.setString(5, UserRole.ADMIN.name)
                ps.setLong(6, now)
                ps.executeUpdate()
            }
            c.prepareStatement(
                "INSERT INTO sessions(token_hash, user_id, expires_at, created_at) VALUES(?,?,?,?)",
            ).use { ps ->
                ps.setString(1, tokenHash)
                ps.setString(2, userId)
                ps.setLong(3, expiresAt)
                ps.setLong(4, now)
                ps.executeUpdate()
            }
        }

        return AuthUser(userId, cleanUser, cleanDisplay, UserRole.ADMIN, false) to token
    }

    fun getMfaPolicy(): MfaPolicy = db.withConnection { c ->
        c.prepareStatement("SELECT value FROM server_settings WHERE key = 'mfa_policy'").use { ps ->
            ps.executeQuery().use { rs ->
                if (!rs.next()) MfaPolicy.OPTIONAL
                else runCatching { MfaPolicy.valueOf(rs.getString(1)) }.getOrDefault(MfaPolicy.OPTIONAL)
            }
        }
    }

    fun setMfaPolicy(policy: MfaPolicy) = db.withConnection { c ->
        c.prepareStatement(
            """
            INSERT INTO server_settings(key, value) VALUES('mfa_policy', ?)
            ON CONFLICT(key) DO UPDATE SET value = excluded.value
            """.trimIndent(),
        ).use { ps ->
            ps.setString(1, policy.name)
            ps.executeUpdate()
        }
    }

    fun isMfaRequired(role: UserRole, policy: MfaPolicy = getMfaPolicy()): Boolean = when (policy) {
        MfaPolicy.OPTIONAL -> false
        MfaPolicy.REQUIRED_ADMINS -> role == UserRole.ADMIN
        MfaPolicy.REQUIRED_ALL -> true
    }

    fun login(username: String, password: String, clientKey: String, totpCode: String? = null): LoginResponse {
        enforceRateLimit(clientKey)
        val cleanUser = username.trim()
        if (cleanUser.isEmpty() || password.isEmpty()) {
            throw AuthException(400, "Username and password are required.")
        }

        val policy = getMfaPolicy()
        val record = db.withConnection { c ->
            c.prepareStatement(
                """
                SELECT id, username, display_name, password_hash, role, disabled,
                       totp_secret, totp_enabled, totp_pending_secret, totp_last_step
                FROM users WHERE username = ? COLLATE NOCASE
                """.trimIndent(),
            ).use { ps ->
                ps.setString(1, cleanUser)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) null
                    else {
                        val role = runCatching { UserRole.valueOf(rs.getString("role")) }.getOrDefault(UserRole.USER)
                        val mfaEnabled = rs.getInt("totp_enabled") != 0 && !rs.getString("totp_secret").isNullOrBlank()
                        val lastStep = rs.getLong("totp_last_step").takeIf { !rs.wasNull() }
                        UserRecord(
                            user = AuthUser(
                                id = rs.getString("id"),
                                username = rs.getString("username"),
                                displayName = rs.getString("display_name"),
                                role = role,
                                disabled = rs.getInt("disabled") != 0,
                                mfaEnabled = mfaEnabled,
                                mfaRequiredByPolicy = isMfaRequired(role, policy),
                            ),
                            passwordHash = rs.getString("password_hash"),
                            totpSecret = rs.getString("totp_secret"),
                            totpPendingSecret = rs.getString("totp_pending_secret"),
                            totpLastStep = lastStep,
                        )
                    }
                }
            }
        }

        if (record == null) {
            // Equalize timing for unknown usernames so attackers cannot enumerate accounts.
            Crypto.verifyPassword(password, dummyPasswordHash)
            throw AuthException(401, "Invalid username or password.")
        }
        enforceAccountBackoff(record.user.id)
        if (!Crypto.verifyPassword(password, record.passwordHash)) {
            recordAccountFailure(record.user.id)
            throw AuthException(401, "Invalid username or password.")
        }
        accountFailures.remove(record.user.id)
        if (record.user.disabled) {
            throw AuthException(403, "This account has been disabled.")
        }

        if (record.user.mfaEnabled && !record.totpSecret.isNullOrBlank()) {
            if (!totpCode.isNullOrBlank()) {
                enforceTotpRateLimit(record.user.id)
                val matchedStep = Totp.verify(record.totpSecret, totpCode, record.totpLastStep)
                if (matchedStep == null) {
                    recordTotpFailure(record.user.id)
                    throw AuthException(401, "Invalid or reused authenticator code.")
                }
                totpFailures.remove(record.user.id)
                updateTotpLastStep(record.user.id, matchedStep)
                val token = createSession(record.user.id)
                return LoginResponse(user = record.user, token = token)
            }
            val challenge = createMfaChallenge(record.user.id, CHALLENGE_VERIFY)
            return LoginResponse(
                mfaRequired = true,
                challengeToken = challenge,
            )
        }

        if (record.user.mfaRequiredByPolicy) {
            // Fresh per-challenge enrolment secret (never shared across logins).
            val secret = Totp.generateSecret()
            val challenge = createMfaChallenge(record.user.id, CHALLENGE_ENROLL, pendingSecret = secret)
            return LoginResponse(
                mfaEnrollmentRequired = true,
                challengeToken = challenge,
                totpSecret = secret,
                otpauthUri = Totp.otpauthUri(TOTP_ISSUER, record.user.username, secret),
            )
        }

        val token = createSession(record.user.id)
        return LoginResponse(user = record.user, token = token)
    }

    fun verifyMfaChallenge(challengeToken: String, code: String, clientKey: String): LoginResponse {
        enforceRateLimit(clientKey)
        val clean = challengeToken.trim()
        if (clean.isEmpty()) throw AuthException(400, "Missing MFA challenge token.")
        val hash = Crypto.sha256Hex(clean)
        val now = System.currentTimeMillis()
        val policy = getMfaPolicy()

        // Peek challenge & enforce per-account TOTP limit outside the throwing transaction.
        val peek = db.withConnection { c ->
            c.prepareStatement(
                """
                SELECT ch.user_id, ch.kind, ch.expires_at, ch.attempts, ch.pending_secret,
                       u.username, u.display_name, u.role, u.disabled,
                       u.totp_secret, u.totp_enabled, u.totp_pending_secret, u.totp_last_step
                FROM mfa_challenges ch
                JOIN users u ON u.id = ch.user_id
                WHERE ch.token_hash = ?
                """.trimIndent(),
            ).use { ps ->
                ps.setString(1, hash)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) null
                    else if (rs.getLong("expires_at") <= now) null
                    else {
                        val role = runCatching { UserRole.valueOf(rs.getString("role")) }.getOrDefault(UserRole.USER)
                        ChallengeRow(
                            userId = rs.getString("user_id"),
                            kind = rs.getString("kind"),
                            username = rs.getString("username"),
                            displayName = rs.getString("display_name"),
                            role = role,
                            disabled = rs.getInt("disabled") != 0,
                            attempts = rs.getInt("attempts"),
                            totpSecret = rs.getString("totp_secret"),
                            totpPendingSecret = rs.getString("pending_secret") ?: rs.getString("totp_pending_secret"),
                            totpLastStep = rs.getLong("totp_last_step").takeIf { !rs.wasNull() },
                        )
                    }
                }
            }
        } ?: throw AuthException(401, "MFA session expired. Please sign in again.")

        if (peek.disabled) throw AuthException(403, "This account has been disabled.")
        if (peek.attempts >= MAX_CHALLENGE_ATTEMPTS) {
            deleteMfaChallenge(hash)
            throw AuthException(401, "Too many failed MFA attempts. Please sign in again.")
        }
        enforceTotpRateLimit(peek.userId)

        val secretToCheck = when (peek.kind) {
            CHALLENGE_VERIFY -> peek.totpSecret?.takeIf { it.isNotBlank() }
                ?: throw AuthException(400, "MFA is not configured for this account.")
            CHALLENGE_ENROLL -> peek.totpPendingSecret?.takeIf { it.isNotBlank() }
                ?: throw AuthException(400, "MFA setup has expired. Please sign in again.")
            else -> throw AuthException(400, "Unknown MFA challenge.")
        }

        val matchedStep = Totp.verify(secretToCheck, code, peek.totpLastStep)
        if (matchedStep == null) {
            // Persist attempt count OUTSIDE any rolling-back transaction.
            val nextAttempts = incrementMfaChallengeAttempts(hash)
            recordTotpFailure(peek.userId)
            if (nextAttempts >= MAX_CHALLENGE_ATTEMPTS) {
                deleteMfaChallenge(hash)
                throw AuthException(401, "Too many failed MFA attempts. Please sign in again.")
            }
            throw AuthException(401, "Invalid or reused authenticator code.")
        }
        totpFailures.remove(peek.userId)

        val (user, token) = db.transaction { c ->
            // Atomically consume the challenge so concurrent guesses cannot reuse it.
            val deleted = c.prepareStatement(
                "DELETE FROM mfa_challenges WHERE token_hash = ? AND expires_at > ?",
            ).use { ps ->
                ps.setString(1, hash)
                ps.setLong(2, now)
                ps.executeUpdate()
            }
            if (deleted == 0) {
                throw AuthException(401, "MFA session expired. Please sign in again.")
            }

            if (peek.kind == CHALLENGE_ENROLL) {
                c.prepareStatement(
                    "UPDATE users SET totp_secret = ?, totp_enabled = 1, totp_pending_secret = NULL, totp_last_step = ? WHERE id = ?",
                ).use { ps ->
                    ps.setString(1, secretToCheck)
                    ps.setLong(2, matchedStep)
                    ps.setString(3, peek.userId)
                    ps.executeUpdate()
                }
            } else {
                c.prepareStatement("UPDATE users SET totp_last_step = ? WHERE id = ?").use { ps ->
                    ps.setLong(1, matchedStep)
                    ps.setString(2, peek.userId)
                    ps.executeUpdate()
                }
            }

            val sessionToken = Crypto.newToken()
            val expiresAt = now + sessionTtlDays * 86_400_000L
            c.prepareStatement(
                "INSERT INTO sessions(token_hash, user_id, expires_at, created_at) VALUES(?,?,?,?)",
            ).use { ps ->
                ps.setString(1, Crypto.sha256Hex(sessionToken))
                ps.setString(2, peek.userId)
                ps.setLong(3, expiresAt)
                ps.setLong(4, now)
                ps.executeUpdate()
            }

            AuthUser(
                id = peek.userId,
                username = peek.username,
                displayName = peek.displayName,
                role = peek.role,
                disabled = false,
                mfaEnabled = true,
                mfaRequiredByPolicy = isMfaRequired(peek.role, policy),
            ) to sessionToken
        }

        return LoginResponse(user = user, token = token)
    }

    fun setupMfaForUser(
        user: AuthUser,
        currentPassword: String = "",
        currentTotpCode: String = "",
    ): MfaSetupResponse {
        verifyExistingMfaIfEnabled(user.id, currentPassword, currentTotpCode)
        val secret = Totp.generateSecret()
        savePendingTotpSecret(user.id, secret)
        return MfaSetupResponse(
            secret = secret,
            otpauthUri = Totp.otpauthUri(TOTP_ISSUER, user.username, secret),
        )
    }

    fun confirmMfaForUser(
        user: AuthUser,
        code: String,
        currentPassword: String = "",
        currentTotpCode: String = "",
        keepSessionToken: String? = null,
    ): AuthUser {
        val policy = getMfaPolicy()
        verifyExistingMfaIfEnabled(user.id, currentPassword, currentTotpCode)
        db.transaction { c ->
            val pending = c.prepareStatement("SELECT totp_pending_secret FROM users WHERE id = ?").use { ps ->
                ps.setString(1, user.id)
                ps.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
            } ?: throw AuthException(400, "No pending MFA setup found. Start setup again.")
            val matchedStep = Totp.verify(pending, code, null)
                ?: throw AuthException(401, "Invalid authenticator code.")
            c.prepareStatement(
                "UPDATE users SET totp_secret = ?, totp_enabled = 1, totp_pending_secret = NULL, totp_last_step = ? WHERE id = ?",
            ).use { ps ->
                ps.setString(1, pending)
                ps.setLong(2, matchedStep)
                ps.setString(3, user.id)
                ps.executeUpdate()
            }
            revokeOtherSessions(c, user.id, keepSessionToken)
        }
        onSessionsRevoked?.invoke(user.id, null)
        return user.copy(mfaEnabled = true, mfaRequiredByPolicy = isMfaRequired(user.role, policy))
    }

    fun disableMfaForUser(user: AuthUser, password: String, keepSessionToken: String? = null): AuthUser {
        val policy = getMfaPolicy()
        if (isMfaRequired(user.role, policy)) {
            throw AuthException(400, "MFA is required by server policy and cannot be disabled.")
        }
        db.transaction { c ->
            val hash = c.prepareStatement("SELECT password_hash FROM users WHERE id = ?").use { ps ->
                ps.setString(1, user.id)
                ps.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
            } ?: throw AuthException(404, "User not found.")
            if (!Crypto.verifyPassword(password, hash)) {
                throw AuthException(401, "Incorrect password.")
            }
            c.prepareStatement(
                "UPDATE users SET totp_secret = NULL, totp_enabled = 0, totp_pending_secret = NULL, totp_last_step = NULL WHERE id = ?",
            ).use { ps ->
                ps.setString(1, user.id)
                ps.executeUpdate()
            }
            revokeOtherSessions(c, user.id, keepSessionToken)
        }
        onSessionsRevoked?.invoke(user.id, null)
        return user.copy(mfaEnabled = false, mfaRequiredByPolicy = false)
    }

    fun logout(rawToken: String?) {
        val token = rawToken?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val hash = Crypto.sha256Hex(token)
        val userId = db.withConnection { c ->
            val uid = c.prepareStatement("SELECT user_id FROM sessions WHERE token_hash = ?").use { ps ->
                ps.setString(1, hash)
                ps.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
            }
            c.prepareStatement("DELETE FROM sessions WHERE token_hash = ?").use { ps ->
                ps.setString(1, hash)
                ps.executeUpdate()
            }
            uid
        }
        if (userId != null) {
            onSessionsRevoked?.invoke(userId, hash)
        }
    }

    fun authenticate(rawToken: String?): AuthUser? {
        val token = rawToken?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val hash = Crypto.sha256Hex(token)
        val now = System.currentTimeMillis()
        val policy = getMfaPolicy()
        return db.withConnection { c ->
            c.prepareStatement(
                """
                SELECT u.id, u.username, u.display_name, u.role, u.disabled, u.totp_enabled, u.totp_secret, s.expires_at
                FROM sessions s
                JOIN users u ON u.id = s.user_id
                WHERE s.token_hash = ?
                """.trimIndent(),
            ).use { ps ->
                ps.setString(1, hash)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) return@use null
                    if (rs.getLong("expires_at") <= now) return@use null
                    if (rs.getInt("disabled") != 0) return@use null
                    val role = runCatching { UserRole.valueOf(rs.getString("role")) }.getOrDefault(UserRole.USER)
                    val mfaEnabled = rs.getInt("totp_enabled") != 0 && !rs.getString("totp_secret").isNullOrBlank()
                    AuthUser(
                        id = rs.getString("id"),
                        username = rs.getString("username"),
                        displayName = rs.getString("display_name"),
                        role = role,
                        disabled = false,
                        mfaEnabled = mfaEnabled,
                        mfaRequiredByPolicy = isMfaRequired(role, policy),
                    )
                }
            }
        }
    }

    fun listUsers(): List<AdminUserDto> = db.withConnection { c ->
        c.createStatement().use { st ->
            st.executeQuery(
                "SELECT id, username, email, display_name, role, disabled, totp_enabled, totp_secret, created_at FROM users ORDER BY created_at ASC",
            ).use { rs ->
                buildList {
                    while (rs.next()) {
                        val mfaEnabled = rs.getInt("totp_enabled") != 0 && !rs.getString("totp_secret").isNullOrBlank()
                        add(
                            AdminUserDto(
                                id = rs.getString("id"),
                                username = rs.getString("username"),
                                email = rs.getString("email"),
                                displayName = rs.getString("display_name"),
                                role = runCatching { UserRole.valueOf(rs.getString("role")) }.getOrDefault(UserRole.USER),
                                disabled = rs.getInt("disabled") != 0,
                                mfaEnabled = mfaEnabled,
                                createdAtMillis = rs.getLong("created_at"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun createUser(req: AdminCreateUserRequest): AdminUserDto {
        val cleanUser = validateUsername(req.username)
        val cleanDisplay = req.displayName.trim().ifBlank { cleanUser }.take(64)
        val cleanEmail = req.email?.trim()?.takeIf { it.isNotEmpty() }?.take(128)
        validatePassword(req.password)

        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val hash = Crypto.hashPassword(req.password)

        runCatching {
            db.withConnection { c ->
                c.prepareStatement(
                    "INSERT INTO users(id, username, email, display_name, password_hash, role, disabled, created_at) VALUES(?,?,?,?,?,?,0,?)",
                ).use { ps ->
                    ps.setString(1, id)
                    ps.setString(2, cleanUser)
                    ps.setString(3, cleanEmail)
                    ps.setString(4, cleanDisplay)
                    ps.setString(5, hash)
                    ps.setString(6, req.role.name)
                    ps.setLong(7, now)
                    ps.executeUpdate()
                }
            }
        }.onFailure {
            throw AuthException(409, "Username already exists.")
        }

        return AdminUserDto(id, cleanUser, cleanEmail, cleanDisplay, req.role, false, mfaEnabled = false, createdAtMillis = now)
    }

    fun updateUser(id: String, req: AdminUpdateUserRequest, actorId: String): AdminUserDto {
        val existing = listUsers().firstOrNull { it.id == id }
            ?: throw AuthException(404, "User not found.")

        if (id == actorId && req.disabled == true) {
            throw AuthException(400, "You cannot disable your own admin account.")
        }
        if (id == actorId && req.role == UserRole.USER) {
            throw AuthException(400, "You cannot remove your own admin role.")
        }

        val newDisplay = req.displayName?.trim()?.takeIf { it.isNotEmpty() }?.take(64) ?: existing.displayName
        val newRole = req.role ?: existing.role
        val newDisabled = req.disabled ?: existing.disabled
        val newHash = req.newPassword?.takeIf { it.isNotEmpty() }?.also { validatePassword(it) }?.let(Crypto::hashPassword)

        db.transaction { c ->
            c.prepareStatement(
                "UPDATE users SET display_name = ?, role = ?, disabled = ? WHERE id = ?",
            ).use { ps ->
                ps.setString(1, newDisplay)
                ps.setString(2, newRole.name)
                ps.setInt(3, if (newDisabled) 1 else 0)
                ps.setString(4, id)
                ps.executeUpdate()
            }
            if (newHash != null) {
                c.prepareStatement("UPDATE users SET password_hash = ? WHERE id = ?").use { ps ->
                    ps.setString(1, newHash)
                    ps.setString(2, id)
                    ps.executeUpdate()
                }
            }
            if (req.resetMfa == true) {
                c.prepareStatement(
                    "UPDATE users SET totp_secret = NULL, totp_enabled = 0, totp_pending_secret = NULL, totp_last_step = NULL WHERE id = ?",
                ).use { ps ->
                    ps.setString(1, id)
                    ps.executeUpdate()
                }
                c.prepareStatement("DELETE FROM mfa_challenges WHERE user_id = ?").use { ps ->
                    ps.setString(1, id)
                    ps.executeUpdate()
                }
            }
            if (newDisabled || newHash != null || req.resetMfa == true) {
                c.prepareStatement("DELETE FROM sessions WHERE user_id = ?").use { ps ->
                    ps.setString(1, id)
                    ps.executeUpdate()
                }
            }
            if (newDisabled) {
                c.prepareStatement("UPDATE mcp_tokens SET revoked_at = ? WHERE created_by = ? AND revoked_at IS NULL").use { ps ->
                    ps.setLong(1, System.currentTimeMillis())
                    ps.setString(2, id)
                    ps.executeUpdate()
                }
            }
        }
        if (newDisabled || newHash != null || req.resetMfa == true) {
            onSessionsRevoked?.invoke(id, null)
        }

        val newMfaEnabled = if (req.resetMfa == true) false else existing.mfaEnabled
        return existing.copy(displayName = newDisplay, role = newRole, disabled = newDisabled, mfaEnabled = newMfaEnabled)
    }

    fun deleteUser(id: String, actorId: String) {
        if (id == actorId) throw AuthException(400, "You cannot delete your own account.")
        db.transaction { c ->
            c.prepareStatement("UPDATE mcp_tokens SET revoked_at = ? WHERE created_by = ? AND revoked_at IS NULL").use { ps ->
                ps.setLong(1, System.currentTimeMillis())
                ps.setString(2, id)
                ps.executeUpdate()
            }
            c.prepareStatement("DELETE FROM users WHERE id = ?").use { ps ->
                ps.setString(1, id)
                ps.executeUpdate()
            }
        }
        onSessionsRevoked?.invoke(id, null)
    }

    fun createInvite(req: AdminCreateInviteRequest, createdBy: String, baseUrl: String): AdminCreateInviteResponse {
        val code = Crypto.newToken(18)
        val hash = Crypto.sha256Hex(code)
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val hours = req.expiresInHours.coerceIn(1, 24 * 30)
        val expiresAt = now + hours * 3_600_000L
        val label = req.label.trim().take(80)

        db.withConnection { c ->
            c.prepareStatement(
                "INSERT INTO invites(id, token_hash, label, role, created_by, expires_at, created_at) VALUES(?,?,?,?,?,?,?)",
            ).use { ps ->
                ps.setString(1, id)
                ps.setString(2, hash)
                ps.setString(3, label)
                ps.setString(4, req.role.name)
                ps.setString(5, createdBy)
                ps.setLong(6, expiresAt)
                ps.setLong(7, now)
                ps.executeUpdate()
            }
        }

        val dto = AdminInviteDto(id, label, req.role, expiresAt, false, null, now)
        val prefix = baseUrl.trimEnd('/')
        return AdminCreateInviteResponse(invite = dto, code = code, url = "$prefix/invite?code=$code")
    }

    fun listInvites(): List<AdminInviteDto> = db.withConnection { c ->
        c.createStatement().use { st ->
            st.executeQuery(
                """
                SELECT i.id, i.label, i.role, i.expires_at, i.created_at, i.used_at, u.username AS used_by_name
                FROM invites i
                LEFT JOIN users u ON u.id = i.used_by
                ORDER BY i.created_at DESC
                LIMIT 100
                """.trimIndent(),
            ).use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            AdminInviteDto(
                                id = rs.getString("id"),
                                label = rs.getString("label"),
                                role = runCatching { UserRole.valueOf(rs.getString("role")) }.getOrDefault(UserRole.USER),
                                expiresAtMillis = rs.getLong("expires_at"),
                                used = rs.getObject("used_at") != null,
                                usedByUsername = rs.getString("used_by_name"),
                                createdAtMillis = rs.getLong("created_at"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun deleteInvite(id: String) = db.withConnection { c ->
        c.prepareStatement("DELETE FROM invites WHERE id = ?").use { ps ->
            ps.setString(1, id)
            ps.executeUpdate()
        }
    }

    // -----------------------------------------------------------------------
    // MCP Bearer tokens (read-only game inspector access)
    // -----------------------------------------------------------------------

    fun createMcpToken(label: String, createdBy: String, baseUrl: String): AdminCreateMcpTokenResponse {
        val raw = "plg_mcp_${Crypto.newToken()}"
        val hash = Crypto.sha256Hex(raw)
        val id = UUID.randomUUID().toString()
        val cleanLabel = label.trim().ifBlank { "MCP Inspector" }.take(64)
        val now = System.currentTimeMillis()
        val expiresAt = now + MCP_TOKEN_TTL_DAYS * 86_400_000L
        db.withConnection { c ->
            c.prepareStatement(
                "INSERT INTO mcp_tokens(id, token_hash, label, created_by, created_at, expires_at) VALUES(?,?,?,?,?,?)",
            ).use { ps ->
                ps.setString(1, id)
                ps.setString(2, hash)
                ps.setString(3, cleanLabel)
                ps.setString(4, createdBy)
                ps.setLong(5, now)
                ps.setLong(6, expiresAt)
                ps.executeUpdate()
            }
        }
        return AdminCreateMcpTokenResponse(
            tokenInfo = McpTokenDto(
                id = id,
                label = cleanLabel,
                createdAtMillis = now,
                lastUsedAtMillis = null,
                revoked = false,
            ),
            token = raw,
            endpointUrl = "${baseUrl.trimEnd('/')}/mcp",
        )
    }

    fun listMcpTokens(): List<McpTokenDto> = db.withConnection { c ->
        c.createStatement().use { st ->
            st.executeQuery(
                "SELECT id, label, created_at, last_used_at, revoked_at FROM mcp_tokens ORDER BY created_at DESC",
            ).use { rs ->
                buildList {
                    while (rs.next()) {
                        val lastUsed = rs.getLong("last_used_at").takeIf { !rs.wasNull() }
                        val revoked = rs.getObject("revoked_at") != null
                        add(
                            McpTokenDto(
                                id = rs.getString("id"),
                                label = rs.getString("label"),
                                createdAtMillis = rs.getLong("created_at"),
                                lastUsedAtMillis = lastUsed,
                                revoked = revoked,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun revokeMcpToken(id: String) = db.withConnection { c ->
        c.prepareStatement("UPDATE mcp_tokens SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL").use { ps ->
            ps.setLong(1, System.currentTimeMillis())
            ps.setString(2, id)
            ps.executeUpdate()
        }
    }

    fun authenticateMcpToken(rawToken: String?): Boolean {
        val clean = rawToken?.trim().orEmpty()
        if (clean.isEmpty()) return false
        val hash = Crypto.sha256Hex(clean)
        val now = System.currentTimeMillis()
        return db.withConnection { c ->
            val tokenId = c.prepareStatement(
                "SELECT id, expires_at FROM mcp_tokens WHERE token_hash = ? AND revoked_at IS NULL",
            ).use { ps ->
                ps.setString(1, hash)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) null
                    else {
                        val exp = rs.getLong("expires_at").takeIf { !rs.wasNull() }
                        if (exp != null && exp <= now) null else rs.getString("id")
                    }
                }
            } ?: return@withConnection false
            c.prepareStatement("UPDATE mcp_tokens SET last_used_at = ? WHERE id = ?").use { ps ->
                ps.setLong(1, now)
                ps.setString(2, tokenId)
                ps.executeUpdate()
            }
            true
        }
    }

    fun acceptInvite(code: String, username: String, displayName: String, password: String): Pair<AuthUser, String> {
        val cleanCode = code.trim()
        if (cleanCode.isEmpty()) throw AuthException(400, "Invite code is required.")
        val cleanUser = validateUsername(username)
        val cleanDisplay = displayName.trim().ifBlank { cleanUser }.take(64)
        validatePassword(password)

        val tokenHash = Crypto.sha256Hex(cleanCode)
        val now = System.currentTimeMillis()
        val userId = UUID.randomUUID().toString()
        val pwHash = Crypto.hashPassword(password)

        val role = db.transaction { c ->
            val inviteRow = c.prepareStatement(
                "SELECT id, role, expires_at, used_at FROM invites WHERE token_hash = ?",
            ).use { ps ->
                ps.setString(1, tokenHash)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) throw AuthException(404, "Invite link is invalid.")
                    if (rs.getObject("used_at") != null) throw AuthException(410, "Invite link has already been used.")
                    if (rs.getLong("expires_at") <= now) throw AuthException(410, "Invite link has expired.")
                    rs.getString("id") to runCatching { UserRole.valueOf(rs.getString("role")) }.getOrDefault(UserRole.USER)
                }
            }

            runCatching {
                c.prepareStatement(
                    "INSERT INTO users(id, username, display_name, password_hash, role, disabled, created_at) VALUES(?,?,?,?,?,0,?)",
                ).use { ps ->
                    ps.setString(1, userId)
                    ps.setString(2, cleanUser)
                    ps.setString(3, cleanDisplay)
                    ps.setString(4, pwHash)
                    ps.setString(5, inviteRow.second.name)
                    ps.setLong(6, now)
                    ps.executeUpdate()
                }
            }.onFailure {
                throw AuthException(409, "That username is already taken.")
            }

            c.prepareStatement("UPDATE invites SET used_by = ?, used_at = ? WHERE id = ?").use { ps ->
                ps.setString(1, userId)
                ps.setLong(2, now)
                ps.setString(3, inviteRow.first)
                ps.executeUpdate()
            }

            inviteRow.second
        }

        val sessionToken = createSession(userId)
        return AuthUser(userId, cleanUser, cleanDisplay, role, false) to sessionToken
    }

    fun pruneExpiredSessions() {
        val now = System.currentTimeMillis()
        db.withConnection { c ->
            c.prepareStatement("DELETE FROM sessions WHERE expires_at <= ?").use { ps ->
                ps.setLong(1, now)
                ps.executeUpdate()
            }
            c.prepareStatement("DELETE FROM mfa_challenges WHERE expires_at <= ?").use { ps ->
                ps.setLong(1, now)
                ps.executeUpdate()
            }
        }
    }

    private fun savePendingTotpSecret(userId: String, secret: String) = db.withConnection { c ->
        c.prepareStatement("UPDATE users SET totp_pending_secret = ? WHERE id = ?").use { ps ->
            ps.setString(1, secret)
            ps.setString(2, userId)
            ps.executeUpdate()
        }
    }

    private fun updateTotpLastStep(userId: String, step: Long) = db.withConnection { c ->
        c.prepareStatement("UPDATE users SET totp_last_step = ? WHERE id = ?").use { ps ->
            ps.setLong(1, step)
            ps.setString(2, userId)
            ps.executeUpdate()
        }
    }

    private fun verifyExistingMfaIfEnabled(userId: String, currentPassword: String, currentTotpCode: String) {
        val row = db.withConnection { c ->
            c.prepareStatement(
                "SELECT password_hash, totp_enabled, totp_secret, totp_last_step FROM users WHERE id = ?",
            ).use { ps ->
                ps.setString(1, userId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) throw AuthException(404, "User not found.")
                    Triple(
                        rs.getString("password_hash"),
                        rs.getInt("totp_enabled") != 0 && !rs.getString("totp_secret").isNullOrBlank(),
                        rs.getString("totp_secret") to rs.getLong("totp_last_step").takeIf { !rs.wasNull() },
                    )
                }
            }
        }
        if (!row.second) return
        if (currentPassword.isEmpty() || !Crypto.verifyPassword(currentPassword, row.first)) {
            throw AuthException(401, "Current password is required to change MFA.")
        }
        enforceTotpRateLimit(userId)
        val secret = row.third.first ?: throw AuthException(400, "MFA secret missing.")
        val matched = Totp.verify(secret, currentTotpCode, row.third.second)
        if (matched == null) {
            recordTotpFailure(userId)
            throw AuthException(401, "Current authenticator code is invalid or reused.")
        }
        totpFailures.remove(userId)
        updateTotpLastStep(userId, matched)
    }

    private fun revokeOtherSessions(c: java.sql.Connection, userId: String, keepRawToken: String?) {
        val keepHash = keepRawToken?.trim()?.takeIf { it.isNotEmpty() }?.let(Crypto::sha256Hex)
        if (keepHash != null) {
            c.prepareStatement("DELETE FROM sessions WHERE user_id = ? AND token_hash != ?").use { ps ->
                ps.setString(1, userId)
                ps.setString(2, keepHash)
                ps.executeUpdate()
            }
        } else {
            c.prepareStatement("DELETE FROM sessions WHERE user_id = ?").use { ps ->
                ps.setString(1, userId)
                ps.executeUpdate()
            }
        }
    }

    private fun createMfaChallenge(userId: String, kind: String, pendingSecret: String? = null): String {
        val token = Crypto.newToken()
        val now = System.currentTimeMillis()
        val expiresAt = now + MFA_CHALLENGE_TTL_MS
        db.withConnection { c ->
            c.prepareStatement(
                "INSERT INTO mfa_challenges(token_hash, user_id, kind, pending_secret, expires_at, created_at) VALUES(?,?,?,?,?,?)",
            ).use { ps ->
                ps.setString(1, Crypto.sha256Hex(token))
                ps.setString(2, userId)
                ps.setString(3, kind)
                ps.setString(4, pendingSecret)
                ps.setLong(5, expiresAt)
                ps.setLong(6, now)
                ps.executeUpdate()
            }
        }
        return token
    }

    private fun createSession(userId: String): String {
        val token = Crypto.newToken()
        val now = System.currentTimeMillis()
        val expiresAt = now + sessionTtlDays * 86_400_000L
        db.withConnection { c ->
            c.prepareStatement(
                "INSERT INTO sessions(token_hash, user_id, expires_at, created_at) VALUES(?,?,?,?)",
            ).use { ps ->
                ps.setString(1, Crypto.sha256Hex(token))
                ps.setString(2, userId)
                ps.setLong(3, expiresAt)
                ps.setLong(4, now)
                ps.executeUpdate()
            }
        }
        return token
    }

    fun enforceRateLimit(key: String, maxAttempts: Int = 20, windowMs: Long = 60_000L) {
        val now = System.currentTimeMillis()
        maybeEvictStale(loginAttempts, now, windowMs)
        val list = loginAttempts.computeIfAbsent(key) { mutableListOf() }
        synchronized(list) {
            list.removeAll { now - it > windowMs }
            if (list.size >= maxAttempts) {
                throw AuthException(429, "Too many attempts. Please wait a minute.")
            }
            list.add(now)
        }
    }

    private fun enforceAccountBackoff(userId: String) {
        val now = System.currentTimeMillis()
        maybeEvictStale(accountFailures, now, ACCOUNT_FAILURE_WINDOW_MS)
        val list = accountFailures[userId] ?: return
        val (count, lastAt) = synchronized(list) {
            list.removeAll { now - it > ACCOUNT_FAILURE_WINDOW_MS }
            list.size to (list.lastOrNull() ?: 0L)
        }
        if (count >= 5) {
            val backoffMs = minOf(60_000L, 1_000L shl minOf(count - 5, 6))
            if (now - lastAt < backoffMs) {
                throw AuthException(429, "Too many failed sign-in attempts for this account. Please wait a moment and try again.")
            }
        }
    }

    private fun recordAccountFailure(userId: String) {
        val now = System.currentTimeMillis()
        val list = accountFailures.computeIfAbsent(userId) { mutableListOf() }
        synchronized(list) {
            list.removeAll { now - it > ACCOUNT_FAILURE_WINDOW_MS }
            list.add(now)
        }
    }

    private fun enforceTotpRateLimit(userId: String) {
        val now = System.currentTimeMillis()
        maybeEvictStale(totpFailures, now, TOTP_FAILURE_WINDOW_MS)
        val list = totpFailures[userId] ?: return
        val count = synchronized(list) {
            list.removeAll { now - it > TOTP_FAILURE_WINDOW_MS }
            list.size
        }
        if (count >= MAX_TOTP_FAILURES_PER_ACCOUNT) {
            throw AuthException(429, "Too many failed authenticator codes. Please wait a few minutes and try again.")
        }
    }

    private fun recordTotpFailure(userId: String) {
        val now = System.currentTimeMillis()
        val list = totpFailures.computeIfAbsent(userId) { mutableListOf() }
        synchronized(list) {
            list.removeAll { now - it > TOTP_FAILURE_WINDOW_MS }
            list.add(now)
        }
    }

    private fun maybeEvictStale(map: ConcurrentHashMap<String, MutableList<Long>>, now: Long, windowMs: Long) {
        if (rateCheckCount.incrementAndGet() % 200 != 0 && map.size < 1_000) return
        map.entries.removeIf { (_, list) ->
            synchronized(list) {
                list.removeAll { now - it > windowMs }
                list.isEmpty()
            }
        }
    }

    private fun incrementMfaChallengeAttempts(tokenHash: String): Int = db.transaction { c ->
        c.prepareStatement("UPDATE mfa_challenges SET attempts = attempts + 1 WHERE token_hash = ?").use { ps ->
            ps.setString(1, tokenHash)
            ps.executeUpdate()
        }
        c.prepareStatement("SELECT attempts FROM mfa_challenges WHERE token_hash = ?").use { ps ->
            ps.setString(1, tokenHash)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getInt(1) else MAX_CHALLENGE_ATTEMPTS }
        }
    }

    private fun deleteMfaChallenge(tokenHash: String) = db.withConnection { c ->
        c.prepareStatement("DELETE FROM mfa_challenges WHERE token_hash = ?").use { ps ->
            ps.setString(1, tokenHash)
            ps.executeUpdate()
        }
    }

    private fun validateUsername(raw: String): String {
        val clean = raw.trim()
        if (clean.length !in 3..32 || !clean.all { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }) {
            throw AuthException(400, "Username must be 3–32 characters (letters, numbers, ., _, -).")
        }
        return clean
    }

    private fun validatePassword(password: String) {
        if (password.length < 8) {
            throw AuthException(400, "Password must be at least 8 characters.")
        }
        if (password.length > 256) {
            throw AuthException(400, "Password is too long.")
        }
    }

    private data class UserRecord(
        val user: AuthUser,
        val passwordHash: String,
        val totpSecret: String? = null,
        val totpPendingSecret: String? = null,
        val totpLastStep: Long? = null,
    )

    private data class ChallengeRow(
        val userId: String,
        val kind: String,
        val username: String,
        val displayName: String,
        val role: UserRole,
        val disabled: Boolean,
        val attempts: Int,
        val totpSecret: String?,
        val totpPendingSecret: String?,
        val totpLastStep: Long?,
    )

    companion object {
        private const val CHALLENGE_VERIFY = "VERIFY"
        private const val CHALLENGE_ENROLL = "ENROLL"
        private const val MFA_CHALLENGE_TTL_MS = 5 * 60_000L
        private const val MAX_CHALLENGE_ATTEMPTS = 5
        private const val ACCOUNT_FAILURE_WINDOW_MS = 10 * 60_000L
        private const val TOTP_FAILURE_WINDOW_MS = 10 * 60_000L
        private const val MAX_TOTP_FAILURES_PER_ACCOUNT = 10
        private const val MCP_TOKEN_TTL_DAYS = 90L
        private const val TOTP_ISSUER = "ProLibertateGames"
    }
}
