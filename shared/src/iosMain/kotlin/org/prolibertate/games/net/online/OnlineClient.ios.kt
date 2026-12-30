package org.prolibertate.games.net.online

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin

actual fun createPlatformHttpClient(): HttpClient = HttpClient(Darwin)

actual fun platformOriginUrl(): String = ""
