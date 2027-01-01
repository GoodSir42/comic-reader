package eu.kutscheid.comicreader.ui

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.pm.PackageInfoCompat
import eu.kutscheid.comicreader.Feedback
import eu.kutscheid.comicreader.R
import eu.kutscheid.comicreader.ui.theme.ComicReaderTheme

/** Links to the project on GitHub, for problems, ideas and contributions. */
internal fun LazyListScope.feedbackItems() {
    item { Header(stringResource(R.string.feedback)) }
    item {
        val context = LocalContext.current
        LinkRow(
            stringResource(R.string.report_problem),
            stringResource(R.string.report_problem_hint)
        ) {
            Feedback.problemUrl(
                version = appVersion(context),
                device = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
            )
        }
    }
    item {
        LinkRow(
            stringResource(R.string.suggest_feature),
            stringResource(R.string.suggest_feature_hint)
        ) {
            Feedback.ideaUrl()
        }
    }
    item {
        LinkRow(stringResource(R.string.contribute), stringResource(R.string.contribute_hint)) {
            Feedback.REPOSITORY
        }
    }
}

@Composable
private fun LinkRow(title: String, hint: String, url: () -> String) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    ListItem(
        modifier = Modifier.clickable {
            try {
                uriHandler.openUri(url())
            } catch (_: IllegalArgumentException) {
                // No browser installed.
                Toast.makeText(context, R.string.error_link, Toast.LENGTH_LONG).show()
            }
        },
        supportingContent = { Text(hint) },
        content = { Text(title) },
    )
}

private fun appVersion(context: Context): String {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return "${info.versionName} (${PackageInfoCompat.getLongVersionCode(info)})"
}

@Preview
@Composable
private fun LinkRowPreview() = ComicReaderTheme {
    LinkRow(stringResource(R.string.contribute), stringResource(R.string.contribute_hint)) { "" }
}
