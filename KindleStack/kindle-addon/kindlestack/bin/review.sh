#!/bin/sh
# Opens the e-ink flashcard review page in the Kindle's built-in browser.
. "$(dirname "$0")/common.sh"
lipc-set-prop com.lab126.browser open "$SERVER/review?token=$TOKEN" 2>/dev/null \
  || lipc-set-prop com.lab126.appmgrd start "app://com.lab126.browser?view=$SERVER/review?token=$TOKEN"
