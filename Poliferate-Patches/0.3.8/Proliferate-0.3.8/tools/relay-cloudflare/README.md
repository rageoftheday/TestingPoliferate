# The online relay on Cloudflare Workers

"Play with friends" over the internet needs a relay: a small program in the middle that passes messages between the host's PC and the
friends' browsers. `tools/relay/Relay.java` is that program for a normal server. This folder is **the same relay for Cloudflare Workers**:
same frames, same limits, same close codes, so the app and the browser page need nothing but its address (`docs/MULTIPLAYER.md`, "Relay
protocol"). It never knows the rules of the game and decides nothing.

| File | What |
|---|---|
| `src/worker.js` | the front door: health check, join page, everything that is no relay traffic is refused here |
| `src/relay.js` | the rooms: one Durable Object |
| `src/count.js` | the totals of each day, off unless `COUNT_DAYS` is set ("How many", below) |
| `src/address.js` | whose limits count (an IPv6 home counts as one address) |
| `scripts/build-public.mjs` | puts the join page and the table's files from `bridge/web/app` into `public/` |
| `wrangler.jsonc` | the settings; names and addresses are placeholders |
| `test/` | `relay.test.mjs` (own tests), `switch.test.mjs` (host switching), `serve.mjs` (the relay on this PC), `load.mjs` (many rooms at once) |

## Try it on this PC

Node 22.19 or newer. Nothing here needs an account or signs in anywhere.

```
npm ci --ignore-scripts      (the install scripts only fetch a program that is already there)
npm run serve                http://127.0.0.1:7874, set ws://127.0.0.1:7874 as relay in Play with friends > Online rooms
npm test                     sleep, restart, slow friends, packed messages, limits, the page
npm run check                builds everything as for Cloudflare, sends nothing (wrangler deploy --dry-run)
node test/load.mjs --rooms 20 --friends 4 --seconds 60
```

The Java tests run against it with `RELAY=cloudflare` in the environment (`OnlineTests.startRelay`): `onlineRelay onlineRelayLimits
relayKeepsClicks relayAfterRestart relayRestart fourFriendsOnline onlineHostAndGuests friendCutSeatWaits hostCloses`.

## Why one object for all rooms

A Durable Object is one small program with its own memory. All rooms are in **one**:

- The limits per address (rooms, connections, wrong codes, traffic) need one place that sees everybody. With an object per room each wrong code
  would also start an object.
- Awake all day it uses 86,400 s x 0.125 GB = 10,800 GB-s, and the free plan has 13,000 a day: time can never stop a game. With an object per
  room, 28 room-hours of being awake would use that up. (Both sleep between messages, so normally neither comes near.)
- One object is enough: Cloudflare names about 1,000 requests a second as its soft limit; a game with three friends is about 11 messages a second.
- What it costs: all games share 128 MB and one place on earth (`LOCATION`), and a fault or a move of the object interrupts all of them for a
  few seconds. If it ever gets too full: put the object's name in `worker.js` on the first letter of the code.

## Sleep, restart, update

- **Sleep.** After ten quiet seconds Cloudflare takes the object out of memory; the WebSockets stay open and the time is not billed. What a room
  needs is therefore on each WebSocket's attachment (who it is, room, number, address, counters). The host's "P" every 5 seconds is
  answered by Cloudflare itself without waking it. Every 30 seconds an alarm looks for rooms that are over.
- **Restart or move.** All links drop. Stored per open room: code, the host's key, times, bytes; per closed code: until when it is known or
  refused. So the host takes its room back with its key, nobody else can, and friends who are quicker are told to wait. The app and the page
  reconnect by themselves; seats are kept by the host, not here.
- **Host switching** (`HOST_SWITCH`, "on"; "" = off; docs/MULTIPLAYER.md, "The host is gone"). A friend's app may take the room over. In the room's row are then also: hashes of the tickets
  (never the tickets), the turn, the former keys, whether the host said that it leaves. All of it goes with the room; turn and former keys stay for the closed code's 30 minutes.
- **Update.** `code_update_strategy` lets a running object finish: the new version starts when nobody has said anything for ten seconds.

## The friends' lines and the open list (0.3.6, `src/friends.js`)

`/friends` is one sleeping line per app: who is there, requests, invites, open tables (the app's side and the rules: docs/MULTIPLAYER.md). Nothing of it is stored,
all of it lives with the lines. `FRIEND_LINES` (default 1,000) = how many apps at once; one more is told that it is full and tries again later. A line with
200 friends and 200 blocked people costs about 0.2 MB here (measured Dec 25, 2026: 800 full lines = 156 MB on top of 55), and an object has 128 MB: the real lists are far smaller,
but look at the dashboard before raising it.

## Different from Relay.java

- Quiet friends get `{"type":"alive"}` about every 30 seconds instead of a WebSocket ping (a Durable Object cannot send pings, and Cloudflare closes
  links nothing passes through). Pages ignore it.
- A friend whose line died without a goodbye is noticed by the host after 18 seconds (it closes the link with "C"). By themselves: Cloudflare when it
  gives the line up, Relay.java after two minutes without a pong. A silent host is
  noticed after two minutes (its "P").
- Reading can't be paused here, so messages over the pace wait in memory (friend: 900 messages or 1 MB, then cut; host: 4 MB).
- A single message up to 32 MB reaches our memory before the 64 KB limit refuses it (Cloudflare's own limit). Relay.java stops at the header.
- `GET /g/<CODE>` without a WebSocket is 400, whatever the code (no object is asked). The per-address day budget starts anew when the object
  slept and none of that address's links is left.

## The join page

`https://<relay>/<CODE>` shows the join page (`join.html`) and, when the game starts, the table: nothing to download. The files are the ones a host's
PC serves (`OnlineHost.staticAllowed`), as static files, which cost nothing. Card pictures come from Scryfall. The page is of the version it was built from
(`version.json`): the page says so when the host has another one, and refuses only when the two can't understand each other (`PROTOCOL` in
`common/lobby.js`). **So: deploy the relay with each release that touches the table.**

## Privacy

The relay writes no log and stores no messages, names or addresses. In memory: each link's address for the limits, gone at the latest a day
after its last use. Stored: see "Restart" (deleted when the room ends; a closed code after 30 minutes, 12 hours if it ran over its traffic). It could
read the messages passing through, like every relay (`docs/MULTIPLAYER.md`); it doesn't. With `COUNT_DAYS` it also keeps the totals below. `observability` is off, so Cloudflare keeps no
log of single requests for us. Cloudflare itself handles every visitor's address and counts requests, errors, bytes and running time for
the account's statistics (and, for the domain, visits by country and address-based security events).

## What it costs (Cloudflare's pages, read Dec 23, 2026)

Measured: 3.4 messages a second from the host to each friend, about 0.2 back (recordings of whole games). With three
friends about 40,000 messages an hour, and since 0.3.6 about 6,000 more to see whether everybody is still there (counted: every 5 seconds a
question and an answer per friend, the host's "P"). Twenty messages count as one request, so **2,300 requests per hour of play** (four friends: 3,100).

| | Free | $5 plan |
|---|---|---|
| Requests | 100,000 a day = **43 hours of play a day** with three friends, 32 with four | 1 million a month = 430 hours, then $0.15 for the next 500 |
| Time awake | 13,000 GB-s a day; at most 10,800 used | 400,000 GB-s a month; at most 324,000 used |
| Traffic, page files | free | free |
| At the limit | the relay answers with errors until 00:00 UTC (7 pm in New York in winter); no bill | goes on, billed; a spending limit can be set |

**One person can use up the free day.** Every message that comes in is billed, also one the relay throws away. Measured on this PC (Dec 25, 2026): one address
sent 40,000 messages in 6 seconds as a friend, and 1.7 million in 20 seconds as a host. Since 0.3.6 such an address is cut and stays out for ten minutes, but
2 million messages are the whole free day. Against somebody who means it: the $5 plan, and a rate limiting rule for the relay's address in Cloudflare's dashboard.
When the day is used up `/health?rooms` says 503 and the apps say that the online rooms are too busy.

The price page puts the 20-to-1 rule in a note for both plans but its examples are all for the paid one. If it did not hold on Free, 100,000 would be only 2.5 hours
a day: look at the first real day in the dashboard. <https://developers.cloudflare.com/durable-objects/platform/pricing/>,
<https://developers.cloudflare.com/durable-objects/platform/limits/>, <https://developers.cloudflare.com/durable-objects/concepts/durable-object-lifecycle/>,
<https://developers.cloudflare.com/workers/static-assets/billing-and-limitations/>

**Host switching** costs little (rows counted by `test/switch.test.mjs`, the rest calculated from the rules above; free plan: 100,000 requests and 100,000 written rows a day). In a game of four:

| | Requests | Rows written |
|---|---|---|
| a new list of tickets | 1/20 | 1, and only if it changed; after 20 in ten minutes at most one every 30 seconds |
| the host leaves, a friend's app takes over | 1 for each knock of an heir | 2 |
| waiting for an heir, for each minute | about 18 (three friends look every ten seconds) + 2 looks | 2 (the timer) |

So a game with ten lists and one takeover after three minutes: about 65 requests and 20 rows. Nobody comes: 15 minutes, about 300 requests and 30 rows. Without a break only the lists: 1 request, 10 rows.

## Putting it online

Online since Dec 24, 2026 at `relay.proliferatemtg.com` (free plan). For a copy of this project, or an update (steps 2 and 3):

1. In `wrangler.jsonc` set the real address in `routes` and `workers_dev` to false.
2. `npm run check`, then `wrangler login` (the owner approves in the browser) and `wrangler deploy`. Cloudflare makes the DNS record and the certificate.
3. `https://<relay>/health` says `ok`; play a test game; then `relay=wss://<relay>` in `release.properties` with the next release.

## Look for players on Discord

`src/seek.js` writes one message for each table that looks for players into one Discord channel, and takes it away again (docs/MULTIPLAYER.md). It needs the address of that channel's webhook:

    npx wrangler secret put DISCORD_TABLES_WEBHOOK

wrangler asks for the value and does not show it. Whoever has this address can write into the channel, so it belongs nowhere else: not into `wrangler.jsonc`, a chat or a log. To switch the
feature off: `npx wrangler secret delete DISCORD_TABLES_WEBHOOK`. If the address got out: delete the webhook in Discord, make a new one, put the new address here. `TABLES_CHANNEL` in `wrangler.jsonc` is only the channel's
name in the app's words. Without the secret the apps show nothing of all this.

`TABLES_ROLE` in `wrangler.jsonc` is the number of the role that players give themselves on Discord when they want to hear of new tables ("Looking to play"; Discord, Developer Mode, right click on the role, Copy
Role ID). Empty = nobody is pinged. Each table pings at most once, also when it looks again, and between two pings of all tables `PING_PAUSE_MIN` minutes go by; the messages in between come without a ping.

What is stored: one row for each search (the host's public id, the end, the message's number, no name and no address), and for an hour salted numbers that stand for person and address, for the limits.
Cost: about 25 row writes and 15 requests for a search (a look each minute); each person who opens the link costs 3 requests. A thousand searches a day stay far inside the free plan (100,000 of each).

Known gap: if Cloudflare moves the object in the moment between "Discord has the message" and "its number is here", that one message stays until somebody deletes it. Its countdown and link are over.

## How many (`src/count.js`)

Is "Play with friends" used, and does it work? With `COUNT_DAYS` above 0 the relay keeps one row for each day (US Eastern) with the totals in `KEYS`, for so many days, and nothing else: no name, code, address, id,
or time of a single event. `"0"` (as it comes) counts nothing and deletes what was counted. **The privacy text comes first, then the switch.**

- Rooms opened; rooms a friend joined; the most people in them at once (2 to 6 or more); friends in a web browser or in the app (does the page come from this relay?); how long, in five steps.
- How rooms ended; hosts and friends whose connection broke and who came back within two minutes, or (friends) didn't; restarts of the relay with rooms open.
- Tries to join refused, by reason; rooms that could not be opened because of a limit; presses on the voice room link; searches for players on Discord and seats asked for through them.

How far it can be trusted. No message is read, so links are counted: a friend = an internet address with a link in the room for ten seconds (at the table each friend has two links). Two friends in one home are one; somebody who waits at the door of an
open table is a friend for that room, let in or not. Whoever comes into a room within two minutes after a friend was lost counts as that friend coming back. "By the host's app" can be another version, no free seat, a running game or the host's no: the relay doesn't know which. "New code" opens a second room.
A page that tries again by itself is one try in ten minutes, unless the relay slept in between.

While a room is open its own row has a few numbers more (most friends, how many of them in a browser, first and last seen, breaks not yet over); they go with the room.

Cost: no request more, except each look at the numbers. About 4 rows written more for a room with three friends (measured: 7 instead of 3), at most one save every 20 seconds. The timer for it can keep the object awake up to 20 seconds longer. A restart loses what came in the last 20 seconds.
Whatever goes wrong while counting is swallowed.

`GET /numbers` with `Authorization: Bearer <key>` says them. The key is the secret `NUMBERS_KEY` (32 letters or more); without the secret, or with a wrong key, the address is a page that isn't there (404).
Put it there together with the deploy, `wrangler deploy --secrets-file <file>` (the other secrets stay): `wrangler secret put` deploys at once by itself.
