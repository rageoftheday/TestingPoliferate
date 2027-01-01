# Play with friends (multiplayer)

Proliferate lets friends play one game together with no paid game servers:

- **Host and invite.** One player's PC hosts. Forge runs the whole game there, exactly as in a game against the AI.
  Friends join with a short room code, pick a deck from their own Proliferate, and press Ready. Seats nobody takes get an
  AI.
- **Home network** (stage 1). Friends on the same Wi-Fi or router type the host's address, for example
  `192.168.1.20:7780/K7QP4M`. Nothing leaves the house.
- **Online** (stage 2). Friends anywhere type just the code, `K7QP4M`. Both sides connect *out* to a tiny relay that
  passes messages between them, so nobody has to forward ports. The relay is a single Java file that you can run on
  a free or cheap server (see "Running the relay" below). With no relay set up, online codes are simply off and the
  app says so.

Where things are:

| Part | File |
|---|---|
| Host side: room, lobby, guest gate, home-network listener, relay link, the friend's seat connection | `bridge/src/mtgar/bridge/OnlineHost.java` |
| Several human seats in one game (seat tokens, waiting for friends) | `AppServer.java` (`startOnline`, `GameSession`), `WebSocketServer.java` |
| Hidden information per seat (face-down cards) | `ViewJson.java` (`faceDownLooks`) |
| Card numbers per seat that give nothing away (0.3.6) | `Ids.java` |
| The screen: Set up a table / Codes and Wi-Fi / Online rooms | `bridge/web/app/views/online.js`, `online.css`, nav entry in `shell.js` and `index.html` |
| Lobby protocol for the guest (also used by the plain-browser page) | `bridge/web/app/common/lobby.js` |
| A friend without Proliferate, on the home network | `bridge/web/app/join.html` (served by the host at `http://<host>:7780/r/<CODE>`) |
| The relay | `tools/relay/Relay.java`; the one that comes with the app also serves the join page at `https://<relay>/<CODE>` |
| Internet play without a relay: the router forwards the friends' port (UPnP / NAT-PMP) | `bridge/src/mtgar/bridge/Upnp.java` (R16 upnp, see "Internet play without a relay (UPnP)") |
| Relay address | `release.properties` `relay=`, or Play with friends > Online rooms |
| Games on your Wi-Fi (LAN discovery) | `bridge/src/mtgar/bridge/LanDiscovery.java` (R22 p2p, see "Phones and PCs together") |

## How a game goes

1. **Host:** Play with friends > More options > Set up a table. Pick the format, your deck and the seats (Friend or AI, up to 6 players),
   where friends may join from (home network and/or online), and press **Open the room**. The screen shows the room
   code, the home-network address (with a Copy button and the plain-browser link) and, with a relay, the online code.
2. **Friends:** paste the link on the first page, or Play with friends > More options > Codes and Wi-Fi. Type the code (online) or the address (home network) and press Join.
   Pick one of your decks and press **Use this deck**: the list goes to the host's Proliferate, which checks it with
   Forge (unknown cards are refused; a deck that breaks the format's rules is marked, or refused when the host chose
   "Only format-legal decks"). Press **I'm ready**.
3. The lobby shows every seat: who joined, their deck and commander, ready or not, home network or online. There is a
   small chat with quick phrases (Good game, One sec, Your turn ...). The host can remove a player. Both sides check
   they run compatible versions: a friend whose Proliferate speaks another lobby protocol is told to update ("Your
   Proliferate (0.2.0) is older than your host's (0.2.1)... Update Proliferate, then join again", or "Ask your host to
   update"); a different app version with the same protocol only shows a note.
4. **Host:** press **Start the game**. Friends who are not ready can be left out (an AI takes their seat). Every table
   opens: the host's on its own PC, each friend's in their own Proliferate, connected to the host's game.
5. In the game each player sees only their own hand, their own library looks and the face-down cards they control.
   The game waits for whoever has to decide; the others are told whose turn it is to decide (`waitingFor`).
   The opening hands are chosen by everybody at the same time ("The opening hands" below).
6. A friend whose connection drops reconnects by itself (home network or relay); a reloaded page goes back to the
   lobby and then to its table. Whoever is away longer than **3 minutes** has the AI play for them until
   they are back (the host too), so one lost player cannot stall the game for good. A friend who never connects after the start is treated the same way (the game starts after
   one minute without them). A friend who stays connected but stops answering: every table counts up "Waiting for
   Bob… 2:31"; after 2 minutes the host's table adds that the host can remove an idle player, and the host's lobby
   (Play with friends) shows "Idle 2:31" and a Remove button during the game: the seat concedes, the friend's table
   says "The host removed you from the game", and that seat token never joins again. Rematch: the host's table starts
   the next game for everybody (friends keep their decks).
   Another deck: **Back to the room** on the host's result screen (0.3.6) brings everybody back there, same code; each picks a
   deck and presses I'm ready, the host picks theirs beside Start.
7. **Host:** Close the room ends the room (and its game).

### Coming back

- **Same browser** (tab closed, Wi-Fi gone, page reloaded): the browser keeps the lobby key and the seat's ticket. A
  dropped connection and a reload go back by themselves; a closed tab shows "Go back as Gus" (one click, because a second
  friend may be using the same browser; then both names are there). 0.3.8: Join with the same name does it too when there is no new seat (`seatInstead`), and the
  app's first page has the way back. `common/lobby.js` `saveRoom`, 12 hours.
- **Another device or browser:** the host presses **Other device** at the seat (Play with friends), or **Other device?**
  in "Waiting for Gus to reconnect" at the table, and reads out the 6-letter **return code**. The friend joins the room
  there and types it. 0.3.8: when somebody who is away opens the link on another device, the host's table says so (`{"type":"wantsBack","name","seat"}`) with a
  button for the code. It works once, for 10 minutes; ten wrong ones make every return code of the room void. The old
  device is out from then on: key and ticket are new.
- **A line that dies without a goodbye** (Wi-Fi gone, a phone asleep; 0.3.6): the host asks every connection each 5 seconds
  (`{"type":"hb"}`) and gives it up after 18 seconds of silence (`FriendPulse`; in the lobby every 20 and 72 seconds). Any
  message from the friend counts as an answer. The friend's page does the same the other way: nothing heard for 25
  seconds means connect again (`common/pulse.js`); 8 seconds when the browser says that the network was gone and is back. A connection that never
  opens is given up after 15 seconds, one where nobody answers a friend who has a seat after 25 (`lobby.js`, `openwatch.js`). Only pages that said `"hb":1` are measured. The seat is kept as with
  every other lost connection.
- **The relay restarts, or the host's internet is gone for a moment:** the host's link comes back by itself (a link that was fine for 5 seconds
  at once, then after 1, 2, 4, then every 5 seconds; a link that died without a word is noticed within 20 seconds), the room keeps its code, and the
  friends' pages follow. Meanwhile nobody's 3 minutes run, for 15 minutes at most; once the link is back they start anew.
- **The host closes the window:** the browser asks first while friends are in the room or at the table
  (`/api/game/status` `friends`, `common/leaveguard.js`). Every way the app ends closes the room first, so the friends read
  "The host closed Proliferate." (or restarted, or is updating it) instead of "Reconnecting".
- **The host's PC goes to sleep:** while a friends game runs the app asks Windows (and macOS) not to sleep by itself
  (`KeepAwake.java`; the screen may turn off; closing the lid still sleeps). If it is gone anyway, the friends read that the
  host's PC doesn't answer, that the game goes on if it only sleeps and that the page keeps trying. After waking the host's link comes back
  with the same code, and whoever was away has the whole 3 minutes again.
- **The host's answer to a joining friend gets lost** (0.3.6): the page makes up a long random number for each join (`"ask"` in the
  `hello`, kept in the tab until the key is here) and sends the same one at every try, also when Join is pressed again. The host
  gives the same seat for it, and forgets the number as soon as the page has shown that it has the key. The same for a return code.
- **Before the game** a seat nobody is at any more isn't kept for ever: a friend with the same name takes it over after 4 seconds (the link opened
  in the chat app's own browser, then in the real one), and when the room is full somebody new gets it after a minute.
- Nobody else gets the seat: without the key or a return code a running game takes nobody in. The token the game itself
  knows never leaves the host's PC.

## What goes online, and when (0.3.6: in every download)

`release.properties` has two switches: `online=on|off` = online play works, `flavour=public|friends` = which updates the build takes (friends = a private
test version, `tools/package-app.ps1 -Friends`). Every PC and Mac build has `online=on`.

| When | What opens |
|---|---|
| The app's server starts | nothing of Play with friends (test: `onlineOnQuietAtStart`) |
| A window is open in front, on any page | after 10 to 40 seconds a line to the relay that only listens for open tables (`/opentables`): no name, no key, no friend code, nothing stored. Not with *Tell me when someone needs players* switched off, not in the light phone app, and not while the friends line below is there. It ends ten minutes after the last window went out of sight |
| ... and somebody is in your friends list (or you asked somebody) | the friends line to the relay, so that friends see you and can invite you. Empty list = no friends line |
| Play with friends is opened | the friends line, for as long as the page is open and 90 seconds more |
| Codes and Wi-Fi | a question to the home network every 3 seconds: "Games on your Wi-Fi" |
| You open a table | Online: a line to the relay. Home network (on unless you switch it off): port 7780 for friends, UDP 7781 for the Wi-Fi list. Both close with the table |
| "Let friends join over the internet" (off unless you switch it on) | a question to your router for one port |

