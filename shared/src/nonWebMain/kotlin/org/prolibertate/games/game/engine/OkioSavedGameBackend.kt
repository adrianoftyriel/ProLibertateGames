package org.prolibertate.games.game.engine

import okio.FileSystem
import okio.IOException
import okio.Path
import org.prolibertate.games.platform.SystemFileSystem

/**
 * Disk-backed [SavedGameBackend] using Okio, writing atomically via a temp file.
 * Shared by Android, desktop, and iOS.
 */
class OkioSavedGameBackend(
    private val directory: Path,
    private val fileSystem: FileSystem = SystemFileSystem,
) : SavedGameBackend {

    private fun fileFor(gameId: String): Path = directory / "$gameId.json"

    private fun isFile(path: Path): Boolean = fileSystem.metadataOrNull(path)?.isRegularFile == true

    override fun save(gameId: String, json: String) {
        fileSystem.createDirectories(directory)
        val target = fileFor(gameId)
        val temp = directory / "$gameId.json.tmp"
        fileSystem.write(temp) { writeUtf8(json) }
        try {
            fileSystem.atomicMove(temp, target)
        } catch (_: IOException) {
            fileSystem.delete(target, mustExist = false)
            try {
                fileSystem.atomicMove(temp, target)
            } catch (e: IOException) {
                throw IllegalStateException("Could not write the saved game", e)
            }
        }
    }

    override fun load(gameId: String): String? {
        val file = fileFor(gameId)
        if (!isFile(file)) return null
        return runCatching { fileSystem.read(file) { readUtf8() } }.getOrNull()
    }

    override fun clear(gameId: String) {
        fileSystem.delete(fileFor(gameId), mustExist = false)
    }

    override fun listIds(): List<String> =
        fileSystem.listOrNull(directory)
            ?.filter { it.name.endsWith(".json") && isFile(it) }
            ?.map { it.name.removeSuffix(".json") }
            .orEmpty()
}

fun SavedGameStore(directory: Path, fileSystem: FileSystem = SystemFileSystem): SavedGameStore =
    SavedGameStore(OkioSavedGameBackend(directory, fileSystem))
