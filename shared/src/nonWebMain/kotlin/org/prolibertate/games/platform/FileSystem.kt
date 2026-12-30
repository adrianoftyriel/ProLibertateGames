package org.prolibertate.games.platform

import okio.FileSystem

/** The device's own disk; okio keeps `FileSystem.SYSTEM` out of common code. */
expect val SystemFileSystem: FileSystem
