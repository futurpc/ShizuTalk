package app.shizutalk.ui

enum class SummaryAction { NONE, FIRST, FIRST_LOCAL, AGAIN, UPDATE }

fun summaryAction(
    hasSummary: Boolean,
    hasTranscript: Boolean,
    outdated: Boolean,
    nanoUnavailable: Boolean,
    localModel: Boolean,
): SummaryAction = when {
    !hasTranscript -> SummaryAction.NONE
    nanoUnavailable && !localModel -> SummaryAction.NONE
    hasSummary && outdated -> SummaryAction.UPDATE
    hasSummary -> SummaryAction.AGAIN
    nanoUnavailable -> SummaryAction.FIRST_LOCAL
    else -> SummaryAction.FIRST
}
