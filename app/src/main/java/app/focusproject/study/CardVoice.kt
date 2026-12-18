package app.focusproject.study

/** What a spoken phrase asks the card assistant to do. */
sealed interface VoiceCommand {
    data class Front(val text: String) : VoiceCommand
    data class Back(val text: String) : VoiceCommand
    /** Words that are not a command: they continue the side being spoken. */
    data class Text(val text: String) : VoiceCommand
    data object NewCard : VoiceCommand
    data object Save : VoiceCommand
    data object Reverse : VoiceCommand
    /** Takes back the last side of the card being dictated. Never touches saved cards. */
    data object Undo : VoiceCommand
    /** "Remove card": deletes the card being dictated, or else the last saved card. */
    data object RemoveCard : VoiceCommand
    data object Clear : VoiceCommand
    data object ReadBack : VoiceCommand
    data object Stop : VoiceCommand
    /** "Make cards from that": hand what was said to the AI helper. */
    data object MakeCards : VoiceCommand
}

/**
 * Turns dictated phrases into card commands. Works on Whisper output, which adds punctuation and
 * capitals: "Question: What is osmosis? Answer, movement of water. Make it reverse."
 */
object CardVoice {
    /** Given to Whisper before each phrase so it expects the command words and writes them plainly. */
    const val WHISPER_HINT = "Question: What is osmosis? Answer: The movement of water across a membrane. Next card. Make it reverse. Save."

    private val wholePhrase: List<Pair<Regex, VoiceCommand>> = listOf(
        "(?:add|new|next|nest|next to|another) (?:card|cards|car|cut|cart|guard)|next( one)?|new one|next please" to VoiceCommand.NewCard,
        "(?:save|safe|saved|say|sail)( (?:it|card|this|that|all|them|them all|all of them|everything))?|keep (?:it|that|them|them all)" to VoiceCommand.Save,
        "(?:make|set|made) (?:it|that|this)(?: a)? (?:reverse|reversed|reverse card|reversible)(?: card)?|reversed|reverse card|(?:make|set) (?:it|that|this)(?: a)? reverse(?: card)?|(?:add|make) (?:a )?reverse(?: card)?|reverse(?: (?:it|that|card|too|as well))?|both ways|and reverse" to VoiceCommand.Reverse,
        "(?:remove|delete|discard) (?:the |this |that |last |the last |my last )?card|remove (?:the )?last one|delete (?:the )?last one" to VoiceCommand.RemoveCard,
        "undo|scratch that|delete (?:that|it)|remove (?:that|it)|go back" to VoiceCommand.Undo,
        "clear|start over|cancel( (?:that|card))?" to VoiceCommand.Clear,
        "read (?:it )?back|repeat( (?:it|that))?|what did i say|read (?:it|the card)" to VoiceCommand.ReadBack,
        "stop( listening)?|i'?m done|done|finish(ed)?|that'?s all|end" to VoiceCommand.Stop,
        "make (?:cards|flashcards|a card|flash cards)(?: (?:from|of|about) (?:that|this|it))?|turn (?:that|this|it) into (?:cards|flashcards)" to VoiceCommand.MakeCards,
    ).map { (p, c) -> Regex("^(?:ok(?:ay)?,? |please,? |and )?(?:$p)(?:,? please)?$") to c }

    /** Commands that may close a phrase after content: "Answer is X, make it reverse." */
    private val trailing: List<Pair<Regex, VoiceCommand>> = listOf(
        "(?:make|set) (?:it|that|this)(?: a)? reverse(?: card)?|(?:and )?(?:add )?(?:a )?reverse card|and reverse|both ways" to VoiceCommand.Reverse,
        "(?:add|new|next) card|next card please" to VoiceCommand.NewCard,
        "save (?:it|card|this)" to VoiceCommand.Save,
    ).map { (p, c) -> Regex("[\\s,.;:!?-]+(?:$p)[\\s.!?]*$", RegexOption.IGNORE_CASE) to c }

    private val marker = Regex("""(?i)(?:^|(?<=[\s,.;:!?]))(?:the |and the |and |(?:and )?(?:add|put|set|now) (?:the |a |an )?)?(question|front|answer|back)(?: is| was| side)?(?=[\s,.;:!?-]|$)[\s,.;:!?-]*""")

    /**
     * Words Whisper writes when "question" or "answer" was said, at the start of a sentence.
     * "Answers, mitochondria." becomes "Answer: mitochondria."
     */
    private val misheard: List<Pair<Regex, String>> = listOf(
        """questions|question's|questioned|quest ?ion|kwestion|cushion|quesion|questin""" to "Question",
        """answers|answer's|answered|and sir|and sur|and serve|and swear|anser|ansa|ancer|answear|on sir|in sir|answer it is|answer was""" to "Answer",
    ).map { (p, w) -> Regex("""(?i)(^|[.!?;]\s{1,3})(?:$p)(?=[\s,.;:!?-]|$)""") to w }

