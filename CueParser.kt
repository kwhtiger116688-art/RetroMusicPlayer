package tw.retroplayer

/** Minimal CUE sheet parser for FILE / TRACK / TITLE / PERFORMER / INDEX 01. */
data class CueTrack(
    val fileName: String,
    val title: String,
    val performer: String,
    val startFrame: Long
) {
    val startMs: Long get() = startFrame * 1000L / 75L
}

object CueParser {
    fun parse(text: String): List<CueTrack> {
        var currentFile = ""
        var albumPerformer = ""
        var trackTitle = ""
        var trackPerformer = ""
        var startFrame: Long? = null
        val result = mutableListOf<CueTrack>()

        fun flush() {
            val frame = startFrame
            if (currentFile.isNotBlank() && frame != null) {
                result += CueTrack(
                    fileName = currentFile,
                    title = trackTitle.ifBlank { "未命名曲目" },
                    performer = trackPerformer.ifBlank { albumPerformer.ifBlank { "未知演唱者" } },
                    startFrame = frame
                )
            }
            trackTitle = ""
            trackPerformer = ""
            startFrame = null
        }

        val quoted = Regex("^\\s*(\\w+)\\s+(?:\\\"([^\\\"]*)\\\"|(.*?))\\s*$")
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("FILE ", true) -> {
                    flush()
                    val match = Regex("^FILE\\s+\\\"([^\\\"]+)\\\"", RegexOption.IGNORE_CASE).find(trimmed)
                    currentFile = match?.groupValues?.get(1) ?: trimmed.substringAfter(' ').substringBeforeLast(' ')
                }
                trimmed.startsWith("TRACK ", true) -> flush()
                trimmed.startsWith("TITLE ", true) -> {
                    val value = quoted.find(trimmed)?.let { it.groupValues[2].ifBlank { it.groupValues[3] } }
                        ?: trimmed.substringAfter(' ').trim('"')
                    if (startFrame == null && trackTitle.isBlank()) {
                        if (result.isEmpty()) trackTitle = value else trackTitle = value
                    } else trackTitle = value
                }
                trimmed.startsWith("PERFORMER ", true) -> {
                    val value = trimmed.substringAfter(' ').trim().trim('"')
                    if (startFrame == null && trackTitle.isBlank()) albumPerformer = value else trackPerformer = value
                }
                trimmed.startsWith("INDEX 01 ", true) -> {
                    val stamp = trimmed.substringAfter("INDEX 01 ", "").trim()
                    val parts = stamp.split(':')
                    if (parts.size == 3) {
                        val minutes = parts[0].toLongOrNull() ?: 0L
                        val seconds = parts[1].toLongOrNull() ?: 0L
                        val frames = parts[2].toLongOrNull() ?: 0L
                        startFrame = (minutes * 60L + seconds) * 75L + frames
                    }
                }
            }
        }
        flush()
        return result
    }
}
