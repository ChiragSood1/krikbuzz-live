# Concept D · Live match hub

The approved desktop and mobile Google Stitch exports supersede the previous Match Edition visual guide. Their illustrative players, odds, timestamps, speeds and votes are excluded. The original export stays outside version control.

The sticky 56 px header and scoreboard share a 1,280 px outer container. At 1,440 px, 24 px insets leave a 1,232 px scoreboard. The desktop grid divides into 712 px and 504 px columns with a 16 px gutter. At 390 px the two 16 px insets leave 358 px. Below 1,024 px, the section switcher and bottom navigation read the same URL fragment. Desktop and mobile links open dedicated views with browser history. A compact score links back to Live from each secondary view. One useMatch subscription owns the delivery stream throughout. Ask and chat keep their drafts while switching tabs.

| Where | Interaction |
|---|---|
| Live | Tap a delivery for details. Use History on mobile to expand the latest three into the full current innings and previous overs. AI Key filters by real highlights from completed innings. |
| Box / Scorecard | Switch innings in the full scorecard or select Current players. Expand Match Analytics for delivery evidence and the wicket timeline. |
| Predict | Select a run range, then lock it. The selection belongs to that game, innings and over. Exact, adjacent and opposite earn 10, 3 and 0. Fan Battle compares team supporters. |
| Ranks | View the leaderboard and your private prediction history when signed in. |
| Live chat | Open the floating panel anywhere. Escape inside the panel minimizes it. Close leaves a launcher icon. |
| Account | Tap the name or initials for achievements and alerts. Use the adjacent exit control to sign out. |

The analytics split represents runs from boundaries versus all other runs. During the chase, the bar chart shows the completed first innings and the rolling six-attempt line shows the current innings. The partnership chart uses runs off the bat, with extras left as the neutral remainder. Over details include extras. The initial Ask context is a live calculation from the scorecard. Only a submitted question calls the assistant.

Typography is bundled locally. Red Hat Text is used for headings, Radio Canada Big for body and controls and Source Code Pro for statistics. Material Symbols Outlined is an Apache-licensed subset. To add a glyph, update the names in scripts/subset-symbols.py and regenerate with fontTools and Brotli. The PWA build hashes the HTML, scripts, CSS, fonts, icons and manifest. Existing clients activate the new worker after old tabs close. Reopen online once to cache the new shell. IndexedDB scores remain intact.
