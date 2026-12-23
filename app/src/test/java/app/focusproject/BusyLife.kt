package app.focusproject

import app.focusproject.data.*
import app.focusproject.life.LifeLogic
import kotlin.random.Random

/** Three years of a busy life, made up: what the speed tests and the walk on the emulator (tools/emulator.sh) work with. */
object BusyLife {
    suspend fun fill(app: FocusApp) {
        val r = Random(7); val today = LifeLogic.today(); val day0 = today - 1095; val dao = app.repo.dao; val life = app.db.life()
        // The study side: 4 projects, 24 habits, 2,000 tasks, 3,000 sessions, 900 notes of about 3 kB, 40,000 card answers.
        val projects = (0 until 4).map { Project(id = "p$it", name = "Project $it", status = if (it == 0) "ACTIVE" else "INACTIVE") }
        val phases = projects.map { Phase(id = "h${it.id}", projectId = it.id, name = "Phase", sortOrder = 0) }
        val habits = (0 until 24).map { Habit(id = "b$it", projectId = "p${it % 4}", phaseId = "hp${it % 4}", name = "Habit $it", color = 0xFF3F6BD8, sortOrder = it) }
        val tasks = (0 until 2000).map { val h = habits[it % 24]; val at = LifeLogic.startOf(day0 + it % 1090) + 40_000_000L; TaskItem(id = "t$it", projectId = h.projectId, phaseId = h.phaseId, habitId = h.id, title = "Task number $it", status = if (it % 5 == 0) TaskStatus.TODO else TaskStatus.DONE, completedAt = if (it % 5 == 0) null else at, createdAt = at - 86_400_000L) }
        dao.insertProjects(projects); dao.insertPhases(phases); dao.insertHabits(habits); dao.insertTasks(tasks)
        val sessions = (0 until 3000).map { val t = tasks[r.nextInt(2000)]; val at = LifeLogic.startOf(day0 + it * 1095L / 3000) + (7 + it % 3 * 4) * 3_600_000L; Session(id = "s$it", taskId = t.id, habitId = t.habitId, phaseId = t.phaseId, projectId = t.projectId, mode = "POMODORO", state = "ENDED", startedAt = at, endedAt = at + 6_000_000L, focusMs = 5_400_000L, reviewed = true, goal = "", zoneId = "UTC", lastHeartbeat = at) }
        dao.insertSessions(sessions)
        dao.insertSegments(sessions.flatMap { s -> (0 until 4).flatMap { k -> val a = s.startedAt + k * 1_500_000L; listOf(Segment(id = "${s.id}f$k", sessionId = s.id, type = SegmentType.FOCUS, startedAt = a, endedAt = a + 1_350_000L), Segment(id = "${s.id}b$k", sessionId = s.id, type = SegmentType.BREAK, startedAt = a + 1_350_000L, endedAt = a + 1_500_000L)) } })
        val words = "river study morning walk with the long chapter about light and water, then a call and a plan for the week. ".repeat(28)
        dao.insertNotes((0 until 900).map { val h = habits[it % 24]; val at = LifeLogic.startOf(day0 + it) + 50_000_000L; Note(id = "n$it", projectId = h.projectId, habitId = h.id, title = "Note $it", body = "$it $words", createdAt = at, updatedAt = at) })
        dao.insertDecks(listOf(Deck(id = "d", projectId = "p0", name = "Deck"))); dao.insertCards((0 until 1500).map { Card(id = "c$it", deckId = "d", front = "Front $it", back = "Back $it") })
        (0 until 40_000).chunked(4000).forEach { c -> dao.insertCardReviews(c.map { CardReview(id = "r$it", cardId = "c${it % 1500}", at = LifeLogic.startOf(day0 + it * 1095L / 40_000) + 60_000_000L + it, grade = 1 + it % 4, intervalBefore = 1.0, intervalAfter = 3.0) }) }
        // Life: 900 journal days, 2,500 photos, 6,000 payments, 9,000 tracker logs, 1,500 tasks and events, and the small shelves.
        val cats = (0 until 40).map { LifeItem(id = "k$it", kind = LifeKind.CATEGORY, title = "Category $it", tag = if (it < 34) Tx.EXPENSE else Tx.INCOME, ref = if (it in 12..33) "k${it % 12}" else null) }
        val wallets = (0 until 5).map { LifeItem(id = "w$it", kind = LifeKind.WALLET, title = "Wallet $it", amount = 1000.0, extra = "INR") }
        val trackers = (0 until 8).map { LifeItem(id = "tr$it", kind = LifeKind.TRACKER, title = "Tracker $it", tag = LifeLogic.trackerTypes[it % 6], amount = 5.0) }
        val people = (0 until 60).map { LifeItem(id = "pp$it", kind = LifeKind.PERSON, title = "Person $it", amount = if (it % 4 == 0) 14.0 else 0.0, extra = "%02d-%02d".format(1 + it % 12, 1 + it % 28)) }
        fun at(d: Long, h: Int) = LifeLogic.startOf(d) + h * 3_600_000L
        val items = cats + wallets + trackers + people +
            (0 until 900).map { val d = day0 + it * 1095L / 900; LifeItem(id = "j$it", kind = LifeKind.JOURNAL, day = d, body = "## Morning\n$words\n#tag${it % 30} met @Person ${it % 60}", amount = (1 + it % 5).toDouble(), createdAt = at(d, 21)) } +
            (0 until 2500).map { val d = day0 + it % 1090; LifeItem(id = "ph$it", kind = LifeKind.PHOTO, day = d, title = if (it % 5 == 0) "With @Person ${it % 60}" else "", url = "attachments/x$it.jpg", createdAt = at(d, 12)) } +
            (0 until 9000).map { val d = day0 + it % 1090; val t = trackers[it % 8]; LifeItem(id = "l$it", kind = LifeKind.TRACK, ref = t.id, title = t.title, day = d, amount = (it % 9).toDouble(), at = if (t.tag == "TIME") at(d, 9) else null, createdAt = at(d, 10)) } +
            (0 until 1500).map { val d = day0 + it % 1100; LifeItem(id = "e$it", kind = if (it % 2 == 0) LifeKind.EVENT else LifeKind.TASK, title = "Plan $it", day = d, at = if (it % 3 == 0) at(d, 11) else null, tag = if (it % 2 == 0) "${it % 7}" else "NONE", extra = if (it % 40 == 0) "{\"rule\":\"WEEKLY\"}" else "", createdAt = at(d, 8)) } +
            (0 until 600).map { LifeItem(id = "q$it", kind = if (it % 3 == 0) LifeKind.BOOK else if (it % 3 == 1) LifeKind.QUOTE else LifeKind.FIND, title = "Kept $it", body = "Some words that were worth keeping, number $it", createdAt = at(day0 + it, 15)) }
        // 12 notebooks and 700 notes of about 3 kB.
        life.insertItems((0 until 12).map { LifeItem(id = "nb$it", kind = LifeKind.NOTEBOOK, title = "Notebook $it", amount2 = (1 + it % 7).toDouble()) } +
            (0 until 700).map { val at = at(day0 + it * 3 / 2, 10); LifeItem(id = "ln$it", kind = LifeKind.NOTE, title = if (it % 4 == 0) "" else "Note about $it", body = "Point $it with @Person ${it % 60}\n## Part\n$words\n- [ ] do $it\n- [x] done", ref = if (it % 5 == 0) null else "nb${it % 12}", flag = it % 90 == 0, createdAt = at, updatedAt = at) })
        items.chunked(2000).forEach { life.insertItems(it) }
        (0 until 6000).map { val d = day0 + it % 1090; MoneyTx(id = "m$it", kind = if (it % 9 == 0) Tx.INCOME else if (it % 31 == 0) Tx.TRANSFER else Tx.EXPENSE, walletId = "w${it % 5}", toWalletId = if (it % 31 == 0) "w${(it + 1) % 5}" else null, categoryId = "k${it % 40}", amount = 10.0 + it % 700, day = d, note = "Payment $it", person = if (it % 10 == 0) "Person ${it % 60}" else "", createdAt = at(d, 13)) }.chunked(2000).forEach { life.insertTxs(it) }
    }
}
