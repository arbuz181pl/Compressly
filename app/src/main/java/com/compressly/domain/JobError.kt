package com.compressly.domain

/** The reasons a video could not be saved that a person can do something about. */
enum class JobError {
    SPACE, MISSING, DAMAGED, PERMISSION, CODEC, DECODER, TOO_LONG, OTHER;

    companion object {
        /** Finds the reason in what FFmpeg or Android said. */
        fun from(raw: String?): JobError {
            val text = raw.orEmpty().lowercase()
            fun has(vararg parts: String) = parts.any { it in text }
            return when {
                has("no space left", "enospc", "not enough space", "disk full") -> SPACE
                has("enoent", "no such file", "no item at", "cannot read source", "source video is empty", "no content provider") -> MISSING
                has("permission den", "eacces") -> PERMISSION
                has("invalid data found", "moov atom not found") -> DAMAGED
                has("unknown encoder", "encoder not found") -> CODEC
                "decoder" in text && "not found" in text -> DECODER
                else -> OTHER
            }
        }

        /** Room for the working copy of the source plus the new file twice: once made, once published. */
        fun bytesNeeded(sourceBytes: Long, resultBytes: Long): Long =
            sourceBytes.coerceAtLeast(0L) + 2 * resultBytes.coerceAtLeast(0L) + SPARE_BYTES

        private const val SPARE_BYTES = 30L * 1024 * 1024
    }
}
