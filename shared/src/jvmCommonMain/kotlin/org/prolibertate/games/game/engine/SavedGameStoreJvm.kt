package org.prolibertate.games.game.engine

import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File

/** A [SavedGameStore] in [directory] on the local disk, for Android, the desktop and tests. */
fun SavedGameStore(directory: File): SavedGameStore =
    SavedGameStore(directory.toOkioPath(), FileSystem.SYSTEM)
