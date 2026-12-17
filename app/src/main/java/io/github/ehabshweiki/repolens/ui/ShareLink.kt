package io.github.ehabshweiki.repolens.ui

import android.content.Context
import android.content.Intent

/** يفتح لوحة المشاركة في أندرويد برابط [url]، وعنوانه [subject] لما يقبل عنواناً كالبريد (P4.46). */
fun shareLink(context: Context, url: String, subject: String? = null) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
    if (subject != null) send.putExtra(Intent.EXTRA_SUBJECT, subject)
    context.startActivity(Intent.createChooser(send, null))
}
