package org.prolibertate.games.ui.audio

private fun jsPlayAudio(src: String, volume: Double) {
    js(
        """
        try {
            var a = new Audio(src);
            a.volume = volume;
            a.play();
        } catch (e) {}
        """,
    )
}

/** Browser HTML5 Audio player loading SFX WAVs served from `/audio/<fileName>`. */
class WebSoundPlayer(private val basePath: String = "/audio") : SoundPlayer {
    override var enabled: Boolean = true

    override fun play(cue: SoundCue) {
        if (!enabled) return
        jsPlayAudio("$basePath/${cue.fileName}", cue.volume.toDouble().coerceIn(0.0, 1.0))
    }
}
