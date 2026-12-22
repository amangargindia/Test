package app.rusreader.data

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** "Russian" in the menu over selected text, in any app: a word opens its page, a longer text can be read. */
class LookUpActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Rus.get(this).take(intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty())
        if (page == null) Toast.makeText(this, "There is no Russian in this text", Toast.LENGTH_SHORT).show()
        else Rus.opener(this, page)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
        finish()
    }
}
