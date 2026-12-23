package app.focusproject.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** At most the first [most] bytes: a picked file can be any size, and reading it whole can take more memory than there is. */
fun InputStream.upTo(most: Int): ByteArray {
    val out = ByteArrayOutputStream(); val part = ByteArray(64 * 1024)
    while (out.size() < most) { val n = read(part, 0, minOf(part.size, most - out.size())); if (n < 0) break; out.write(part, 0, n) }
    return out.toByteArray()
}
