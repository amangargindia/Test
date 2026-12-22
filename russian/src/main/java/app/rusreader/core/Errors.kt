package app.rusreader.core

/** Something that went wrong, with the code Rus Reader uses for it everywhere, what happened and what to do. */
class RrError(val code: String, val detail: String = "", var step: String = "") : Exception(code) {
    val title get() = book[code]?.first ?: "Something went wrong."
    val advice get() = book[code]?.second ?: "Try again. If it keeps happening, share the log from Settings."
    override val message get() = "$title $advice"
    val line get() = code + (if (step.isEmpty()) "" else " [$step]") + " $title" + (if (detail.isEmpty()) "" else " | ${detail.take(300)}")

    companion object {
        val book: Map<String, Pair<String, String>> = mapOf(
            "RR-PIN-01" to ("Wrong PIN." to "Type the PIN you use on the Rus Reader website."),
            "RR-PIN-02" to ("The key vault has no sync key." to "Open the website and check that it still syncs."),
            "RR-PIN-03" to ("The key vault could not be downloaded." to "Check the connection and try again."),
            "RR-KEY-00" to ("Rus Reader is locked on this phone." to "Unlock it with your PIN."),
            "RR-NET-01" to ("No connection." to "Everything already on the phone still works. Your changes are sent when you are online."),
            "RR-NET-02" to ("The connection timed out." to "The network may be weak. Try again in a moment."),
            "RR-SYNC-401" to ("The cloud refused the sync key." to "Unlock again with your PIN in Settings. If it keeps happening, the GitHub token has expired: renew it on the website."),
            "RR-SYNC-409" to ("Another device kept saving at the same moment." to "Sync again."),
            "RR-SYNC-5XX" to ("The cloud had a problem." to "Try again in a few minutes."),
            "RR-SYNC-HTTP" to ("The cloud gave an unexpected answer." to "Try again. If it keeps happening, share the log from Settings."),
            "RR-SYNC-BAD" to ("The cloud's answer could not be read." to "Try again. If it keeps happening, share the log from Settings."),
            "RR-GH-401" to ("GitHub refused the token." to "It has expired or was revoked: renew it, or add a GITHUB_DISPATCH_TOKEN secret to the Supabase function."),
            "RR-GH-403" to ("GitHub does not let this token start the story job." to "Add a GITHUB_DISPATCH_TOKEN secret to the Supabase function. Until then the schedule makes stories."),
            "RR-GH-404" to ("GitHub could not find the story job." to "The workflow daily_kindle.yml may have been renamed, or Actions turned off."),
            "RR-GH-422" to ("GitHub did not accept the request." to "The story job's inputs may have changed. Share the log from Settings."),
            "RR-GH-ERR" to ("GitHub did not start the story job." to "Try again later. The schedule makes stories anyway."),
            "RR-GH-JOB" to ("The story job on GitHub failed." to "Rus Reader tries again within 20 minutes."),
            "RR-GH-PIN" to ("The story job could not unlock your keys." to "On GitHub, add the repository secret VAULT_PIN with your PIN (Settings, Secrets and variables, Actions)."),
            "RR-GH-SLOW" to ("The story job is taking much longer than usual." to "It may still finish. The next sync brings the story."),
            "RR-SAVE-01" to ("Your changes could not be saved on the phone." to "The phone may be full. Free some space; until then changes last only while Focus is open."),
            "RR-LOAD-01" to ("A saved Rus Reader file could not be read." to "It was set aside. Sync to get your words and stories back."),
        )
        fun http(code: Int, detail: String = ""): RrError = when {
            code == 401 || code == 403 -> RrError("RR-SYNC-401", detail)
            code == 409 -> RrError("RR-SYNC-409", detail)
            code >= 500 -> RrError("RR-SYNC-5XX", "HTTP $code $detail")
            else -> RrError("RR-SYNC-HTTP", "HTTP $code $detail")
        }
        fun github(status: Int, detail: String): RrError = RrError(if ("RR-GH-$status" in book) "RR-GH-$status" else "RR-GH-ERR", "HTTP $status $detail")
        fun of(t: Throwable): RrError = when (t) {
            is RrError -> t
            is java.net.SocketTimeoutException -> RrError("RR-NET-02", t.message.orEmpty())
            is java.io.IOException -> RrError("RR-NET-01", t.toString())
            else -> RrError("RR-SYNC-BAD", t.toString())
        }.also { if (it !== t) it.initCause(t) }
    }
}
