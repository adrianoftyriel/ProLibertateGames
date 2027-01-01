package org.prolibertate.games.net.online

import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlinx.browser.window

actual fun createPlatformHttpClient(): HttpClient = HttpClient(Js)

actual fun platformOriginUrl(): String = window.location.origin