**Windows Firewall** can ask when something listens for other computers: that is the first table with Home network or "over the internet" on. The app's own ports
listen on this PC only (127.0.0.1). Playing online needs no permission there: "Cancel" costs only the friends in the same house and the way through the router.

## Friends list and open tables (0.3.6)

**Play with friends** has one first page: **Play with friends / Make a link**, **Host a game**, **Join a game**, and one box for a link or a code. All the rest is behind **More options**:
**Friends list**, **All open tables**, **Set up a table**, **Codes and Wi-Fi**. In the code these are `friends` (first page), `people`, `find`, `host` and `join`. Without online rooms (no relay) Set up a table is first.

| Part | Where |
|---|---|
| The list, the key, the line to the relay | `Friends.java` (in the app's data folder: `friends/key`, `friends/friends.json`) |
| Seats promised to somebody, the door, block, what strangers see | `OnlineHost.java` |
| The two tabs, the host's door, "Add friend" and "Block" beside people | `views/friends.js`, drawn by `views/online.js` |
| Said on every page: invites, requests, somebody at your door | `common/friendnews.js`, from `people` in `/api/status` |
| Said while another window is in front: somebody asks or joins, the table is full, the answer to your request, the game starts | `common/awaynote.js` (one soft sound, not with "Silent when Proliferate is in the background" unless the player ticked the choice; the window's title; a message of the computer only after a click on "Tell me when someone joins"; also in `join.html` and `seek.html`), `common/joinnotes.js` (what is news; a worker's clock keeps asking while the page is hidden) |
| The relay's side | not part of this repository; the names' rules are in `CleanNames.java` |

- **Who you are** is a P-256 key the app makes the first time. It never leaves the PC. The friend code (12 letters) is a fingerprint of its public half. At the relay, and
  in a room, the app signs a fresh question; a friend code that is only claimed counts for nothing.
- **Friends**: both have to say yes. A request waits in the app that made it until the other one is there. "No thanks" is said once; asked again, nothing is said back.
- **Invite** opens a table with the deck and the few choices on the page if none is open, waits for its link, and sends the invite. It needs the room's own key, so nobody can
  try out room codes with it.
- **Open tables**: "Anyone" puts the table on the list under All open tables (newest first, friends on top, at most three for each internet address). Who asks waits until the host
  says yes; then a seat is promised for one minute. Somebody with the *link* of such a table waits for the host's yes too (`{"type":"waiting"}` in the guest protocol); friends come in at once.
- **Among strangers** own deck names are not shown, there is no voice room, and what was said before is gone. People can type; the host's app reads every line first (*Typed chat among strangers*, below).
- **Block** takes the person out of the list and the room, on a new code. They are not told.
- A host whose PC falls asleep leaves the list after about two minutes; one who closes the table at once.

### The way to a game: first page, table, guest (0.3.6)

- **First page** (`views/friends.js friendsTab`): name and deck, then *Play with friends* (**Make a link**, and up to three friends who are there), *Host a game*, *Join a game* (who hosts right now), and the box for a link or a code. Friend codes and blocked people are under
  More options > Friends list (`peopleTab`). Without a deck chosen it is the newest one of mine, else "A ready-made deck" (settled to a named one when the table opens).
- **A new table for friends copies its link by itself** (`copyDue`, `copyLink`) and says so. If the browser says no, the gold button is there; if that fails too, the link is marked for Ctrl+C. An invite from the list copies nothing.
- **One line says what is next** (`stepOf` in `views/online.js`), and only the button of that step is gold. An empty seat: the button reads "Start with an AI", with a line below the seats; no question any more. Friends who are here and not ready are still asked about.
- Room code, Wi-Fi, QR, Tailscale and router are under "Other ways to join" (opens by itself while the online rooms can't be reached), who can join, house rules and my deck under "Table options", mute, block, remove and "Other device" under the three dots in a person's row.
- An explanation goes away once the person has done it (`opts.did`: link, find, join).
- **After a game**: one line "Add Pia as a friend" for app players who are not in the list yet (`online.played` in sessionStorage; in the room, and on the first page for the last one).
- **The link asks one thing first** (`common/ownapp.js`, in `join.html` and `seek.html`): *Open in Proliferate* or *Play in this browser*. What worked is remembered (`join.way` in the
  browser, at the relay's address): the app is opened at once the next time, with the browser beside it; the browser goes straight to the name, with a small way back. Phones: the browser at once.
- **Guest in the app**: Join (the code is filled in), then "I'm ready": the deck of the last time goes in by itself. Another one from the list, **See the decks** (as cards) or **Paste a list** (`common/deckchoose.js`).
- **Guest in a browser** (`join.html`): name, Join, "I'm ready". A ready-made deck comes by itself, once; another one or an own list is below the button, and a pasted list goes in by itself.

### The seats of the open room (0.3.6)

The host's page is one list of seats, the same before and after "Make a link" (`tableRow`/`paintRows` in views/online.js). In the open room every
change goes to `POST /api/online/seat` (`OnlineHost.seat`): `{add, kind}`, or `{sid, ...}` with `remove`, `keep`, `kind:"ai"` (`deck`, `style`,
`instead`: the guest it is about, `gone`: only if they are still away), `kind:"friend"`, or `deck`/`style` of an AI. `POST /api/online/host` without
`seats` leaves the seats as they are. Rules: a guest keeps the seat (`SeatPlan.guest`), whatever changes around it; nobody else's "I'm ready" is
touched; a seat somebody has just taken is refused instead of changed. A seat remembers who left it (`left`): with their key, their friend code or
(friends only) their name they get it back while it is free. If an AI has it and no other seat is free they wait at the door (`Visitor.seat`) and the
host is asked in that seat's row. The host's view adds `sid`, `spec`, `how`, `away`; everybody's view adds `left` and `style`. The relay knows
nothing of this.

How an AI plays is shown in words a newcomer knows (`styleWord` in common/lobby.js): Default = Balanced, Cautious = Careful, Reckless = Aggressive. A deck
a friend offered stays with the AI when that friend leaves. Pages and apps without any of this (0.3.5, the page of December 24) join, get ready and play
in such a room; only the words while somebody waits for an old seat need the new `join.html` (the old page goes on saying "Connecting…").


**On a phone** (0.3.6: phones are not announced yet) `join.html` and `seek.html` have one line before the name, "Best on a computer for now…", with "Send
myself the link" (`common/phonenote.js`; a phone = a finger and a short side up to 600 px, so no tablet and no narrow window). It stops nobody. The hello
says `phone:true`, and only the host's view of that seat has it ("On a phone").

### Look for players on Discord (0.3.6)

A host who picks **Anyone** can also look for players in one channel of the Proliferate Discord, for 5, 10 or 20 minutes. One message goes there: name, bracket (or format), free seats, whether the
table talks on Discord (with its voice room), a link to ask, and Discord's own countdown. It follows the free seats and goes away when the time is up, the table is full, the game starts, the host stops
or closes the room, or the host's app or room has been away for half a minute. A table for friends is never written anywhere.

- The relay writes, through one webhook that is a secret of the Worker. Without it the relay says nothing about this in its `ready`, and the app shows nothing of it.
- **The link** `https://<relay>/t/<16 letters>` opens `seek.html`: who is looking, a name, **Ask to join**. It is a number of its own for each search and opens nothing by itself: whoever comes with it
  asks the host like somebody from Join a game. The room's code goes out only with the host's yes (then `seek.html` goes on to `join.html` with the pass). Afterwards the link says that the table is not looking any more.
- A browser has no friends key, so the page makes one for this visit; the host reads "from a web browser" and has no "Add friend" or "Block" for that person, only "No" and "Remove".
- With the app: **Open in Proliferate** (`proliferate://table/<16 letters>`, `JoinLink.java`), or the link pasted under Join. The app shows the table on the first page; the person presses Ask to join. The phone app does not take this link yet: there the browser page is used.
- "We talk on Discord" gives the table its voice room although strangers sit there (`Room.voice`). The chat stays filtered (`TableChat`).
- Limits (relay): one message for each table, a minute between two, ten an hour and three at a time for each internet address, 40 in all, 15 new or changed ones a minute.
- `/api/online/friends/seek {on, minutes, talk}` and `peek {table}`; `POST /api/online/host` takes `"seek":{"on":true,"minutes":10,"talk":false}`. The list view has `seek {where, talk, on, up, left, why, wait}` and `link`.


### Somebody needs players (the card in the menus)

"Smiles is looking for 2 more players / Bracket 4 / Join, Not now": for people who are in the menus and free, and only after they switched on **Tell me when a game opens** (*Join a game*, or Settings; `openGames` in `app.settings`, off by default since Dec 29, 2026). Off: no card, no number, and nothing is asked from the relay for it.
The switch's click also brings the browser's own question about messages. Allowed: while no Proliferate window is in front, one silent message of the computer takes the card's place, under the same rules (it uses up the same half hour). Refused: the card only, said in one line. "Also when Proliferate is closed" leads to the tag "Looking to play" on Discord, which is independent of the app (`TAG_MESSAGE` in `opentable.js` = the number of the pinned message). `common/opentable.js` has the rules and the card, `OpenTables.java` the line.

- **When**: the table has been known here for 30 seconds and has a free seat when the card is drawn; my format and room protocol; its bracket is mine or one beside it (deck of the last time in Play with friends; not known = any).
  At most one card in half an hour, whatever window shows it. Never the same table twice, never the same host's name twice in two hours (closing and opening a table brings no second card), never one's own table or a blocked person's.
- **Never** in a game (also one left running), at Play with friends, in the Deck Lab or a tournament, during a deck test, over a dialog or the tour, while typing, while hosting, seated or asking.
- **Join** opens Play with friends and asks at that table like *Ask to join* there, with the deck of the last time (`#/online?ask=<table>`); a deck above the table brings the question it always brought. **Not now**: no card, number or line for two hours.
  **X, Esc or nothing**: gone after 15 seconds (it waits under the pointer or the keyboard); the quiet number at Play with friends stays while such tables are open. No sound, no focus; a screen reader hears it once, politely.
- **Start with the AI if nobody comes** (a tick at *Host a game*, off by default): three minutes after the table opened, once for each table, the game of *Play the AI while you wait* starts by itself if nobody asks, is invited or on the way. The table stays open. *Just wait* on the table calls it off.
- **The host** reads one line at the own table: "People who asked for it are told, here and on Discord", with *Keep it off Discord* (the message there goes, the table stays open); without Discord "... are told, here in Proliferate."
- **After an own game** against the AI: one line on the result screen.
- The card lies in the free space under the menu, on nothing; a little tighter where that is needed. No free space there (a low or narrow window, a phone): no card, only the number. The menu does not move for the number.
- A seat taken in another window of the same browser counts too: that window notes it in the browser's storage at least once a minute (`online.seated`).

Why a line that only listens, and not a question every few minutes: on Cloudflare's free plan each question is a request to the Worker even if its answer is cached (100,000 a day for the Worker, and as many for the object, shared with every game).

| People in the menus at once, all day long | a small GET every 5 minutes | every 2 minutes | a listening line, opened twice an hour | once an hour |
|---|---|---|---|---|
| 200 | 57,600 | 144,000 | 9,600 | 4,800 |
| 1,000 | 288,000 | 720,000 | 48,000 | 24,000 |

A line costs one request to the Worker and one to the object when it opens. What the relay sends is free, "P" is answered without waking the object and is not billed, and the object sleeps meanwhile. (The table takes that many people around the clock; an evening's peak lasts a few hours.)
So the app opens a line rarely: 10 to 40 seconds after a window is there, kept while a window is in sight, and after a failure again in about 5, 10, 20, 40, then every 60 minutes, spread out. It says nothing about failures and doesn't ask why: a relay without `/opentables` (404), a full one and none at all are the same.
An app before this feature never asks. With an older relay, people whose friends line is there get the card all the same (the list of *Join a game* comes on it); the others get none.

Whom a player blocked is known to their app only. So each table on this line has `by`, eight letters of SHA-256(table's number + host's friend code): the app that knows the code can leave the table out, the code itself can't be read from it. The other way round a blocked person can see on this line that the table is there (as anybody can with a new key); asking there brings "gone".


### A game while the table is open
A game against the AI (Practice and Watch too) can run while the room waits: `AppServer.start` leaves the room alone, and `OnlineHost.syncTable` keeps the table listed until the room's own game runs. `common/waitgame.js` has the rules (`step`, no page in it) and the line; `common/game.js` puts it on every game of this computer.
- **The line** has a row of its own under the table's top bar, from the first moment, so nothing lies under it and nothing moves when somebody asks: "Your table is open. Nobody has asked yet." (dim), then "Bob wants to join with Krenko, Mob Boss, Bracket 2. Starting ends this AI game." with *Start with Bob* and *Not now*. On the result screen it stands under the numbers. A question of the game (play or draw, the opening hand) opens under it, so its buttons stay in reach.
- **The waiting page** (Host a game, nobody sits there yet) has *Play the AI while you wait* (`views/friends.js ownPlay`): a normal game with the table's deck, number of players and bracket. Leaving the game leads back there, with *Back to your game*. Starting the table's game at once is under *Change seats, decks or rules*.
- ***Start with Bob*** lets him in; the AI game goes on until he is ready, then the line counts five seconds and the table's game starts by itself (`/api/online/start`, never forced: the server refuses while somebody is not ready). *Wait* stops the count for good, then there is *Start now*. If the start fails, the AI game is still there.
  It counts only in a window that is in sight; a minute unseen, and it waits for *Start now*. Who asks meanwhile comes first (*Add Kim*), and everybody let in is waited for. People who came with a link or an invite start the count only when every seat is taken, else the host has *Start now*.
- **The AI game ends** when the table's game starts, there is no way back to it. It is not in the records (`ValuePack.recordGame`: stopped while you were still in it), and its "ended" is not shown (`table.js leaving`).
- **A low window** (under 700 px) has a small button in the top bar with the number of people who ask, in the place of the click counter; **a phone** has it first in the menu behind the dots, which get a gold dot. Pressed, the line comes under the bar. While it counts, the line comes by itself, with *Wait*.
- **Never** in the room's own game or at a friend's table, without an open seat, during a deck test, or in a window whose game another one plays.
- No sound and no focus: a click on it leaves the keyboard with the game. While another window is in front the title says who asks, and "Tell me when somebody asks" brings its message and sound if it is ticked (`joinnotes.js inGame`).

### Host a game, Join a game

Nothing hosts or asks by itself. `common/findgame.js` has the rules and the ready sentences (no page in it), `views/friends.js` draws it.

- **Host a game**: one row *What bracket do you want to play?*, Any or Bracket 1 to 5 with its plain word; it starts at the bracket of the chosen deck. Players 2 to 4. The table is on the open list at once, and on
  Discord too while the tick box is on (`findPost` in `app.online`; only where the relay offers it, for 10 minutes). Constructed is under *Change* and has no bracket. The page waits there until somebody
  sits down; a reloaded page goes on (`sessionStorage online.waiting`).
- **Join a game**: up to four open tables, those that fit my deck first (`sortTables`), the rest under *All open tables*. The list is asked for while the page is open.
- **Brackets** are an estimate by rules (`BracketAnalyzer`), so the page says "looks like". A table asks for *at most* that bracket. Asking with a stronger deck brings a line first, with up to three own decks
  that fit (or one ready-made), and *Ask anyway*. A weaker deck is never a warning.
- **At the door** the host reads name, commander and bracket. The knock carries only these two (`OnlineHost.announced`), never the list. A commander's name is shown only if a card has it (`Friends.deckOf`), so no
  words travel that way. Above the table: "above your table", and Let in is not gold.
- **Ready sentences**: only a number travels, the relay takes no others: a host three at most to one person, the other side one answer to each. While they wait they can pick another deck; the host's row follows at once.
- **At the table** the host's app works out the bracket itself from the deck that really came, also for browser guests ("Bracket unknown" until then). Stronger than the table: the same words in that seat's row, with
  what they had said. Nobody is put out by the app.
- **The table goes on** after somebody was let in: above the seats stands "Your table is still open. 2 seats left.", and whoever asks next stands in that very place (same height, nothing moves), with the same row as on
  the first page (`doorHtml`). The head says format and bracket. Both are gone when the table is full, started, or for friends only (`stillOpen` in `views/online.js`).
- **Friends on the first page**: the card *Play with friends* shows up to four (online, in a game, not online), *Invite* beside those online, *Add a friend* and *All friends* (the friends list, with Remove and Block).
- **At my table** (*Invite a friend*): at most three friends who are there, as the same short rows; who is invited is always among them; the rest under *All friends*. Below them the chat, then *Other ways to join* and *Table options*, so that on 1366x700 the ready phrases are seen without scrolling. Once somebody sits there *Look for more players on Discord* is one line that opens.
- **Player or friend**: at a table that anybody can join the pages say *Player* (`online.js guests`, `lobby.js seatLine(s, anyone)`; who joins knows it from the lobby's `quick`), at one with only a link *Friend*.
- **An invited friend comes in without asking**, also at an open table. There a seat is **kept** for each open invite (`OnlineHost.kept`, `Friends.invited`): `free` counts without it, the relay gets it as `hold`, and nobody from
  the list or with the link gets that seat. It is free again with "no thanks", *Take it back* (`friends/uninvite {id}`), when their app goes, a minute after a yes without coming, or after ten minutes. A table for friends only keeps none: first come.
- **The invite says what for** (`bracket`, `people`; the relay passes them on, an older one drops them): "Smiles invites you: Bracket 2, 2 seats free" with *Join* and *No thanks* on every page. With a deck above that the same
  line comes before joining as before asking.
- **Older apps and relays**: a table also says `power` (Bracket 1 and 2 = 1, 3 and 4 = 2, 5 = 3), and a table without `bracket` is read as "Casual decks" (up to 2), "Strong decks" (4), "No limits". A relay without
  these parts drops them: the host then reads "Bracket unknown" and has no Message button (`words` is missing).



Routes (127.0.0.1 only): `GET /api/online/friends` (what the page shows) and `POST /api/online/friends/<what>`: `open {name, relay, here}`, `add {code}`, `accept|refuse|remove {id}`,
`forget|unblock {code}`, `block {id | code, name | guest}`, `invite {id}`, `answer {id, ok}`, `look {on}`, `knock {table, deck}`, `deck {deck}` (another one while the host decides), `say {id, n}` (host) or `say {n}` (who asks), `unknock`, `let {id, ok}`, `state {playing}`, `seen`,
`proof {room, ask}` (for the hello of a room we join). `POST /api/online/host` takes `open` and `bracket` (0 any, 1 to 5); without them the table stays as it is.


## Any device

A PC or Mac hosts; a PC, a Mac or a plain browser joins.

- **Games on your Wi-Fi.** While a room is open with **Home network** on, the host answers a small question on the local
  network (`LanDiscovery.java`). Play with friends > Join lists every such game under "Games on your Wi-Fi" (asked every
  3 s while the Join form is on screen): host name, format, seats open, the invite; **Join** fills in the invite and
  joins. The host screen says "Friends on your Wi-Fi see this game under ... Games on your Wi-Fi". A plain browser can't
  ask (browsers have no UDP); it still uses the link / QR code.
  - Question: UDP to `239.255.77.81:7781` (multicast, TTL 1), each network's broadcast address, `255.255.255.255` and
    127.0.0.1, text `proliferate-find/1` padded to 64 bytes. Answer (unicast to the asker): `proliferate-room/1` + a
    JSON line `{"name","code","port","app","protocol","format","open","started"}` (+ `"address"` when the friends' port
    listens on one address only). Nothing else: no deck, no other players.
  - Only while hosting with Home network on; only to private / link-local / loopback IPv4 askers; one answer per asking
    socket every 2 s, at most 120 answers a minute per address and 600 in all; answers from outside the LAN are ignored.
    Several Proliferates on one computer share the port (SO_REUSEADDR). `-Dproliferate.discoveryPort` changes the port
    (tests). If the port can't open, the room works as before (`lan.discovery: "error"`, a log line) and friends type
    the invite.
  - The host's own room is left out of its own list.
- **The link that opens the app (computers, 0.3.6).** An online room's join page has **Open in Proliferate** and, just as big, **Play in this
  browser**: `proliferate://join/<CODE>`. `JoinLink.java` takes the six letters of a room code from it and nothing else (exactly one
  argument, the whole address must fit); anything else counts as a click on the icon. The app opens on Play with friends > Join
  with the code filled in (`#/online?join=<CODE>`); the person presses Join. If the app runs, its launcher opens one more window there
  and ends (no second server). Not on a home network's page: that game needs the host's address, which a link may not bring.
  - No browser tells a page whether an app took the address. The page asks through a hidden frame (an unknown address then shows
    no error page) and, if it kept the focus for 3 s, says that nothing opened, with the browser and the copied link.
  - Who registers it: the **Store** package's manifest (`tools/package-store.ps1`); the **Mac** app's `Info.plist`; the **zip** itself,
    for this Windows user only (`HKCU\Software\Classes\proliferate`), when the app starts (until 0.3.7 only once Play with friends was opened, so a friend's first link found no app). Nothing goes online for it. It leaves the
    entry of another copy of ours alone while that copy is there, and never touches another program's. Settings > Data >
    **Friends' links open Proliferate** takes the entry away, or gives it to this copy (`GET`/`POST /api/online/link`).
- **Quit closes the room.** `POST /api/app/quit` closes an open room first (friends are told "The host closed
  Proliferate."; the friends' port, discovery and any router forward end).

## Security

The app's HTTP server can read, write and delete deck files, write settings and quit the app. Friends must never reach
it. The rules:

- **The app server stays on 127.0.0.1.** It is never exposed. On top of that it now refuses requests whose `Host`
  header is not this computer (DNS rebinding) and changing requests (POST...) whose `Origin` is another site, so a web
  page in the host's browser cannot delete decks or quit the app either (`TesterServer.sameComputer`).
- **The game's own socket (127.0.0.1:7779) stays local too.** Friends never connect to it directly.
- **Friends only reach the guest endpoint**, and only while the host has a room open:
  - the home-network listener (`0.0.0.0:7780` by default; `--online-port`, `--online-bind`), opened when the room opens
    and closed when it closes, and/or
  - the host's own outgoing link to the relay.
- **Room secret = room code + seat token.** The WebSocket path must carry the room code (`/r/<CODE>` at home, `/g/<CODE>`
  at the relay) and the lobby hello must repeat it. Codes are 6 characters from a 32-letter alphabet (about a billion
  codes, from `SecureRandom`). Each friend gets a random 192-bit **seat token** in the lobby and only that token joins
  their seat; it is never shown to others. Plain joins, other seats, `newGame`, files and `/api/*` are refused.
  Tokens are compared in constant time.
- **No files and no API for guests.** The friend's messages are parsed as JSON and only the game messages for their
  own seat are forwarded, re-serialised, to the game's local socket ("What a friend may send" below). A plain browser on the home network may load the static table files (`table/`, `common/`,
  `assets/`, `join.html`, `app.css`, `online.css`) and nothing else; `/pic` answers 204 (pictures come from Scryfall
  in the friend's own browser).
- **Deck lists are checked on the host**: 32 KB, 300 lines and 250 cards at most, every card known to Forge, a commander
  in Commander, Forge's format check shown (or required with "Only format-legal decks").
- **Limits.** 64 KB per message. Per connection: 20 messages a second (bursts to 60) in the lobby, 80 a second
  (bursts to 400) at the table (a seat answers as fast as the game asks; R15), card lookups 3 a second, chat one
  a second (8 at once; the friend is told when one was not sent), deck checks one every 5 seconds (each on its own
  thread: a list full of typos keeps nobody waiting). Nothing a person does is lost: the relay slows a friend down
  before the host's limit is reached, an answer over it is asked for again, settings over it are sent together. Home network: 128 connections at most, 64 per
  address, 32 of them game/lobby sockets (a friend holds two, a reload two more for a moment, so a whole table in one
  house fits), 120 new game/lobby sockets a minute per address, 600 file requests a minute per address (a plain browser loads the
  table as ~40 separate files; R15); 10 wrong room codes block that address for 10 minutes.
- **The relay forwards and forgets.** It keeps nothing on disk, logs only room counts (no codes with addresses, no game
  messages), and has its own limits (see below).

### New code, Mute, Remove, a quick word (0.3.6)

- **New code** under the room code: the old code and link let nobody else in ("Your host made a new link for this room ..."). Whoever has
  a seat keeps it and notices nothing: their page goes on with the address it knows, for as long as they have the seat (`Room.knows`).
  Over the relay each code is a room of its own (`RelayLink.code`, `Room.oldRelays`); at most two earlier codes are in use at once,
  because the relay takes three rooms from one address.
- **Remove**: in the room (x at the name) and, for the host, at the table. With the code they could come back; New code keeps them out.
- **Mute**: in the room and at the table, for one person, only in this tab and only for you: what they say and their reminders. They don't notice.
- **Talking at the table**: the speech bubble in the top bar (under More on a phone), only there when friends play: the last lines, one text
  field (Enter sends), the ready phrases, Mute, and the voice room's link if the table has one. Who could type in the room can type during the
  game. A dot on the bubble: something new was said while the box was closed.
  A line shows for a moment in the top bar's row, never over a card or a question, and stands in the Log. Writing never plays: the field keeps
  its keys, also when a question comes up meanwhile (then only the field stays, in the top bar). Esc closes the box only, what you had written
  is there again the next time. The host checks it all: 200 characters, one line a second (bursts to 8), and among strangers what is in it.
- **Typed chat among strangers** (0.3.9, `TableChat.java`; the words in `TableWordList.java`): one switch, `TableChat.DEFAULT` ("off" = only the ready phrases, as before). While
  somebody from the open list sits at the table, or may, the host's app reads every line, in the room and in the game, the host's own too, whatever app or page it came from.
  - Not sent, the writer reads one line about it: hate, threats, telling somebody to hurt themselves, sexual harassment, links, e-mail addresses, phone numbers, Discord names and invites.
    Swear words go out with stars. Trash talk stays. Lines that are not sent are not kept and not logged.
  - Three lines of one person not sent in one game: that person has only the ready phrases at this table from then on (counted by friend code, so leaving and coming back changes nothing).
  - The host: *Only ready phrases*, for this table. Everybody: *Hide chat* (only the ready phrases are shown, remembered on this device, only at tables with strangers), and Mute as ever.
  - It only looks at whole words, so that no card name is hit.
  "Say good game" on the result.

### Undo with friends (0.3.6)

Nobody is asked, and nobody has to agree, because Undo only takes back what nobody could answer: as soon as somebody else is asked
anything, a card is drawn, something is random or shown, it is off (`UndoSupport`). So nothing can be learned by it either. The others
read what it was ("Gus took back: Cast Grizzly Bears") if all of them saw it, else only that it happened: a card played face down, or a cast
that was cancelled while it was paid for, is never named (`UndoSupport.seen`).

### What a friend reads when something fails (0.3.6)

| What happened | What it says to do |
|---|---|
| Wrong code, or the room is closed | Check the code with your host, or ask for a new link |
| The host made a new code | Ask them for the new link |
| Every seat for a friend is taken | The host reads who wants to come in and has a button **Seat for one more friend**; then press Join again |
| The game is running | A return code if you were in it, else Join again when it is over |
| Another lobby protocol | Who has to update |
| Your own internet is off | Check your Wi-Fi; it goes back by itself |
| The host's PC doesn't answer | If it only sleeps the seat is kept; if Proliferate was closed there, ask for a new link |
| The host's program fell over and was started again (0.3.8, home network) | This game is no longer there; ask for a new link (`lobby.js roomOver`; the host answers for ten minutes: `OnlineHost.markOpenRooms`) |
| The host closed the room or the app | Ask them to open a new room and send you its link |

### The opening hands

With two or more people at the table everybody gets a hand at the same moment and decides at the same time (`OpeningHands`, a `MulliganService.Table`; before 0.3.8 one after the other,
as the rules say). A Keep counts at once, a Mulligan brings the next hand at once, and the game starts when everybody has kept. A later player no longer sees whether an earlier one took a mulligan.

- The coin toss comes first. The others read who picks (`"first":true`; `"lost":true` = a rematch, the one who lost picks), and see the board, still without hands.
- Every shuffle, draw and card to the bottom happens on the game's own thread. Each open question waits on a short thread of its own (`Game-hand-N`). One lock (`Decider.hands`) is let go only
  while a question waits for its answer, so no two threads are ever inside Forge.
- Who is done reads who is still choosing (`"hand":true,"choosing":[...]`), nothing about the cards or how many mulligans.
- Leaving, conceding, a lost line and the AI taking the seat work while others choose; a game that is over ends all open questions. AI seats decide first, on the game's thread.
- One person against the AI: Forge's own order, nothing changed. Older pages get plain `mulligan` questions and work as they are.

### A friend who is slow, or gone

There is no clock and nobody loses by time (0.3.6).

- **After 30 seconds** of waiting for one person they get one quiet reminder (a sound, their question lights up), and
  everybody else has a button **Remind them** in the waiting line for another one (at most every 20 seconds).
- **After 2 minutes** the host can choose: keep waiting, **pass for them this once** (that question gets the plain
  answer: no attack, no block, no card, the hand is kept; on their own turn, the rest of it is passed too), or **let the AI play for them**.
  Nothing of this happens by itself.
- **The AI takes the seat** (`SeatAi`) when the host says so, or when somebody was gone for the 3 minutes: a friend, or the host whose page is closed (their Proliferate still runs the game). It plays that
  seat's cards from where the game stands. Who was only away has it back as soon as they look at the table again
  (same browser, or the return code on another device); if the host decided it, they press **Take my seat back**. The host can give it back too. It changes hands only where Forge asks "what do you do now?": priority, attack,
  block, opening hand. A question that is open at that moment gets its plain answer first. A person's hidden information stays with that seat.
- **The leave button** asks how, in a game with other people (`table/friends.js askLeave`): *Let the AI play for me* (`aiPlay`: at once, no time to wait for; coming back takes the seat back by itself),
  *I'll be right back* (3 minutes, as above) or *Concede*. The **host** has the same three and is told that Proliferate has to stay open: the game runs there. Their own seat can be the AI's too;
  "right back" ends with the AI on the seat after 3 minutes, for the host as for everybody (a host who had paused: the game goes on then). An older host's `welcome` has no `"aiPlay":true`: then the button asks for a second click, as before.
- Nobody concedes that way. Only the friend (or the host with **Remove**) ends a seat's game.
- The waiting line still doesn't say what somebody is asked, and in the first 30 seconds not who, unless the board shows it.

### What a friend may send

Everything else is dropped (`OnlineHost.Session`), whatever a page or a made-up client sends.

| Message | At | What happens to it, and why |
|---|---|---|
| `hello` | lobby | Room code, name, lobby key. The name is cleaned, the key gives the same seat back |
| `deck`, `ready`, `leave`, `ping` | lobby | Their own seat only. A deck is a pasted list, a precon's name or "random", never a file of the host |
| `chat` | both | 200 characters, with the friend's own name on it |
| `join` | table | Always with their own seat's token, whatever they wrote in it |
| an answer (no `type`) | table | To their own open question; Forge accepts only what it offered. The settings in it as below; parts of the wrong kind are taken out (they would throw in the middle of the host's game). At most 60 while nothing is asked |
| `resend` | table | Their own open question once more |
| `nudge` | table | A sound for the player everybody waits for, once in 20 seconds, only when the line offers it |
| `takeBack` | table | Their own seat back from the AI |
| `aiPlay` | table | The AI plays their own seat, from now on |
| `settings` | table | Their own seat's stops, "always let these resolve", End turn and Stop, a loop's Stop, holding priority, mana to keep open, how to pay, how fast they see it, how they read the stack (`OnlineHost.FRIEND_STOPS`). **Not** `pause` and `watch`: those are the host's |
| `lookup` | table | One card's text by its exact name. The search for a near name costs the host's PC a second each, so a friend gets "not found" |

Never: `newGame`, `sandbox` (practice tools), pausing, watching, other seats, files, settings of the app, `/api/*`.

### Threat model

| Who | Can | Cannot |
|---|---|---|
| A friend in the room (or anyone with the code) | Take an open seat, play their own seat, chat, send a deck list, look up cards by name | Touch the host's files or settings, use `/api/*`, see other hands, take another seat, start or restart the game, keep a seat after the host removes them (before the start) |
| Someone on the home network without the code | Connect to port 7780 and guess codes (10 tries, then 10 minutes blocked). R22 p2p: while a room is open with Home network on, ask "Games on your Wi-Fi" and get the host's display name and the room code (that is the point: one-tap join on the same Wi-Fi), then take an open seat like any friend with the code; the host sees them in the lobby and can remove them | Anything else; the port and the discovery answer are gone when no room is open. On a shared Wi-Fi (café, dorm) untick Home network and use the online code or the internet invite instead |
| A web page in the host's browser | Nothing new: the app server refuses foreign `Origin`/`Host`; the friends' port needs the code like everybody else | Delete decks, quit the app, read deck files |
| The relay operator | See that a room exists and how much traffic it has; read the game messages passing through (deck lists sent in the lobby, the friends' views of the game) | Reach the host's files or API: the relay link only carries guest traffic into the same gate |
| Someone on the internet without the code | Guess codes at the relay (20 unknown codes per 10 minutes, then 10 minutes blocked) | Reach the host's PC at all (unless "Let friends join over the internet" is on: see the next row) |
| Someone on the internet, while "Let friends join over the internet" is on (R16 upnp) | Reach the friends' port only: load the static table files (`/app/table/`, `/app/common/`, `/app/assets/`, `app.css`, `online.css`; open-source files), get 204 from `/pic` and 404 for everything else; guess room codes (10 tries, then 10 minutes blocked per address) | Reach the app server (127.0.0.1 only), `/api/*`, deck files, settings, other folders; join without the code; keep idle sockets (10 s to send a request, 30 s to say hello) |

Known limits: a friend who has the code and an open seat can join (the host sees them in the lobby and can remove them
before the start). Game messages are not end-to-end encrypted: use `wss://` (TLS) for the relay so nobody on the way
can read them, and run a relay you trust. A malicious friend's table can always concede or play badly; it cannot break
the rules, because Forge only accepts the options it offered.

### What a cheater can and can't learn (0.3.6)

A friend who reads the raw messages of their own page (the browser's developer tools are enough) learns what their table shows, and
no more: hidden cards come as `(hidden)`, without name, printing, picture, cost or text, and under a random number that is made for
this one player and changes whenever a real opponent would lose sight of the card (`Ids.java`; the rules are in PROTOCOL.md, "Card
numbers in a game with friends"). Before 0.3.6 every card kept the engine's number, dealt in deck list order: with a known deck list
that number named every face-down card.
Shuffles and dice in a game with friends come from the system's secure random numbers, so what was seen doesn't predict the next shuffle.

Not protected:
- **The host.** The game runs on the host's PC. Their page is treated like everybody else's, but the program's memory, its log and
  the saved log are theirs. Who wants to be sure plays with a host they trust.
- **Somebody reading the relay's traffic** as its owner (see above).
- **Time.** A long pause says that somebody is thinking ("Waiting for another player...").
- **What a sharp eye sees at a real table too:** which face-down creature was played when, how many cards somebody holds, that the
  card turned face down in plain sight is still that card, and that a known card is in somebody's hand after it was returned there.
- **Players talking to each other** outside the game.

## Internet play without a relay (UPnP)

R16 upnp (staged). A third way in, for friends in other houses when no relay is set up: **Let friends join over the
internet** on the host screen (Play with friends > More options > Set up a table > Where friends join from; off by default, remembered
like the other options in `localStorage["app.online"].internet`; it can also be switched on or off in the open room).

How it works (`bridge/src/mtgar/bridge/Upnp.java`, used by `OnlineHost`):

1. The room opens the same friends' listener as for the home network (`0.0.0.0:7780`), even if "Home network" is off.
2. Proliferate asks the home router to forward a TCP port to this PC, like game consoles do:
   - **UPnP IGD**: an SSDP search on the home network (`239.255.255.250:1900`, from each home-network address), the
     router's device description (only an `http://` LOCATION on the very device that answered, on a private address;
     XML read with DOCTYPEs and external entities off), then SOAP to its `WANIPConnection:2`, `WANIPConnection:1` or
     `WANPPPConnection:1` service: `GetExternalIPAddress`, then `AddPortMapping` (TCP, to this PC's address on the
     router's side, description "Proliferate friends", **lease 1 hour, renewed every 30 minutes** while the room is
     open; a router that only takes permanent mappings (error 725, or 402 on some old ones) gets lease 0).
   - The friends' port first; if the router says it is taken (718), the next four ports, then one random high port.
     A mapping that is ours from a crash (same PC, same port) is checked with `GetSpecificPortMappingEntry` and
     replaced; somebody else's mapping is never touched.
   - **NAT-PMP** (RFC 6886, UDP 5351 to the gateway) when no UPnP router answers (gateway guessed as x.y.z.1 /
     x.y.z.254 of this PC's addresses and whoever answered SSDP). PCP is not implemented.
3. The router's public address is checked first: a private (10/8, 172.16/12, 192.168/16) or shared (100.64.0.0/10,
   carrier-grade NAT) address means a forward would not help, so nothing is asked.
4. The host screen shows the **internet invite** `address:port/CODE` (with Copy) and the plain-browser link
   `http://address:port/r/CODE`. Friends paste the invite into **Join**, exactly like a home-network address: same
   `/r/<CODE>` path, same room-code gate, same seat tokens, same limits. Their seat shows "Internet".
5. The forward is removed (`DeletePortMapping`, or NAT-PMP lifetime 0) when the room closes, when the host switches it
   off, and when the app quits (a shutdown hook). A crash or a killed process leaves it until the 1-hour lease ends
   (a router that only takes permanent mappings keeps it until its next restart, or until the next room replaces it).

What the host sees (plain words, no jargon):

| Status | On screen |
|---|---|
| `opening` | Asking your router to let friends in… |
| `ready` | the invite + "Friends can join with this invite…" + "The first time, Windows may ask whether Proliferate may use the network: allow it." |
| `refused` (router said no: 606, 501...; every port taken; no public address) | Your router didn't allow it. Turn on UPnP in your router, forward port N, or use Tailscale. (Try again) |
| `noRouter` (no UPnP or NAT-PMP answer: UPnP off, or an unusual router) | Your router didn't answer, so friends can't reach this PC directly. Turn on UPnP in your router, forward port N, or use Tailscale. (Try again) |
| `shared` (public address private or 100.64.0.0/10) | Your internet provider shares your address, so friends can't reach this PC directly. Use Tailscale, or online room codes once they're available. |
| `error` (the friends' port itself could not open) | the listener's message (Try again) |

Notes:
- **Windows Firewall.** The friends' listener already exists for home-network play, so the firewall prompt ("OpenJDK
  Platform binary", the bundled `runtime\bin\java.exe`) comes the first time any room opens, not because of this switch.
  Friends from the internet arrive through the router on the home-network adapter, so the rule that matters is the one
  for the profile of the home network: "Private networks" (the usual answer) is enough **if Windows calls the home
  network Private**. If the home network is marked Public, friends from the internet (and from the house) are blocked
  until the host allows Proliferate on Public networks too, or marks the network Private (Settings > Network &
  Internet > the network > Private). The app changes no firewall settings.
- **Friends in the same house** use the home-network address; the internet invite only works from inside if the router
  supports "hairpin" connections.
- **Address changes.** Most home internet addresses change rarely, but they can; the invite is read when the room opens
  (switch off and on, or reopen the room, to read it again).
- **Double NAT** (an internet-provider modem in front of your own router): the outer box is not asked; the result is
  `shared` (private public address).

Host API: `POST /api/online/host` takes `"internet":true|false`; `POST /api/online/internet {"on":bool}` switches it
in an open room (or tries again); `GET /api/online/lobby` has `internet: {enabled, status, port, address?, invite?,
link?, error?}` (`port` = the friends' port, for the "forward port N" advice; `address` = public address:external port).
Seats in `lobby`/`hostView` may carry `"via":"internet"` (a friend whose address is not private, loopback, link-local
or Tailscale). Test hook: `PROLIFERATE_UPNP_GATEWAY=http://127.0.0.1:<port>/<path>` (loopback only) points the client at
a mock router instead of SSDP. Read-only probe of a real router: `java -cp <build>;<forge jar> mtgar.bridge.Upnp --probe`
(SSDP, description, GetExternalIPAddress, GetStatusInfo, NAT-PMP public address; never a mapping; prints the address
masked).

Listener hardening for an internet-facing port (R16 upnp): a connection must finish its request (or WebSocket handshake)
within 10 s (half-sent headers are cut: slowloris), and an open friends' socket must say `hello` or `join` within 30 s;
per-address bookkeeping is forgotten after a minute without traffic (scanners from many addresses don't grow memory).
The code-guess block (10 wrong codes = 10 minutes), the per-address limits and the connection caps apply to every
address alike.

## Protocol

### Guest endpoint

Home network: `ws://<host>:7780/r/<CODE>`. Online: `wss://<relay>/g/<CODE>`. Text frames, one JSON object each.
The first message decides what the connection is:

**Lobby** (Play with friends screen, `common/lobby.js`):

```
guest -> {"type":"hello","room":"K7QP4M","name":"Gus","key":"<lobby key from an earlier lobby message, or empty>","v":1,
          "app":"0.2.1","ask":"<this join's own random number, only without a key: 0.3.6>"}         v = lobby protocol (OnlineHost.PROTOCOL / lobby.js PROTOCOL), app = the friend's version
host  -> {"type":"lobby","room","format":"commander|constructed","strict":false,"host":"Hana","you":"<id>","name":"Gus",
          "key":"<lobby key: reconnect with it>","started":false,"protocol":1,"app":"0.2.1",
          "seats":[{"seat":1,"kind":"host","name","deck","commander","ready":true},
                   {"seat":2,"kind":"friend","name","deck","commander","ready","connected","via":"home|online","legality"?,"you"?,"inGame"?},
                   {"seat":3,"kind":"open"}, {"seat":4,"kind":"ai","name","deck":"Random precon"}],
          "chat":[{"type":"chat","from","text","at"}]}            (sent again on every change)
guest -> {"type":"deck","name":"Elves","text":"<deck list>","commanders":["..."]}   or {"type":"deck","precon":"<name>"}
         or {"type":"deck","random":true}
host  -> {"type":"deckOk","name","commander","cards","legality"?}  or  {"type":"deckError","text"}
guest -> {"type":"ready","ready":true}   {"type":"chat","text":"One sec"}   {"type":"leave"}
host  -> {"type":"start","seat":2,"name":"Gus","token":"<seat token>"}      the game started: open the table
         "back":"<return code>" in the hello (no key): the seat it stands for, on this device from now on
host  -> {"type":"refused"|"kicked"|"closed","text"}   (no reconnect; "refused" with "back":true: a return code would help)    {"type":"notice","text"}   {"type":"chat",...}
```

Versions (R15): the host refuses a hello whose `v` differs from its protocol (`refused`, text says who must update);
the friend's `lobby.js` refuses a lobby whose `protocol` differs from its own (old hosts send none = 1). Raise the
protocol on both sides together whenever a lobby or guest message changes in a way the other side would misread.

**Game** (the normal table, `table/table.js`, opened by `common/game.js mountGame(url)` with the same URL): the table
finds the seat token under `localStorage["play.token." + url]` (stored by the lobby) and sends
`{"type":"join","token":"<seat token>"}`. From then on it is the normal game protocol of `docs/PROTOCOL.md`, for this
seat only. The first join with a lobby token is a normal join (no `"rejoined"`); later joins are rejoins (newest state
and the open decision again).

### New game messages (all seats)

- `{"type":"waitingFor","name":"Bob","seat":2,"for":3}` when another human has been deciding for 3 seconds;
  `{"type":"waitingFor","name":null}` once it is answered (only if there was one before);
  0.3.6: it must not tell who holds an answer to your spell (who holds nothing is never asked). So: nothing in the first
  3 seconds, never what kind of question, and with three or more people the name only when the board shows whose move it
  is (their own turn, blocks, attacks, opening hands). Else `"name":"another player"` without a seat, and the name after
  30 seconds. A lost connection is told when it happens, not when the game would ask that player something.
  `{"type":"waitingFor","seat":2,"name":"Bob","disconnected":true,"graceLeft":172}` while the game waits for a dropped
  seat. Only in games with more than one human seat. Clients that don't know it ignore it.
  0.3.6: `"nudge":true` = this line has the button **Remind them**; `"offer":<seconds waited>` = the host may choose (host's table
  only); `"first":true` = they pick who goes first; `"hand":true,"choosing":["Bob","Pia"]` = these people still choose their opening hands (to those who are done); `"ai":true` with `disconnected` = when the time is up the AI takes the seat, nobody concedes.
- `{"type":"nudge","by":"Hana"}` or `{"type":"nudge","auto":true}`: the table waits for you.
- `{"type":"seatAi","seat":2,"name":"Bob","ai":true,"why":"away|left|host|back"}`: who plays that seat now. The same entries stand in
  the `welcome` (`"seatAi":[...]`), for somebody who comes back.
- `{"type":"passedFor"}`: the host passed for you, this once.
- `{"type":"chat","from":"Gus","text":"Good game","at":ms}`: chat, to friends' tables and lobby pages, and (0.3.6) to the host's table.
- `"talk":{"free":true,"said":[{"type":"chat",...}]}` in the `welcome` of a friends' table: may this person type here (false: only the ready
  phrases; `"open":true`: strangers sit here and every line is read first; `"phrases":true`: the host switched typing off), and what was said in the room so far (40 lines at most). `{"type":"talk","free":false}`: that changed during the game. An older page
  ignores both; with an older host the page goes by the room's `"quick"`. The room (`lobby`) says `"quick":true` among strangers, and `"typing":true|false` with it when this host takes typed
  lines there; a page that doesn't know `typing` shows the ready phrases.
- `"people":[{"seat":1,"name":"Hana"},...]` in the `welcome` of a friends' table: the people, without the AI seats (0.3.6).

### Host API (127.0.0.1 only)

| Route | |
|---|---|
| `GET /api/online/info` | `{relayDefault, relayConfigured, lanPort, bind, addresses[], ready, hosting, graceSeconds, appVersion, protocol, idleWarnSeconds, tailscale[]}` (`tailscale` = this PC's 100.64.0.0/10 addresses, shown on the host screen) |
| `POST /api/online/host` | `{name, format, deck:<spec as /api/game/start>, seats:[{kind:"friend"}|{kind:"ai",deck}], lan, online, relay, strict, strongAi}`: open the room (or change it before the start; same code) |
| `GET /api/online/lobby` | the host's view: `{hosting, code, format, started, lan:{enabled, listening, port, addresses, invite, link, error}, online:{enabled, status:"connecting|ready|error|off", code, relay, error}, seats[] (with "id", "app" and, in the game, "deciding": seconds the game has waited for that friend), chat[]}` |
| `POST /api/online/seat` | One seat of the open room (0.3.6), not during a game: `{add:true, kind}`, or `{sid, ...}` with `remove`, `keep`, `kind`, `deck`, `style`. Answers the host's view, or `{ok:false, error}` and nothing has changed. See "The seats of the open room" |
| `POST /api/online/start` | `{force}`: start; `{notReady:true}` when friends are not ready (force = AI takes their seats). Answers `{ws, players}` like `/api/game/start` |
| `POST /api/online/code` | a new room code; who has a seat keeps it (0.3.6) |
| `POST /api/online/kick` | `{id}`, or `{seat}` from the host's table (0.3.6): before the start the friend leaves the room; during the game their seat concedes (`WebSocketServer.forfeit`) and their token can't rejoin |
| `POST /api/online/back` | `{id}`: a return code for that friend's seat: `{name, room, code, minutes}`; `seats[].back` shows it while it counts |
| `POST /api/online/pass` | `{id}` or `{seat}`: the friend's open question gets its plain answer, this once (0.3.6) |
| `POST /api/online/ai` | `{id}` or `{seat}`, `{on}`: the AI plays that seat, or gives it back (0.3.6). `seats[].ai` in the lobby view says who has one |
| `POST /api/online/again` | after a game: everybody back to the room, same code, nobody ready (0.3.6). Refused while the game runs |
| `POST /api/online/chat` | `{text}`; `ok:false` with the reason when the line was not sent |
| `POST /api/online/phrases` | `{on}`: only the ready phrases at this table (typed chat among strangers) |
| `POST /api/online/stop` | close the room (and its game) |
| `GET /api/online/discover` | R22 p2p: `{ok, games:[{name, code, port, address, invite, link, app, protocol, format, open, started, compatible}]}`, rooms answering on this network (not our own); takes ~1.2 s, the last result is reused for 1 s. `lobby.lan.discovery` = `on|off|error` |
| `GET /api/online/link`, `POST` `{on}` | 0.3.6: `{state}`: do `proliferate://join/...` links open this copy? `here`, `none`, `copy` (another one of ours), `gone` (one that is deleted), `other` (another program); `""` = nothing to switch (Store, Mac, a run from the project) |

Server flags (`TesterServer` / `java bridge/Launcher.java app`): `--online-port` (default: game port + 1 = 7780),
`--online-bind` (default `0.0.0.0`; `127.0.0.1` for tests), `--relay` (default: `release.properties` `relay=`).

### Relay protocol

```
GET /host        WebSocket of a host.  host -> relay: "H<CODE>:<key>" register (key = host's random secret, 16-64 chars),
                 "M<id>:<text>" to guest id, "C<id>:<code>:<reason>" close guest id.
                 relay -> host: "K<CODE>" ok, "E<reason>" (Etaken, Efull, Ebad), "O<id>" guest connected,
                 "M<id>:<text>" from guest id, "C<id>" guest left.
                 "P" from the host is answered with "P" (is this link still alive?).
                 Binary: "M<id>:" and then the bytes, both ways. A host asks with ":b" after the key whether they pass; "K<CODE>:b" = yes.
GET /g/<CODE>    WebSocket of a guest: frames passed through unchanged, text or binary.
GET /health      "ok"
```

**Packed messages** (0.3.6, `FriendPack` and `common/packed.js`). The host uploads every table once per friend, so what goes to
friends over the relay is packed: a big message is written as what changed since the last big one of the same connection, and everything goes through one
deflate stream per connection. Used only when the relay said `:b` and the page said `"pack":1` in its `hello` or `join`;
an older page, host or relay gets plain text as before. A new connection starts from nothing. The page takes at most 8 MB per
message, and drops the line (and connects again) when more comes out than the message said. Friends send plain text, and the
host never unpacks anything from outside. The home network has the normal WebSocket compression.

The same host (same key) takes its room back after its link drops; meanwhile the room waits 2 minutes. The friends'
connections stay open for up to 6 seconds: as soon as the host is back the relay closes them with 1012 "host is back", and their tables and lobby
pages connect again at once, without a word on the screen. A host that stays away longer: 1012 "host reconnecting", and they keep trying on their own.
What a friend sends in between is lost; the host asks the open question again when they are back.

#### The host is gone: a friend's app takes the room over

Only on the Cloudflare relay with `HOST_SWITCH` on. Which app has a safe copy of the game, and what is in it, is the apps' business; the relay only knows tickets.

```
host -> relay    "H<CODE>:<key>:w:b"            I could hand my game over.   relay -> host  "K<CODE>:w<n>:b"   n = the room's turn, 1 at first.
                                                No ":w" in the answer: an older relay, or switched off. Then say none of the words below.
                 "W<hash>,<hash>"               the tickets of those who may take over, best first: SHA-256 of the ticket's text in hex, at most 8.
                                                Replaces the list; "W" alone = nobody. Kept when the host comes back with ":w", dropped when it comes back without.
                 "V"                            I leave for good. The relay closes the link (1000 "left"); with nobody on the list the room closes.
heir -> /host    "H<CODE>:<newkey>:x<ticket>:b" ticket: 16-128 of A-Z a-z 0-9 _ -
relay -> heir    "K<CODE>:w<n+1>:b"             it is the host now, newkey is the room's key, the list is empty
                 "Ewait:<seconds>"              the ticket is good, but the host is there or not gone long enough
                 "Eheir"                        not on the list (or used up, no such room, switched off)
relay -> old host "Emoved"                      its key is a former one (asked without ":w": "Etaken")
```

- The room is given away when no host is connected **and** the host has been gone for 180 seconds or said "V". A host that only fell silent counts as gone from its last sign of life.
- The relay takes the first good ticket that knocks; the order of the list is for the apps (the second waits a little longer).
- Two hosts at once can't be: question and answer are one step, in one object. Of two heirs the second gets "Eheir"; an old host who is quicker gets his room, one who is later "Emoved", and
  so for half an hour after the room is over, so that it does not open its old game under the same code.
- An heir keeps the same newkey for all its tries: if its link breaks before the answer, the same words give it its own room again.
- The friends hear of it as of any host that comes back: 1012 "host is back" (or "host reconnecting" after 6 seconds), and come in again with new numbers.
- With somebody on the list the room waits 15 minutes for a host instead of 2 (at most 100 such rooms at once). "Closed" without "V" ends it at once, as ever.
- 20 wrong tickets in 10 minutes and `/host` is shut for that address for 10 minutes. "Ewait" doesn't count.
- An open table goes off the list of tables with the host who opened it.
- A relay from before this takes ":w" for a part of the key. Its room works, but its `/friends` line knows the room only by "<key>:w": put the relay online before the app.

- A host has its own allowance of new lines (120 a minute from one address, like the friends' lines), so friends in one home who look for their host do not keep out the app that goes on.

**What the apps do** (`HostSwitch.java`, `GameTape.java`; `-Dproliferate.hostSwitch=on`, off without it).

- A friend's own app plays the game along unseen: same version and cards, own app (no browser, no phone), enough memory, a table of friends. It gets the decks, a secret all dice and hidden orders come from,
  and everything that comes into the game from outside (answers, settings, who sits there), each with its step. It lives in memory only; what is hidden is never drawn or logged. The first two such apps play along.
- Its whole board is compared all the time (a fingerprint). Another board: it begins anew once, then it is no copy in this game. The host's game never waits for a copy.
- **Nothing that was seen is undone:** before anything goes to a friend's screen, how far the game is and every answer go to the copies on the same line to the relay.
- **Who may take over:** every app that plays along is on the relay's list, also one that still catches up; it asks when it has everything. `heirs.names` are those close behind, `heirs.coming` the others.
- **The host's line is down** (the relay does not answer for 3.5 seconds after an answer) and a copy is on the other side: the host's next answer waits until the line is back, else it would be played for nothing.
- After a takeover the questions' numbers go up by a million, so an answer to an old one counts for nothing. The host's seat is played by the AI until they are back. The new host writes the same game on: the next app can take over from there, the first host's too.
- A rematch at a table that moved: whoever's app runs it gets `waiting` and may send `newGame` (same people, same decks).
- What decides in a game may depend only on that game: no counter that lives as long as the program may get into a name, an order or a choice (`Game.getEffectNumber`).


**What the pages say.** Nothing is promised that isn't so at this moment: every sentence follows `heirs` (whose app keeps up right now) and `runs` (who runs the game now).

| When | Who reads it | Where |
|---|---|---|
| in the room, somebody's app could go on | the host: "If you have to go, the game can go on in Ben's Proliferate." | `views/online.js` `#olSafe` |
| any time in the game | everybody, in the friends' box: where the game would go on, or that nobody else can run it | `common/lobby.js` `safeLine` |
| leaving the table | whoever runs the game | `table/friends.js` `askLeave`; closing the window: `common/leaveguard.js` |
| the host is silent | the others: how long it takes and in whose app it goes on; without an heir the old words | `table.js` `showAway`, `friends.js` `goesOnLine` |
| it goes on elsewhere | one short message. The board is drawn anew and the question asked again, because every card has a new number | `table.js` `otherHost` |
| the first host is there again | nobody has to click: the page goes to the seat by itself, says once why, and waits on "Back to your game" while nobody runs it yet (4.5 minutes at most) | `table.js` `movedAway`; `lobby.js` `takeBack`, `returnTo`, `returned`; `views/online.js` `guestLobbyView` |
| a game that moved is over | whose app runs it has Rematch, the others read "Waiting for Ben"; the line closed: one of them hosts a new table | `table.js` `movedOver` |
| the new host starts a game of their own | is asked first: it would end the friends' game | `common/game.js` `confirmReplaceGame` |


## Running the relay

The relay is one file with no dependencies. **It needs a JDK (Java 17+), not just a runtime**: `java Relay.java` runs
the file in "source-file mode", which compiles it in memory with the `jdk.compiler` module, and runtime-only images
(`...-jre`, `openjdk-17-jre-headless`) leave that module out ("Module jdk.compiler not in boot Layer"). With only a
runtime, compile once with a JDK (`javac -d out Relay.java`) and run `java -cp out Relay ...` instead.

```
java tools/relay/Relay.java --port 7874
```

**Check a machine before relying on it:** `java --list-modules | grep jdk.compiler` must print a line for
`java Relay.java` to work, and `java Relay.java --self-test` (or `java -cp out Relay --self-test`) must end with
`relay self-test OK` (exit code 0). The self-test also checks the address and traffic-budget rules below.

Options: `--port` (or the `PORT` environment variable, which most hosts set), `--bind` (default 0.0.0.0),
`--trust-proxy true` when it runs behind a proxy (so per-address limits see the real address: the LAST
`X-Forwarded-For` entry, the one the proxy added, since a client can write earlier entries itself; else `X-Real-IP`),
`--client-ip-header Fly-Client-IP` (with `--trust-proxy true`: read the address from that header instead, e.g. on
Fly.io), `--room-mb 3072` (traffic one room may pass in its life), `--ip-mb-day 6144` (traffic one address may pass
a day), `--rooms-per-ip 3` (rooms one host address may hold), `--tls-keystore relay.p12 --tls-password-env
RELAY_TLS_PASS` to serve `wss://` directly.

Limits built in: rooms close after 12 hours, after 30 minutes without traffic, or 2 minutes after the host's link
dropped; guest messages 64 KB, host messages 2 MB; 24 guest connections per room; 500 rooms; 32 connections and
120 new connections a minute per address; 20 different unknown codes per address per 10 minutes (the same one again is no guess: a table left open after its game), then that address waits 10
minutes (not counted: codes whose room was open in the last 30 minutes, and any code in the first 5 minutes after a start); a connection that falls 1 MB behind is closed, and the one furthest behind when all together have more than 32 MB waiting. It stores nothing.

`/g/<CODE>?why`: a page can't read why a WebSocket was refused, so with `?why` it is let in and closed with 4004: "over" (its host closed the room), "gone" (its host was away too long, but may come back with the code) or "none" (no such room, or closed more than 30 minutes ago). A room that waits for its host still answers 404. Relay.java ignores it.

Traffic budget (R15), so nobody who finds the relay's address can use it as a free pipe on your hosting bill: at most
3 rooms per host address; a room that passes 3 GB is closed with `Elimit` and its code is refused for 12 hours (the
host's screen says online play stopped for that room; home-network friends carry on); one address may pass 6 GB a
day; a guest may send 60 messages a second (bursts of 300); over that it is read more slowly, and only a guest who keeps
flooding is cut; a room over 20,000 messages a minute is slowed down too. Old per-address
entries are forgotten every sweep, so memory stays flat on a relay that bots scan. A normal 4-player game moves
roughly 50 MB per online friend today, so the defaults leave plenty of room; still set a billing alert at your host.

A small VM handles hundreds of rooms: a turn-based game sends a few messages per action, each a few KB to ~100 KB.

### Cheap ways to host it (nothing is deployed by the app)

Any small always-on machine with a public address works. Use TLS (`wss://`): players' browsers and the app connect
with it, and it keeps game messages private on the way.

1. **A free or cheap VM** (Oracle Cloud "Always Free" ARM VM, Google Cloud e2-micro free tier, or a ~$4-5/month VPS from
   Hetzner, DigitalOcean, Vultr...).
   - Install a Java **JDK** (`sudo apt install openjdk-17-jdk-headless`; the `-jre-headless` package can't run
     `java Relay.java`, see above) and copy `tools/relay/Relay.java` to `/opt/relay/`. Check it:
     `java /opt/relay/Relay.java --self-test`.
   - Point a domain or a free subdomain (for example from DuckDNS) at the VM.
   - Put Caddy in front for automatic HTTPS certificates. `/etc/caddy/Caddyfile`:
     ```
     relay.example.org {
         reverse_proxy 127.0.0.1:7874
     }
     ```
     and run the relay on localhost: `java Relay.java --port 7874 --bind 127.0.0.1 --trust-proxy true`.
   - Keep it running with a systemd unit:
     ```
     [Unit]
     Description=Proliferate relay
     After=network.target
     [Service]
     ExecStart=/usr/bin/java /opt/relay/Relay.java --port 7874 --bind 127.0.0.1 --trust-proxy true
     Restart=always
     User=nobody
     [Install]
     WantedBy=multi-user.target
     ```
   - Open ports 80 and 443 in the VM's firewall (Caddy needs both for certificates). Port 7874 stays closed.
2. **A container host** (Fly.io, Render, Railway, Koyeb...): they give HTTPS and a domain. A Dockerfile (two
   stages: compile with the JDK image, run with the small runtime image; checked with a runtime that has no
   `jdk.compiler`):
   ```
   FROM eclipse-temurin:21-jdk AS build
   COPY Relay.java /src/Relay.java
   RUN javac -d /out /src/Relay.java && java -cp /out Relay --self-test
   FROM eclipse-temurin:21-jre
   COPY --from=build /out /relay
   CMD ["sh", "-c", "java -Xmx160m -cp /relay Relay --port ${PORT:-7874} --trust-proxy true"]
   ```
   On Fly.io add `--client-ip-header Fly-Client-IP` to the command, and in `fly.toml` set
   `auto_stop_machines = "off"` and `min_machines_running = 1`, with a health check on `/health`.
   Check that the host keeps WebSocket connections open (most do) and does not put the service to sleep while rooms
   are open; a "sleeping" free tier cuts connections.

Then put the address in `release.properties` before packaging:

```
relay=wss://relay.example.org
```

Players can also type a relay address in Play with friends > Online rooms (useful for testing a new relay).
Check it works: `https://relay.example.org/health` answers `ok`.

