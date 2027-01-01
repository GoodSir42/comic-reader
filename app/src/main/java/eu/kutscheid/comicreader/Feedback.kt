package eu.kutscheid.comicreader

import java.net.URLEncoder

/** Where users can report problems and take part. */
object Feedback {
    const val REPOSITORY = "https://github.com/GoodSir42/comic-reader"

    /** Opens the form with the details that are known already; nothing is sent before the user does. */
    fun problemUrl(version: String, device: String) =
        form("bug_report.yml", "version" to version, "device" to device)

    fun ideaUrl() = form("feature_request.yml")

    /** The fields are named by their ids in .github/ISSUE_TEMPLATE. */
    private fun form(template: String, vararg fields: Pair<String, String>) =
        (listOf("template" to template) + fields).joinToString("&", "$REPOSITORY/issues/new?") {
            "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}"
        }
}