    /** Puts back command words Whisper misheard; see [misheard]. */
    fun fixWords(text: String): String = misheard.fold(text) { t, (re, w) -> re.replace(t) { it.groupValues[1] + w } }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z' ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun clean(s: String) = s.trim().trim(',', ';', ':', '-', ' ').trimEnd('.', ' ').trim()
        .replaceFirstChar { it.uppercase() }

    fun parse(phrase: String): List<VoiceCommand> {
        val text = fixWords(phrase.trim())
        if (text.isEmpty()) return emptyList()
        val n = norm(text)
        wholePhrase.firstOrNull { it.first.matches(n) }?.let { return listOf(it.second) }

        val out = mutableListOf<VoiceCommand>()
        // "front"/"back" are common words, so they only count at the very start of a phrase or right after another side.
        val marks = mutableListOf<MatchResult>()
        for (m in marker.findAll(text)) {
            val word = m.groupValues[1].lowercase()
            val afterSentence = marks.isNotEmpty() && text.substring(0, m.range.first).trimEnd().lastOrNull() in setOf('.', '?', '!', ';')
            if (word == "question" || word == "answer" || m.range.first == 0 || afterSentence) marks += m
        }
        if (marks.isEmpty()) return withTrailing(text) { VoiceCommand.Text(it) }
        val lead = text.substring(0, marks.first().range.first)
        if (lead.isNotBlank()) out += VoiceCommand.Text(clean(lead))
        marks.forEachIndexed { i, m ->
            val end = if (i + 1 < marks.size) marks[i + 1].range.first else text.length
            val body = text.substring(m.range.last + 1, end)
            val isFront = m.groupValues[1].lowercase() in setOf("question", "front")
            out += withTrailing(body) { if (isFront) VoiceCommand.Front(it) else VoiceCommand.Back(it) }
        }
        return out
    }

    private fun withTrailing(body: String, make: (String) -> VoiceCommand): List<VoiceCommand> {
        var rest = body
        val tail = mutableListOf<VoiceCommand>()
        while (true) {
            val hit = trailing.firstOrNull { it.first.containsMatchIn(rest) } ?: break
            rest = rest.substring(0, hit.first.find(rest)!!.range.first)
            tail.add(0, hit.second)
        }
        val content = clean(rest)
        return listOfNotNull(make(content).takeIf { content.isNotEmpty() || it !is VoiceCommand.Text }) + tail
    }
}

/** A card being dictated. */
data class Draft(val front: String = "", val back: String = "", val reverse: Boolean = false) {
    val complete get() = front.isNotBlank() && back.isNotBlank()
    val empty get() = front.isBlank() && back.isBlank()
}

/**
 * The card assistant's memory: the draft, which side is being spoken, and what was saved. [apply]
 * returns what to say back and what to do, so the logic is testable without a microphone.
 */
class CardAssistant {
    enum class Side { FRONT, BACK }
    sealed interface Effect {
        data class Save(val draft: Draft) : Effect
        data object AddReverseToLast : Effect
        data object DeleteLast : Effect
        data object StopListening : Effect
        data class MakeCards(val text: String) : Effect
    }
    data class Result(val say: String?, val effects: List<Effect> = emptyList())

    var draft = Draft(); private set
    var side = Side.FRONT; private set
    var saved = 0; private set
    /** Free speech kept for the AI helper ("make cards from that"). */
    private val heard = StringBuilder()

    fun edit(d: Draft) { draft = d }

