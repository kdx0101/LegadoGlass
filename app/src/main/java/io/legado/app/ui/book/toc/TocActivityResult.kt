package io.legado.app.ui.book.toc

import android.app.Activity.RESULT_OK
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract

class TocActivityResult(private val destination: Destination = Destination.CURRENT) : ActivityResultContract<String, Triple<Int, Int, Boolean>?>() {

    enum class Destination { CURRENT, BOOKMARKS, LATEST, MANAGE }

    override fun createIntent(context: Context, input: String): Intent {
        return Intent(context, TocActivity::class.java)
            .putExtra("bookUrl", input)
            .putExtra("tocDestination", destination.name)
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Triple<Int, Int, Boolean>? {
        if (resultCode == RESULT_OK) {
            intent?.let {
                return Triple(
                    it.getIntExtra("index", 0),
                    it.getIntExtra("chapterPos", 0),
                    it.getBooleanExtra("chapterChanged", false)
                )
            }
        }
        return null
    }
}
