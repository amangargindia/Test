# Focus 1.32.0: Russian

Rus Reader is now in Focus. Tap the project's name on Home and choose **Russian**.

- **First start:** if Kindle sync is set up in Focus, words and stories arrive by themselves. If not, tap Unlock and type
  the PIN of the Rus Reader website once.
- **Five tabs:** Today, Stories, Cards, Words, Grammar. The name at the top leads back to your other projects; Back does
  too. Focus opens on Russian again if you left it there.
- **One set of words:** Kindle, website and phone share stories, words and cards. An answer given here counts there.
- **Reading:** tap a word for its meaning, hold it to look without changing it, swipe to turn the page. Letters, page
  colour, margins and page or scroll are under the letters button.
- **Grammar** is new: 43 topics with lessons, and exercises made from the stories you have read.
- **A running focus session** stays in reach at the top.

Everything else, and how to take it out again: `RUSSIAN_PROJECT.md`.

It is built on 1.31.0 (`RELEASE_1_31.md`) and installs over it and everything before it; the database is the same (17), so
1.31.0 can also be put back. **Do not install it over the other build called 1.31.0** (pull request #6): that one has a
newer database, which this version cannot open. Your data would be safe, but Focus would not start until that build is
installed again.

# 1.32.1: Russian, tested hard and better connected

**New**
- The project switcher shows what waits in Russian today.
- Share a Russian text to Focus, or select a word in any app and choose **Russian**: read it as a story, or look it up.
- Hold Focus's icon: "Russian cards" and "Read Russian".
- An example on a word or grammar page opens the story at that sentence. Your reading place stays where it was.
- Left open overnight, Russian shows the new day's cards by itself. Coming back to it syncs.

**Put right**
- A Known word you forgot was shown as Learning although all ten places were taken; the website had kept it Known.
- Forgotten times and ease of Ignored and New words were lost.
- Some pages did not show a change at once, and a closed page could open again half way.
- Undo could be offered for an answer that had already reached the cloud.
- Reading aloud now stops for a call and when headphones are pulled out, and no longer falls silent on a very long text.

**On the website and the Kindle (plugin 0.14.2, already live):** when changes from the Kindle or phone were applied some
days late, the second change of the same word could be skipped. All of them are kept now.

It includes the newest 1.31.0 (new day overnight, damaged database, full phone). The database is still 17, and what is
said above about installing holds.
