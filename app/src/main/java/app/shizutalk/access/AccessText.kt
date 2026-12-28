package app.shizutalk.access

import app.shizutalk.R

object AccessText {
    fun note(way: AccessWay, status: AccessStatus): Int = when {
        status == AccessStatus.NOT_PAIRED -> R.string.built_in_note_not_paired
        way == AccessWay.BUILT_IN -> R.string.built_in_note_not_running
        status == AccessStatus.NOT_INSTALLED -> R.string.shizuku_note_not_installed
        status == AccessStatus.TOO_OLD -> R.string.shizuku_note_too_old
        status == AccessStatus.NO_PERMISSION -> R.string.shizuku_note_no_permission
        else -> R.string.shizuku_note_not_running
    }

    fun problem(way: AccessWay, status: AccessStatus?): Int = when {
        status != null && status != AccessStatus.READY -> note(way, status)
        way == AccessWay.BUILT_IN -> R.string.capture_error_built_in
        else -> R.string.capture_error_shizuku
    }

    fun noAudio(way: AccessWay): Int = if (way == AccessWay.BUILT_IN) R.string.capture_error_no_audio_built_in else R.string.capture_error_no_audio

    fun denied(way: AccessWay): Int = if (way == AccessWay.BUILT_IN) R.string.check_denied_built_in else R.string.check_denied_detail

    fun status(way: AccessWay, status: AccessStatus): Int = when {
        status == AccessStatus.NOT_PAIRED -> R.string.built_in_state_not_paired
        way == AccessWay.BUILT_IN && status == AccessStatus.READY -> R.string.built_in_state_running
        way == AccessWay.BUILT_IN -> R.string.built_in_state_stopped
        status == AccessStatus.READY -> R.string.shizuku_ready
        status == AccessStatus.NO_PERMISSION -> R.string.shizuku_no_permission
        status == AccessStatus.NOT_RUNNING -> R.string.shizuku_not_running
        status == AccessStatus.NOT_INSTALLED -> R.string.shizuku_not_installed
        else -> R.string.shizuku_too_old
    }

    fun summary(way: AccessWay, status: AccessStatus): Int = when {
        status == AccessStatus.NOT_PAIRED -> R.string.setup_summary_built_in_unpaired
        way == AccessWay.BUILT_IN && status == AccessStatus.READY -> R.string.setup_summary_built_in_running
        way == AccessWay.BUILT_IN -> R.string.setup_summary_built_in_stopped
        status == AccessStatus.READY -> R.string.setup_summary_running
        status == AccessStatus.NO_PERMISSION -> R.string.setup_summary_no_permission
        status == AccessStatus.NOT_RUNNING -> R.string.setup_summary_not_running
        status == AccessStatus.NOT_INSTALLED -> R.string.setup_summary_not_installed
        else -> R.string.setup_summary_too_old
    }
}