    fun apply(c: VoiceCommand): Result {
        fun save(next: Side = Side.FRONT): Result? {
            if (!draft.complete) return null
            val d = draft; draft = Draft(); side = next; saved++
            return Result(null, listOf(Effect.Save(d)))
        }
        fun join(a: String, b: String) = if (a.isBlank()) b else "$a $b"
        return when (c) {
            is VoiceCommand.Front -> {
                val pre = save()
                if (c.text.isNotBlank() && draft.front.isNotBlank() && draft.back.isBlank()) draft = draft.copy(front = c.text)
                else draft = draft.copy(front = join(draft.front.takeIf { c.text.isBlank() } ?: "", c.text))
                side = if (c.text.isBlank()) Side.FRONT else Side.BACK
                merge(pre, if (c.text.isBlank()) "Question?" else null)
            }
            is VoiceCommand.Back -> {
                draft = draft.copy(back = c.text.ifBlank { draft.back }); side = Side.BACK
                if (c.text.isBlank()) Result("Answer?") else Result(null)
            }
            is VoiceCommand.Text -> {
                heard.append(c.text).append(' ')
                when {
                    side == Side.FRONT || draft.front.isBlank() -> { draft = draft.copy(front = join(draft.front, c.text)); side = Side.FRONT }
                    else -> draft = draft.copy(back = join(draft.back, c.text))
                }
                Result(null)
            }
            VoiceCommand.NewCard -> save()?.let { merge(it, "Saved. Next question?") }
                ?: if (draft.empty) Result("Question?") else Result(if (draft.front.isBlank()) "Say the question first" else "Say the answer first")
            VoiceCommand.Save -> save()?.let { merge(it, "Saved") } ?: Result(if (draft.front.isBlank()) "Nothing to save yet" else "Say the answer first")
            VoiceCommand.Reverse -> if (!draft.empty) { draft = draft.copy(reverse = true); Result("Reverse card too") }
                else if (saved > 0) Result("Reverse card added", listOf(Effect.AddReverseToLast)) else Result("Make a card first")
            VoiceCommand.Undo -> when {
                draft.back.isNotBlank() -> { draft = draft.copy(back = ""); side = Side.BACK; Result("Answer cleared") }
                draft.front.isNotBlank() -> { draft = draft.copy(front = ""); side = Side.FRONT; Result("Question cleared") }
                // Saved cards are only deleted by the explicit "remove card": a misheard "go back" must never delete one.
                saved > 0 -> Result("Nothing to undo. To delete the last saved card, say remove card.")
                else -> Result("Nothing to undo")
            }
            VoiceCommand.RemoveCard -> when {
                !draft.empty -> { draft = Draft(); side = Side.FRONT; Result("Card removed") }
                saved > 0 -> { saved--; Result("Last saved card removed. It is in the recycle bin.", listOf(Effect.DeleteLast)) }
                else -> Result("No card to remove")
            }
            VoiceCommand.Clear -> { draft = Draft(); side = Side.FRONT; Result("Cleared") }
            VoiceCommand.ReadBack -> Result(when {
                draft.empty -> "No card in progress. $saved saved."
                else -> "Question: ${draft.front.ifBlank { "empty" }}. Answer: ${draft.back.ifBlank { "empty" }}." + if (draft.reverse) " With reverse." else ""
            })
            VoiceCommand.Stop -> {
                val pre = save()
                merge(pre, if (saved == 0) "Stopped" else "Stopped. $saved cards made.").let { it.copy(effects = it.effects + Effect.StopListening) }
            }
            VoiceCommand.MakeCards -> {
                val said = heard.toString().trim()
                // The draft holds the same rambling (and any explicit question or answer): send it all, then start clean.
                val text = (listOf(said) + listOf(draft.front, draft.back).filter { it.isNotBlank() && it !in said })
                    .filter { it.isNotBlank() }.joinToString("\n").trim()
                heard.clear()
                if (text.isBlank()) Result("Say what the cards should cover first")
                else { draft = Draft(); side = Side.FRONT; Result("Making cards", listOf(Effect.MakeCards(text))) }
            }
        }
    }

    private fun merge(r: Result?, say: String?) = Result(say, r?.effects.orEmpty())
}

/**
 * Turns free speech into question and answer pairs on the phone, with no network. It reads
 * definitions ("Osmosis is the movement of water across a membrane"), "X means Y", "X: Y" and
 * "the N of X is Y", one sentence at a time.
 */
object CardMaker {
    private val sentenceEnd = Regex("""(?<=[.!?;])\s+|\n+""")
    private val patterns: List<Pair<Regex, (MatchResult) -> Pair<String, String>>> = listOf(
        Regex("""(?i)^(the [\w' -]{2,40}? of [\w' -]{2,60}?) (?:is|are|was|were) (.{2,})$""") to { m ->
            "What is ${m.groupValues[1].lowercase()}?" to m.groupValues[2] },
        Regex("""(?i)^([\w' -]{2,60}?) (?:means|refers to|is defined as|is called|stands for) (.{2,})$""") to { m ->
            "What does ${m.groupValues[1].trim()} mean?" to m.groupValues[2] },
        Regex("""^([^:]{2,60}):\s*(.{2,})$""") to { m -> m.groupValues[1] to m.groupValues[2] },
        Regex("""(?i)^((?:an? |the )?[\w' -]{2,50}?) (is|are|was|were) (.{3,})$""") to { m ->
            "What ${m.groupValues[2].lowercase()} ${m.groupValues[1].trim().replaceFirstChar { it.lowercase() }}?" to m.groupValues[3] },
    )

    fun make(text: String): List<Draft> = text.split(sentenceEnd).mapNotNull { raw ->
        val s = raw.trim().trimEnd('.', '!', ';').trim()
        if (s.length < 6 || s.endsWith("?")) return@mapNotNull null
        patterns.firstNotNullOfOrNull { (re, f) -> re.matchEntire(s)?.let(f) }?.let { (q, a) ->
            val front = q.trim().replaceFirstChar { it.uppercase() }
            val back = a.trim().trimEnd(',').replaceFirstChar { it.uppercase() }
            Draft(front, back).takeIf { front.length >= 3 && back.length >= 2 }
        }
    }
}
