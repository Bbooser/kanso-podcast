package com.kanso.podcast.playback

/** A queued item resumes its own progress; an item that became current keeps live progress. */
internal fun queueResumePosition(currentId: String?, targetId: String, livePosition: Long, savedPosition: Long, listened: Boolean): Long =
    when {
        currentId == targetId -> livePosition.coerceAtLeast(0)
        listened -> 0L
        else -> savedPosition.coerceAtLeast(0)
    }
