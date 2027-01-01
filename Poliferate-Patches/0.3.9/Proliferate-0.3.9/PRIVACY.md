# Privacy

Proliferate has **no account, no ads and no tracking**, and the app sends no usage statistics. The relay for online rooms counts how much it is used, as totals for each day and never per person (see "Daily totals" below). Your decks, results and settings stay on your
computer (`Documents\Proliferate`, and `%LOCALAPPDATA%\Proliferate` for the window profile and update files).

## When it uses the network

| What | Where it connects | When | What is sent |
|---|---|---|---|
| Card images | `api.scryfall.com`, `cards.scryfall.io` | whenever a card is shown | the card's name or set/number (an ordinary image request) |
| Card prices (Deck Lab) | `api.scryfall.com` | when you ask for prices / upgrade suggestions | the card names of that deck |
| Game Changer list refresh | `api.scryfall.com` | when you press refresh in the bracket view | a fixed search |
| Online deck insights (combos, synergy) | `backend.commanderspellbook.com`, `api.scryfall.com`, `data.scryfall.io` | only when you switch on online insights in the Deck Lab | the deck's card names |
| App updates | `github.com`, `api.github.com`, GitHub's download servers | a check about once a day, a download only when you choose | nothing but the request (version check) |
| Card updates | `api.github.com`, `raw.githubusercontent.com` (Forge's public repository) | a background check, an install when you choose (or if you turned on automatic card installs) | nothing but the requests |
| Play with friends | your friends' computers on your home network, the relay set in Online rooms, or (with "Let friends join over the internet") your friends' computers over the internet | only while you host or join a room (the Join page also asks your home network for open games) | the game, room code, player names and chat lines you typed, the decks used, and your Proliferate version (so both sides can tell when one needs an update) |
| Friends list and open tables | the relay set in Online rooms | while Play with friends is open; and from the start of the app once somebody is in your friends list, so they see that you are there | your friend code, the name you typed, your friends' and blocked people's codes, whether you are in a game, and your table if you open it to anyone. Whoever looks for a game sees that table with your name and the commanders played there. The relay keeps this only while you are connected |
| "Tell me when a game opens" (the small card in the menus, or a message on your screen) | the relay set in Online rooms | only after you switch it on (Play with friends > Join a game, or Settings > Data & support); then while a Proliferate window is open, and up to ten minutes after | no name, code or deck: the app only listens for open tables. The relay sees your internet address, as with any connection, and does not store it |
| Look for players on Discord | the relay, which writes one message into a channel of the Proliferate Discord | only when you press it, for 5, 10 or 20 minutes | your player name, the format, strength and free seats of your table, and a link to ask for a seat. Everybody in that channel can read it; the message is taken away when the search ends |
| Talk on Discord | your browser opens a voice room on Discord | only when you click | what Discord receives from any visit |
| Links you click (Scryfall, EDHREC, Commander Spellbook, Ko-fi) | your browser opens the site | only when you click | what the site receives from any visit |

**Online rooms and the relay.** Game messages through a relay are not end-to-end encrypted: whoever runs the relay
could read what passes through it, including the deck lists sent in the lobby, the player names, the chat and each player's
view of the game (never your files). `wss://` keeps them private on the way, but not from the relay itself. The relay
is the one that comes with Proliferate or the one typed in Play with friends > Online rooms: only type in a relay you
trust. Home-network games stay between your computers.

**Chat at open tables.** What you type goes to everybody at your table. When people from the open list sit there, the host's Proliferate checks each line first, on the
host's computer, and does not pass on hate, threats, links and contact details. Those lines are not stored and not sent to anybody else. The last 40 lines of a table are
kept in the memory of the host's app until the room closes, so that somebody who comes back can read them.

The relay that comes with Proliferate writes no log and stores no messages, names or decks. For each open room it stores the room's code, a random key, times, the amount of traffic and a few numbers for the daily totals (the most friends at once, how many of them in a web browser, when the first one came and the last one was there, and lost connections), until the room closes (a closed code is remembered for half an hour, or 12 hours if the room ran over its traffic
limit). For each search for players on Discord it stores the host's public number, the time and the number of the message until the message is gone, and for an hour (or until the next search)
scrambled numbers that stand for the person and the internet address, so nobody can flood the channel. The internet addresses of connected people are in its memory for its limits and so that nobody is counted twice, a day at most, and are not stored. It runs on Cloudflare, which handles the connections and
keeps its own statistics (https://www.cloudflare.com/privacypolicy/). A friend who joins in a web browser loads the page from the relay
and the card pictures from Scryfall.

**Daily totals.** To see whether Play with friends is used and works, the relay that comes with Proliferate adds up numbers for each day and keeps them for about 90 days: how many rooms were opened and how many of them a friend joined; how many people were in a room at most; how many friends came in a web browser and how many in the app; roughly how long friends stayed together; how rooms ended; how often a connection was lost, whether it broke at once or went silent, and came back, came back late or did not (or the room was over by then), and how often the relay itself started again; how many tries to open or join a room were refused, and why; how often the voice room link was pressed and all voice rooms were taken; how many searches for players on Discord there were and how many seats were asked for through them. These are only totals. They hold no names, friend codes, room codes, decks, internet addresses or anything else about a person, and no times of single events. The app sends nothing extra for this. We also count how many people are in the voice rooms of the Proliferate Discord every few minutes, as a number without names.

**Let friends join over the internet (UPnP).** When you switch it on, Proliferate asks your own router (on your home
network) for your public internet address and to forward one port to your PC while the room is open; nothing else
leaves your home network except your friends' game traffic, which goes straight between their computers and yours
(no relay, no outside service, no "what's my IP" site). Your friends see your public internet address in the invite,
as they would for any direct connection. The address is shown on your screen but not written to the log. The forward
is removed when the room closes or the app quits (otherwise your router drops it within an hour).

The requests carry a plain user agent such as `Proliferate/<version>` and never include personal data. The sites
above have their own privacy policies. Logs (`home\logs\server.log`) stay on your computer unless you attach them to
a bug report.
