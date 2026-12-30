package org.prolibertate.games.net.online

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO

actual fun createPlatformHttpClient(): HttpClient = HttpClient(CIO)

actual fun platformOriginUrl(): String = ""
