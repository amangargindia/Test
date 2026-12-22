package app.focusproject.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Two builds were called 1.30.0, and both used database version 17 with different columns. Version 18 is where they meet:
 * it takes a database from either one. Coming from this app's own version 17 nothing changes. Coming from the other,
 * its "waste" mark becomes "wastage", its time trackers, subscriptions and photos are put where this app looks for them,
 * and its trash_box table stays as it is, unread. Nothing of the user's is erased; the search index is made again.
 */
val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if ("waste" !in db.columns("money_tx")) return

        // SQLite on older phones cannot drop or rename a column, so the table is copied.
        db.execSQL("CREATE TABLE IF NOT EXISTS `money_tx_18` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `walletId` TEXT NOT NULL, `toWalletId` TEXT, `categoryId` TEXT, `amount` REAL NOT NULL, `day` INTEGER NOT NULL, `note` TEXT NOT NULL, `person` TEXT NOT NULL, `eventTag` TEXT NOT NULL, `billId` TEXT, `debtId` TEXT, `excluded` INTEGER NOT NULL DEFAULT 0, `avoidable` INTEGER NOT NULL DEFAULT 0, `wastage` INTEGER NOT NULL DEFAULT 0, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))")
        val same = "id, kind, walletId, toWalletId, categoryId, amount, day, note, person, eventTag, billId, debtId, excluded, avoidable"
        db.execSQL("INSERT INTO money_tx_18 ($same, wastage, createdAt, updatedAt, deletedAt) SELECT $same, waste, createdAt, updatedAt, deletedAt FROM money_tx")
        db.execSQL("DROP TABLE money_tx"); db.execSQL("ALTER TABLE money_tx_18 RENAME TO money_tx")
        listOf("day", "walletId", "categoryId").forEach { db.execSQL("CREATE INDEX IF NOT EXISTS `index_money_tx_$it` ON `money_tx` (`$it`)") }

        // Only an index, made from the data again on the next search.
        db.execSQL("DROP TABLE IF EXISTS life_chunks")
        db.execSQL("CREATE TABLE IF NOT EXISTS `life_chunks` (`id` TEXT NOT NULL, `source` TEXT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `text` TEXT NOT NULL, `day` INTEGER, `ref` TEXT, `stamp` TEXT NOT NULL, `vector` BLOB, `model` TEXT NOT NULL, PRIMARY KEY(`id`))")
        listOf("source", "day").forEach { db.execSQL("CREATE INDEX IF NOT EXISTS `index_life_chunks_$it` ON `life_chunks` (`$it`)") }

        // A timer that is running is a row of its own here, and a tracker of time is a DURATION.
        db.execSQL("UPDATE life_items SET kind = 'timing', flag = 0, amount = 0 WHERE kind = 'track' AND flag = 1 AND ref IN (SELECT id FROM life_items WHERE kind = 'tracker' AND tag = 'TIME')")
        db.execSQL("UPDATE life_items SET tag = 'DURATION' WHERE kind = 'tracker' AND tag = 'TIME'")
        // There: flag = cancelled, at = when the trial ends. Here: the state is in amount2, flag = log the payment by itself.
        db.execSQL("UPDATE life_items SET amount2 = CASE WHEN flag = 1 THEN ${Sub.CANCELLED} WHEN at IS NOT NULL AND at > ${System.currentTimeMillis()} THEN ${Sub.TRIAL} ELSE ${Sub.ACTIVE} END, flag = 0, at = NULL WHERE kind = 'subscription'")
        photos(db)
    }

    /** Photos had rows of their own; here they are part of a day's entry. The rows stay too. */
    private fun photos(db: SupportSQLiteDatabase) {
        class Photo(val url: String, val caption: String, val day: Long, val ref: String?, val at: Long)
        val all = db.query("SELECT url, title, day, ref, createdAt FROM life_items WHERE kind = 'photo' AND deletedAt IS NULL AND day IS NOT NULL AND url != '' ORDER BY createdAt").use { c ->
            buildList { while (c.moveToNext()) add(Photo(c.getString(0), c.getString(1), c.getLong(2), if (c.isNull(3)) null else c.getString(3), c.getLong(4))) }
        }
        all.forEach { p ->
            val line = "![${p.caption.replace(Regex("[\\[\\]\\n]"), " ").trim()}](${p.url})"
            val entry = db.query("SELECT id, body FROM life_items WHERE kind = 'journal' AND deletedAt IS NULL AND (id = ? OR day = ?) ORDER BY id = ? DESC, createdAt LIMIT 1", arrayOf<Any?>(p.ref ?: "", p.day, p.ref ?: ""))
                .use { c -> if (c.moveToFirst()) c.getString(0) to c.getString(1) else null }
            when {
                entry == null -> db.execSQL("INSERT INTO life_items (id,kind,title,body,url,tag,amount,amount2,day,flag,extra,createdAt,updatedAt) VALUES (?,'journal','',?,'','',0,0,?,0,'',?,?)", arrayOf<Any?>(newId(), line, p.day, p.at, p.at))
                p.url !in entry.second -> db.execSQL("UPDATE life_items SET body = ? WHERE id = ?", arrayOf<Any?>((entry.second.trimEnd() + "\n\n" + line).trim(), entry.first))
            }
        }
    }

    private fun SupportSQLiteDatabase.columns(table: String): Set<String> =
        query("PRAGMA table_info(`$table`)").use { c -> val n = c.getColumnIndexOrThrow("name"); buildSet { while (c.moveToNext()) add(c.getString(n)) } }
}
