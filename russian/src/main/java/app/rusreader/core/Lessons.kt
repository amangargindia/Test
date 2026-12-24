package app.rusreader.core

import app.rusreader.core.Topic.P
import app.rusreader.core.Topic.T
import app.rusreader.core.Topic.X

/** Short lessons, in the order most courses take them. */
internal object Lessons {
    private const val CASES = "Cases"
    private const val NOUNS = "Nouns and adjectives"
    private const val VERBS = "Verbs"
    private const val MOTION = "Motion"
    private const val SENTENCE = "Building sentences"

    private fun t(vararg rows: String) = T(rows.map { r -> r.split('|').map { it.trim() } })
    private val place = setOf("в", "во", "на")

    val all = listOf(
        // ---- cases ----
        Topic("nom", CASES, "Nominative", "Именительный падеж", "The dictionary form: who or what the sentence is about", listOf(
            P("The subject of a sentence is in the nominative, and so is a noun after это or after a dash that stands for \"is\". Every dictionary lists nouns this way."),
            t("Gender|Ends in|Example", "Masculine|a consonant, -й, -ь|стол, музей, день", "Feminine|-а, -я, -ь|книга, неделя, дочь", "Neuter|-о, -е, -мя|окно, море, имя"),
            P("Present-tense \"is\" and \"are\" are simply left out: Это мой дом. Мой брат — врач."),
            X("Моя сестра читает.", "My sister is reading."), X("Это новый магазин.", "This is a new shop."))) { it.case == Case.NOM && !it.plural },

        Topic("acc-object", CASES, "Accusative: the object", "Винительный падеж: объект", "What you see, read, buy or love", listOf(
            P("The thing the action is done to is in the accusative. Only feminine nouns in -а and -я, and living masculine beings, look different from the dictionary form."),
            t("Noun|Ending|Example", "Feminine -а|-у|книга, вижу книгу", "Feminine -я|-ю|неделя, всю неделю", "Masculine, a thing|no change|стол, вижу стол", "Masculine, alive|like the genitive|брат, вижу брата", "Neuter, feminine -ь|no change|окно, вижу окно; дочь, вижу дочь"),
            P("The adjective follows: новую книгу, новый стол, нового друга."),
            X("Я читаю интересную книгу.", "I am reading an interesting book."), X("Она знает моего брата.", "She knows my brother."))) { it.case == Case.ACC && it.after == null },

        Topic("acc-where-to", CASES, "Accusative: where to", "Винительный падеж: куда?", "В and на with movement towards a place", listOf(
            P("After в (into) and на (onto, to) use the accusative when something moves there, and the prepositional when it is already there. Ask yourself: куда? (where to?) or где? (where?)."),
            t("Куда? accusative|Где? prepositional", "в школу|в школе", "на работу|на работе", "в город|в городе", "под стол|под столом (instrumental)"),
            P("За and под work the same way with the accusative for movement. Через (across, in some time) and про (about) always take the accusative. The accusative also says how long: всю ночь, неделю."),
            X("Мы идём в музей.", "We are going to the museum."), X("Он положил письмо на стол.", "He put the letter on the table."))) { it.case == Case.ACC && it.after != null },

        Topic("pre-place", CASES, "Prepositional: where", "Предложный падеж: где?", "В and на when something is there", listOf(
            P("The prepositional case never stands without a preposition. With в and на it says where something is."),
            t("Noun|Ending|Example", "Most nouns|-е|в доме, на столе, в школе", "-ия, -ие, -ий|-ии|в России, в здании", "Feminine -ь|-и|на площади", "Plural|-ах, -ях|в городах, на улицах"),
            P("Some short masculine nouns take a stressed -у after в and на: в лесу, в саду, на мосту, в углу, в шкафу."),
            P("На is used with open places, events and points of the compass: на улице, на концерте, на севере."),
            X("Книга лежит на столе.", "The book is on the table."), X("Мы живём в большом городе.", "We live in a big city."))) { it.case == Case.PRE && (it.after == null || it.after in place) },

        Topic("pre-about", CASES, "Prepositional: about", "Предложный падеж: о чём?", "Talking and thinking about something", listOf(
            P("О (об before a vowel sound, обо мне) with the prepositional says what you speak, think or dream about."),
            t("Who|О ...", "я, ты|обо мне, о тебе", "он, она|о нём, о ней", "мы, вы|о нас, о вас", "они|о них", "кто, что|о ком, о чём"),
            X("Мы говорим о новом фильме.", "We are talking about a new film."), X("О чём ты думаешь?", "What are you thinking about?"))) { it.case == Case.PRE && it.after in setOf("о", "об", "обо") },

        Topic("gen-of", CASES, "Genitive: whose, of what", "Родительный падеж: чей? чего?", "Of, and у меня есть", listOf(
            P("The genitive does the work of English \"of\" and \"'s\". The owner comes second: книга брата, центр города."),
            t("Noun|Ending|Example", "Masculine, neuter|-а, -я|брат, брата; окно, окна; день, дня", "Feminine -а|-ы (-и after г, к, х, ж, ш, щ, ч)|сестра, сестры; книга, книги", "Feminine -я, -ь|-и|неделя, недели; дочь, дочери"),
            P("\"I have\" is у меня есть: the owner is in the genitive after у, the thing owned in the nominative. Leave out есть when the point is what the thing is like: У неё новая машина."),
            X("Это дом моего отца.", "This is my father's house."), X("У сестры есть собака.", "My sister has a dog."))) { it.case == Case.GEN && !it.plural && (it.after == null || it.after == "у") && !it.says("quantity", "number", "нет", "negat") },

        Topic("gen-prep", CASES, "Genitive after prepositions", "Родительный падеж с предлогами", "Без, для, из, от, до, с, около, после", listOf(
            P("Most Russian prepositions take the genitive."),
            t("Preposition|Meaning|Example", "из|out of, from (в)|из дома", "с|off, from (на)|с работы", "от|from a person or thing|от врача", "до|until, as far as|до вечера", "для|for|для детей", "без|without|без сахара", "после|after|после урока", "около, возле|near|около школы", "кроме|except|кроме меня"),
            P("The \"from\" word mirrors the \"to\" word: в школу, из школы; на работу, с работы; к врачу, от врача."),
            X("Это подарок для мамы.", "This is a present for Mum."), X("Он вышел из магазина.", "He came out of the shop."))) { it.case == Case.GEN && it.after != null && it.after !in setOf("у", "нет", "много", "мало") },

        Topic("gen-none", CASES, "Genitive: none and how many", "Родительный падеж: нет и сколько", "Нет, много, мало and numbers", listOf(
            P("What is missing is in the genitive: нет времени, не было денег, не будет дождя."),
            P("After 2, 3 and 4 comes the genitive singular; after 5 and more, and after много, мало, сколько, несколько, the genitive plural."),
            t("Number|Noun", "1, 21, 31|один дом, одна книга", "2, 3, 4, 22|два дома, две книги", "5 to 20, 25, 100|пять домов, пять книг", "много, сколько|много домов, сколько книг"),
            X("У меня нет времени.", "I have no time."), X("Здесь пять новых домов.", "There are five new houses here."))) { it.case == Case.GEN && it.says("quantity", "number", "нет", "negat", "много", "мало", "сколько", "тысяч") },

        Topic("dat-whom", CASES, "Dative: to whom", "Дательный падеж: кому?", "Giving, telling, helping, and how old someone is", listOf(
            P("The one who gets something is in the dative: дать, сказать, писать, помогать, звонить кому?"),
            t("Noun|Ending|Example", "Masculine, neuter|-у, -ю|брату, учителю", "Feminine -а, -я|-е|маме, неделе", "Feminine -ь, -ия|-и, -ии|дочери, Марии", "Plural|-ам, -ям|друзьям, детям"),
            t("я|ты|он|она|мы|вы|они", "мне|тебе|ему|ей|нам|вам|им"),
            P("Age is also dative: Мне двадцать лет."),
            X("Я помогаю маме.", "I am helping Mum."), X("Он дал мне книгу.", "He gave me a book."))) { it.case == Case.DAT && it.after == null && !it.says("impersonal", "нрав", "нужно", "можно") },

        Topic("dat-prep", CASES, "Dative after по and к", "Дательный падеж: по, к", "Along the street, towards the house", listOf(
            P("К (ко) means towards, or to a person: к дому, ко мне, к врачу. По means along, around, by or according to: по улице, по городу, по телефону, по плану."),
            X("Мы гуляем по городу.", "We are walking around the city."), X("Семья идёт к школе.", "The family is walking to the school."), X("Приходи ко мне вечером.", "Come to my place in the evening."))) { it.case == Case.DAT && it.after != null },

        Topic("dat-feel", CASES, "Dative: I need, I like, I'm cold", "Безличные предложения: мне нужно", "Sentences where the person is in the dative", listOf(
            P("Feelings, needs and permission often have no subject. The person is in the dative and the word that says it does not change."),
            t("Pattern|Example", "нужно, надо + infinitive|Мне нужно работать.", "можно, нельзя|Здесь нельзя курить.", "холодно, скучно, трудно|Ей холодно.", "нравиться|Мне нравится эта книга.", "нужен, нужна, нужно, нужны|Мне нужна помощь."),
            P("With нравиться the thing liked is the subject: Мне нравятся эти книги. In the past add было: Мне было скучно."),
            X("Мне нравится этот город.", "I like this city."), X("Нам надо идти.", "We have to go."))) { it.says("impersonal", "нравит", "predicative adverb") || (it.case == Case.DAT && it.says("нужно", "можно", "надо")) },

        Topic("ins-with", CASES, "Instrumental: with and by", "Творительный падеж: с кем? чем?", "Together with someone, or by means of a thing", listOf(
            P("With с the instrumental says in whose company or together with what: с другом, чай с сахаром. Without a preposition it names the tool: писать ручкой, ехать поездом."),
            t("Noun|Ending|Example", "Masculine, neuter|-ом, -ем|с братом, с учителем", "Feminine -а, -я|-ой, -ей|с сестрой, с семьёй", "Feminine -ь|-ью|с дочерью", "Plural|-ами, -ями|с друзьями"),
            t("я|ты|он|она|мы|вы|они", "со мной|с тобой|с ним|с ней|с нами|с вами|с ними"),
            P("Times of day and seasons are instrumental too: утром, вечером, зимой."),
            X("Я говорю с подругой.", "I am talking with my friend."), X("Он пишет карандашом.", "He writes with a pencil."))) { it.case == Case.INS && (it.after in setOf("с", "со") || (it.after == null && !it.says("predicate", "complement", "стан", "быть", "был", "becom"))) },

        Topic("ins-be", CASES, "Instrumental: to be, to become", "Творительный падеж: быть и стать", "What someone was, will be or becomes", listOf(
            P("After быть in the past, future and infinitive, and after стать, становиться, работать, казаться, являться, the noun or adjective that describes the subject is in the instrumental."),
            t("Verb|Example", "быть|Он был врачом. Я буду учителем.", "стать, становиться|Она стала известной.", "работать|Брат работает инженером.", "казаться|Дом казался старым."),
            P("In the present tense nothing is said and the nominative stays: Он врач."),
            X("Она хочет стать учительницей.", "She wants to become a teacher."), X("Это было трудным делом.", "It was a difficult matter."))) { it.case == Case.INS && it.after == null && it.says("predicate", "complement", "стан", "быть", "был", "becom") },

        Topic("ins-place", CASES, "Instrumental: under, over, behind", "Творительный падеж: под, над, за", "Where something is, next to something else", listOf(
            P("Под (under), над (above), за (behind, at a table), перед (in front of) and между (between) take the instrumental when they say where."),
            P("За with the instrumental also means going to get something: идти за хлебом. For movement, под and за take the accusative: положить под стол."),
            X("Кошка спит под столом.", "The cat is sleeping under the table."), X("Перед домом стоит машина.", "There is a car in front of the house."), X("Он пошёл за хлебом.", "He went to get bread."))) { it.case == Case.INS && it.after in setOf("под", "над", "за", "перед", "между", "рядом") },

        // ---- nouns and adjectives ----
        Topic("plural", NOUNS, "Plural of nouns", "Множественное число", "Столы, книги, окна, and the odd ones", listOf(
            t("Noun|Plural|Example", "Masculine, feminine -а|-ы|стол, столы; комната, комнаты", "After г, к, х, ж, ш, щ, ч|-и|книга, книги; урок, уроки", "-ь, -й, -я|-и|дверь, двери; музей, музеи", "Neuter -о, -е|-а, -я|окно, окна; море, моря"),
            P("Some masculine nouns take a stressed -а: города, дома, учителя, глаза, поезда."),
            P("Learn these by heart: дети (ребёнок), люди (человек), братья, друзья, стулья, сыновья, имена, время and времена."),
            X("Мои братья живут в разных городах.", "My brothers live in different cities."), X("Дети играют в саду.", "The children are playing in the garden."))) { it.plural && it.case == Case.NOM },

        Topic("gen-plural", NOUNS, "Genitive plural", "Родительный падеж мн. числа", "Many books, five days, no friends", listOf(
            P("The hardest ending of the noun. Think of it as the opposite of the nominative: a noun with an ending loses it, a noun without one gains it."),
            t("Noun|Ending|Example", "-а, -о|nothing|книга, книг; место, мест", "Consonant|-ов|стол, столов", "-й, -ц (unstressed)|-ев|музей, музеев; месяц, месяцев", "-ь, -ж, -ш, -щ, -ч|-ей|день, дней; врач, врачей", "-ия, -ие|-ий|станция, станций"),
            P("When two consonants end up together a vowel slips in: окно, окон; девушка, девушек; письмо, писем. Odd ones: люди, людей; дети, детей; деньги, денег; год, лет."),
            X("В городе много музеев.", "There are many museums in the city."), X("У него мало друзей.", "He has few friends."))) { it.plural && it.case == Case.GEN },

        Topic("plural-cases", NOUNS, "Other plural cases", "Падежи во множественном числе", "-ам, -ами, -ах for every gender", listOf(
            P("In the plural the dative, instrumental and prepositional are the same for all three genders."),
            t("Case|Noun|Adjective", "Dative|-ам, -ям|новым", "Instrumental|-ами, -ями|новыми", "Prepositional|-ах, -ях|новых", "Accusative, things|like the nominative|новые", "Accusative, alive|like the genitive|новых"),
            X("Мы говорили о новых книгах.", "We talked about new books."), X("Она играет с детьми.", "She is playing with the children."))) { it.plural && it.case in setOf(Case.DAT, Case.INS, Case.PRE, Case.ACC) },

        Topic("adjectives", NOUNS, "Adjectives", "Прилагательные", "They take the gender, number and case of their noun", listOf(
            t("Case|Masculine|Neuter|Feminine|Plural", "Nominative|новый|новое|новая|новые", "Genitive|нового|нового|новой|новых", "Dative|новому|новому|новой|новым", "Accusative|as nom. or gen.|новое|новую|as nom. or gen.", "Instrumental|новым|новым|новой|новыми", "Prepositional|новом|новом|новой|новых"),
            P("-ого and -его are said with a \"v\": нового sounds like \"novava\". A stressed ending gives -ой: большой, молодой. Soft adjectives (синий, последний, домашний) use и, е, ю, я: синяя, синего, синюю."),
            X("Мы живём в старом доме.", "We live in an old house."), X("Она купила красную машину.", "She bought a red car."))) { it.says("adjective", "hard-type", "hard type", "soft-type", "agrees") && !it.says("superlative", "самый", "short") },

        Topic("short-adjectives", NOUNS, "Short adjectives", "Краткие прилагательные", "Он занят, она рада, они готовы", listOf(
            P("Some adjectives have a short form that is used only as \"is ...\". It changes for gender and number but not for case."),
            t("Meaning|Он|Она|Они", "busy|занят|занята|заняты", "ready|готов|готова|готовы", "sure|уверен|уверена|уверены", "must|должен|должна|должны", "glad|рад|рада|рады"),
            X("Я готов.", "I am ready. (a man speaking)"), X("Она должна работать.", "She has to work."))) { it.says("short adjective", "short-form", "short form") },

        Topic("comparison", NOUNS, "Bigger and the biggest", "Сравнение", "Больше, интереснее, самый большой", listOf(
            P("Most adjectives make the comparative with -ее: интереснее, быстрее. Several are irregular: больше, меньше, лучше, хуже, старше, моложе, дороже, дешевле, ближе, дальше."),
            P("\"Than\" is чем, or the genitive with no word at all: Он старше, чем я. Он старше меня."),
            P("The superlative is самый with the adjective, both in the case of the noun: самый большой дом, в самом большом доме."),
            X("Этот фильм интереснее.", "This film is more interesting."), X("Это самая старая улица города.", "This is the oldest street in the city."))) { it.says("superlative", "comparative", "самый", "самая", "самое", "самые") },

        Topic("possessives", NOUNS, "My, your, one's own", "Притяжательные местоимения: свой", "Мой, твой, наш, ваш and свой", listOf(
            P("Мой, твой, наш, ваш change like adjectives. Его, её and их never change."),
            P("Свой means the subject's own, whoever that is. Он любит свою жену is his own wife; Он любит его жену is another man's."),
            t("|Masculine|Feminine|Neuter|Plural", "Nominative|мой|моя|моё|мои", "Genitive|моего|моей|моего|моих", "Accusative|as nom. or gen.|мою|моё|as nom. or gen."),
            X("Она взяла свою сумку.", "She took her (own) bag."), X("Их дом далеко.", "Their house is far away."))) { it.says("possessive", "свой", "свою", "своего", "своей") },

        Topic("this-that", NOUNS, "This and that", "Указательные местоимения", "Этот, тот, and the unchanging это", listOf(
            P("Этот and тот stand before a noun and agree with it: этот дом, эта книга, это окно, эти люди. Это on its own means \"this is\" and never changes: Это мои друзья."),
            t("Case|Этот|Эта|Эти", "Genitive|этого|этой|этих", "Dative|этому|этой|этим", "Accusative|as nom. or gen.|эту|as nom. or gen.", "Instrumental|этим|этой|этими", "Prepositional|этом|этой|этих"),
            X("Я не знаю этого человека.", "I don't know this man."), X("В том доме никто не живёт.", "Nobody lives in that house."))) { it.says("demonstrative") },

        Topic("pronouns", NOUNS, "Personal pronouns", "Личные местоимения", "Меня, мне, мной, and the н after prepositions", listOf(
            t("Nom.|Gen., Acc.|Dative|Instr.|Prep.", "я|меня|мне|мной|обо мне", "ты|тебя|тебе|тобой|о тебе", "он, оно|его|ему|им|о нём", "она|её|ей|ей|о ней", "мы|нас|нам|нами|о нас", "вы|вас|вам|вами|о вас", "они|их|им|ими|о них"),
            P("After a preposition the forms that begin with a vowel get an н: у него, с ней, к ним. The possessive его, её, их does not: у его брата."),
            X("Я жду тебя.", "I am waiting for you."), X("У неё нет времени.", "She has no time."))) { it.leads("personal pronoun", "; pronoun") || it.says("pronoun dictionary", "subject pronoun", "; pronoun") },

        // ---- verbs ----
        Topic("present-1", VERBS, "Present tense: -ешь verbs", "Настоящее время: I спряжение", "Читаю, читаешь, читают", listOf(
            t("Person|читать|идти|писать", "я|читаю|иду|пишу", "ты|читаешь|идёшь|пишешь", "он, она|читает|идёт|пишет", "мы|читаем|идём|пишем", "вы|читаете|идёте|пишете", "они|читают|идут|пишут"),
            P("Most verbs in -ать, -ять, -еть and all in -нуть belong here. Many change their stem: писать, пишу; жить, живу; брать, беру; ехать, еду. Learn the я and ты forms; the rest follow."),
            P("There is one present tense: читаю is \"I read\" and \"I am reading\"."),
            X("Что ты делаешь?", "What are you doing?"), X("Они живут в Москве.", "They live in Moscow."))) { it.leads("present") && !second(it) },

        Topic("present-2", VERBS, "Present tense: -ишь verbs", "Настоящее время: II спряжение", "Говорю, говоришь, говорят", listOf(
            t("Person|говорить|видеть|любить", "я|говорю|вижу|люблю", "ты|говоришь|видишь|любишь", "он, она|говорит|видит|любит", "мы|говорим|видим|любим", "вы|говорите|видите|любите", "они|говорят|видят|любят"),
            P("Most verbs in -ить, and a few others: видеть, смотреть, слышать, стоять, лежать, сидеть, спать."),
            P("Only in the я form the last consonant may change: д to ж (вижу), с to ш (прошу), т to ч or щ (лечу), and б, п, в, м, ф add an л (люблю, готовлю)."),
            X("Я люблю читать.", "I love reading."), X("Они смотрят фильм.", "They are watching a film."))) { it.leads("present") && second(it) },

        Topic("past", VERBS, "Past tense", "Прошедшее время", "Он читал, она читала, они читали", listOf(
            P("Take off -ть and add -л, -ла, -ло or -ли. The past agrees with the gender and number of the subject, not the person: я читал (a man), я читала (a woman)."),
            t("Infinitive|Он|Она|Оно|Они", "быть|был|была|было|были", "сказать|сказал|сказала|сказало|сказали", "идти|шёл|шла|шло|шли", "мочь|мог|могла|могло|могли", "нести|нёс|несла|несло|несли"),
            X("Вчера я был дома.", "I was at home yesterday. (a man)"), X("Она ничего не сказала.", "She said nothing."))) { it.leads("past") && !it.says("participle", "gerund") },

        Topic("future", VERBS, "Future tense", "Будущее время", "Буду читать or прочитаю", listOf(
            P("An imperfective verb makes its future with буду and the infinitive: буду читать, I will be reading. A perfective verb has the future in its present-looking forms: прочитаю, I will read it (to the end)."),
            t("Person|быть", "я|буду", "ты|будешь", "он, она|будет", "мы|будем", "вы|будете", "они|будут"),
            P("Never put буду before a perfective infinitive."),
            X("Завтра мы будем работать.", "Tomorrow we will be working."), X("Я скажу ему.", "I will tell him."))) { it.leads("future") },

        Topic("aspect", VERBS, "Aspect: the idea", "Вид глагола", "A process or habit, or one finished result", listOf(
            P("Almost every Russian verb comes as a pair. The imperfective describes a process, a repeated action or the fact as such. The perfective looks at one action as a whole, usually with its result."),
            t("Imperfective|Perfective", "Я читал книгу. (was reading, have read)|Я прочитал книгу. (read it to the end)", "Он каждый день покупал хлеб.|Он купил хлеб.", "долго, часто, всегда, каждый день|вдруг, наконец, уже, за час"),
            P("After начать, продолжать and кончить use the imperfective infinitive. The perfective has no present tense."),
            X("Вечером она писала письма.", "In the evening she was writing letters."), X("Она написала три письма.", "She wrote three letters (and they are done)."))) { it.says("imperfective", "perfective") && !it.leads("present") },

        Topic("aspect-pairs", VERBS, "Aspect pairs", "Видовые пары", "Делать and сделать, решать and решить", listOf(
            t("How|Imperfective|Perfective", "A prefix|делать, писать, читать|сделать, написать, прочитать", "A suffix|решать, отвечать|решить, ответить", "-ыва-, -ива-|спрашивать, показывать|спросить, показать", "Another stem|говорить, брать, класть|сказать, взять, положить", "One time, -нуть|кричать, прыгать|крикнуть, прыгнуть"),
            P("Learn the two together, as one word. A prefix that changes the meaning makes a new verb with its own partner: подписать, подписывать (to sign)."),
            X("Он всегда спрашивает, но сегодня не спросил.", "He always asks, but today he didn't."), X("Возьми зонт.", "Take an umbrella."))) { it.says("aspect pair", "partner", "its pair", "perfective pair", "imperfective pair") },

        Topic("reflexive", VERBS, "Verbs with -ся", "Возвратные глаголы", "Учиться, находиться, начинаться", listOf(
            P("-ся comes after a consonant, -сь after a vowel: он учится, я учусь. It can mean oneself (мыться), each other (встречаться), or that something happens by itself (дверь открылась). Many verbs simply have it: смеяться, бояться, нравиться, казаться."),
            P("A verb with -ся never has an object in the accusative."),
            X("Урок начинается в девять.", "The lesson starts at nine."), X("Мы встретились в парке.", "We met in the park."))) { it.says("reflexive", "-ся") || it.phrases.any { p -> p.split(' ').any { w -> Ru.norm(w).let { it.length > 4 && (it.endsWith("ся") || it.endsWith("сь")) } } } },

        Topic("imperative", VERBS, "Asking and telling", "Повелительное наклонение", "Читай! Скажите! Давайте!", listOf(
            P("Take the они form without its ending: after a vowel add -й (читай), after a consonant -и (скажи) or -ь (будь). Add -те for вы: читайте, скажите."),
            P("Perfective for one request: Скажите, пожалуйста. Imperfective for a habit, an invitation, and mostly after не: Не говорите ему. \"Let's\" is давай or давайте: Давай пойдём."),
            X("Помогите мне, пожалуйста.", "Help me, please."), X("Не забудь ключи.", "Don't forget the keys."))) { it.says("imperative") },

        Topic("conditional", VERBS, "Would and if", "Сослагательное наклонение: бы", "Если бы я знал", listOf(
            P("Бы with the past tense means would or would have. It has no tense of its own: Я бы пошёл can be about yesterday or tomorrow."),
            P("A real condition uses если with an ordinary tense, often the future: Если будет время, я приду. An unreal one uses бы in both halves: Если бы было время, я бы пришёл."),
            X("Я хотел бы чай.", "I would like tea."), X("Если бы я знал, я бы сказал.", "If I had known, I would have said."))) { it.says("conditional", "subjunctive") },

        Topic("participles", VERBS, "Participles", "Причастия", "Читающий, прочитавший, написанный", listOf(
            P("Participles are adjectives made from verbs, common in writing. They replace который with a verb and take the case of their noun."),
            t("Kind|Ending|Example", "Active, present|-ущий, -ящий|человек, читающий газету", "Active, past|-вший, -ший|человек, прочитавший газету", "Passive, past|-нный, -тый|прочитанная книга, закрытая дверь", "Short passive|-н, -т|Книга написана. Дверь закрыта."),
            X("Письмо, написанное вчера, лежит на столе.", "The letter written yesterday is on the table."), X("Магазин закрыт.", "The shop is closed."))) { it.says("participle") },

        Topic("gerunds", VERBS, "Verbal adverbs", "Деепричастия", "Читая, прочитав: while doing, having done", listOf(
            P("They never change and say what else the subject was doing. Imperfective -я: Читая, он улыбался (while reading). Perfective -в: Прочитав письмо, он ушёл (having read). Both verbs must have the same subject."),
            X("Гуляя по городу, мы много говорили.", "Walking around the city, we talked a lot."), X("Закрыв дверь, она села.", "Having closed the door, she sat down."))) { it.says("gerund", "verbal adverb", "adverbial participle") },

        // ---- motion ----
        Topic("go", MOTION, "Идти and ходить", "Глаголы движения", "One way now, or there and back and often", listOf(
            P("Russian has two verbs for each way of moving. One is for a single direction, now or on one occasion; the other for a habit, a round trip or moving about."),
            t("Way|One direction|Habit, there and back", "on foot|идти|ходить", "by vehicle|ехать|ездить", "running|бежать|бегать", "flying|лететь|летать", "carrying|нести|носить", "leading|вести|водить"),
            X("Сейчас я иду домой.", "I am walking home now."), X("Каждый день я хожу в школу.", "I go to school every day."), X("Вчера мы ходили в театр.", "Yesterday we went to the theatre (and came back)."))) { it.says("one-way", "multidirectional", "unidirectional", "motion verb", "verb of motion") },

        Topic("prefix-motion", MOTION, "Motion with prefixes", "Глаголы движения с приставками", "Прийти, уйти, войти, выйти", listOf(
            P("With a prefix the two verbs become an ordinary aspect pair: приходить, прийти."),
            t("Prefix|Meaning|Example", "при-|arrive|прийти, приехать", "у-|leave for good|уйти, уехать", "в-, во-|go in|войти в комнату", "вы-|go out|выйти из дома", "под-, подо-|go up to|подойти к окну", "пере-|go across|перейти улицу", "до-|get as far as|дойти до школы", "по-|set off|пойти, поехать"),
            X("Он пришёл поздно.", "He came late."), X("Она вышла из комнаты.", "She left the room."))) { it.phrases.any { p -> p.split(' ').any { w -> prefixed.matches(Ru.norm(w)) } } },

        // ---- sentences ----
        Topic("which", SENTENCE, "Who, which: который", "Который", "The man who, the book which", listOf(
            P("Который takes its gender and number from the word before it, and its case from its own half of the sentence. There is always a comma."),
            t("Example|Why", "человек, который живёт здесь|subject: nominative", "книга, которую я читаю|object: accusative", "друг, с которым я говорил|after с: instrumental", "дом, в котором мы живём|where: prepositional"),
            X("Девушка, которая сидит у окна, моя сестра.", "The girl who is sitting by the window is my sister."), X("Это фильм, о котором я говорил.", "This is the film I was talking about."))) { it.says("relative") || it.phrases.any { p -> Ru.norm(p).startsWith("котор") } },

        Topic("that-so-that", SENTENCE, "Что and чтобы", "Союзы что и чтобы", "I know that, I want you to", listOf(
            P("Что reports a fact: Я знаю, что он дома. Чтобы is for a wish or a purpose. When the two halves have different subjects the verb after чтобы is in the past form; with one subject it is the infinitive."),
            X("Я хочу, чтобы ты пришёл.", "I want you to come."), X("Он пришёл, чтобы помочь.", "He came to help."), X("Она сказала, что занята.", "She said that she was busy."))) { it.phrases.any { p -> Ru.norm(p) in setOf("что", "чтобы") } && it.says("conjunction", "clause") },

        Topic("joining", SENTENCE, "Joining words", "Союзы", "И, а, но, потому что, поэтому, когда", listOf(
            t("Word|Use", "и|and, more of the same", "а|and, but: a contrast", "но|but: against what you expect", "потому что|because", "поэтому|so, that is why", "когда|when", "если|if", "хотя|although", "зато|but on the other hand"),
            P("А compares, но objects: Я читаю, а он спит. Я устал, но работаю."),
            X("Он не пришёл, потому что был занят.", "He didn't come because he was busy."), X("Когда я пришёл, она читала.", "When I came, she was reading."))) { it.says("conjunction") },

        Topic("no", SENTENCE, "Saying no", "Отрицание", "Не, нет, никто не, ничего не", listOf(
            P("Не stands right before what it denies. With никто, ничего, никогда, нигде the verb still needs не: Никто не знает. Я ничего не вижу."),
            P("A preposition splits these words: ни о чём, ни с кем, ни у кого."),
            X("Он никогда не опаздывает.", "He is never late."), X("Я ни с кем не говорил.", "I didn't talk to anyone."))) { it.says("negative pronoun", "negation", "double negat", "negative adverb") || it.phrases.any { p -> Ru.norm(p).let { it == "ничего" || it == "никто" || it == "никогда" || it == "ничто" } } },

        Topic("some-any", SENTENCE, "Something, anything", "Кто-то и кто-нибудь", "-то, -нибудь and кое-", listOf(
            P("-то: a particular one, but I don't know or say which. Кто-то звонил. -нибудь: any at all, in questions, requests and about the future. Кто-нибудь звонил? Кое-что: something I do know."),
            X("Кто-то стоит у двери.", "Someone is standing at the door."), X("Расскажи что-нибудь.", "Tell me something."))) { it.phrases.any { p -> Ru.norm(p).let { "-то" in it || "-нибудь" in it || it.startsWith("кое-") } } },

        Topic("time", SENTENCE, "Time and dates", "Время", "В пять часов, в среду, в мае, через час", listOf(
            t("When|How|Example", "hour|в + accusative|в два часа, в пять часов", "day|в + accusative|в среду, в субботу", "month, year|в + prepositional|в мае, в этом году", "week|на + prepositional|на этой неделе", "date|genitive|пятого мая", "in some time|через + accusative|через час, через неделю", "ago|назад|час назад, год назад", "part of the day|instrumental|утром, днём, вечером, ночью"),
            X("Мы встретимся в субботу вечером.", "We will meet on Saturday evening."), X("Она приехала два года назад.", "She came two years ago."))) { it.says("time adverb", "time expression", "expressing time") },

        Topic("adverbs", SENTENCE, "Adverbs", "Наречия", "Хорошо, быстро, здесь, домой", listOf(
            P("From an adjective, -ый becomes -о: быстрый, быстро; хороший, хорошо. They never change."),
            t("Где?|Куда?|Откуда?", "здесь|сюда|отсюда", "там|туда|оттуда", "дома|домой|из дома", "внизу|вниз|снизу"),
            X("Он хорошо говорит по-русски.", "He speaks Russian well."), X("Иди сюда.", "Come here."))) { it.leads("adverb") || it.says("directional adverb") },
    )

    private val prefixed = Regex("""(при|у|во|в|вы|подо|под|пере|до|ото|от|про|по|за)(шел|шла|шли|шло|йти|йду|йдет|йдут|йдем|ходит|ходил|ходила|ходили|ходить|ехал|ехала|ехали|ехать|едет|едут|езжает|езжал)""")
    private fun second(n: GrammarNote) = n.says("2nd conj", "second conj") || n.phrases.any { p -> p.split(' ').any { w -> Ru.norm(w).let { it.endsWith("ит") || it.endsWith("ишь") || it.endsWith("ят") || it.endsWith("им") } && !n.says("1st conj", "first conj") } }
}
