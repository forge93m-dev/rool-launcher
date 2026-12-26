# Rool cosmetics server

A small server that remembers what each player wears (a cape, wings and a hat), so everyone using Rool Client sees it.
It has no dependencies. You only need Node.js 18 or newer.

## Run it

```
node index.js
```

It listens on port 8787 (change it with the `PORT` environment variable). Player data is saved in the
`data` folder next to the program. Back that folder up if you care about the names players use.

## Run it on the spare laptop

1. Install Node.js and copy the `server` folder to the laptop.
2. In Windows, set sleep to **Never** while plugged in and closing the lid to **Do nothing**.
3. Start it automatically after a restart: open Task Scheduler, create a task that runs
   `node index.js` in the server folder at startup.
4. Make it reachable from the internet without opening router ports by using a free tunnel
   (Cloudflare Tunnel or Tailscale Funnel) that points at `http://localhost:8787`.

## Names

A nickname can be owned (`accounts.js`). The launcher makes a secret key on the player's computer and claims the nickname
with it; from then on only that key can change what the name wears or start its dances. The server keeps the public half,
which opens nothing, in `data/accounts.json`, with a copy for each of the last 14 days in `data/backups`. A damaged file is
replaced by the newest copy; without one the server does not start, rather than setting every name free.

- Requests prove the key with the header `X-Rool-Ticket`: a text signed by the launcher that is good for some days. The
  game gets such a ticket, never the key.
- One key owns up to 3 names. A name nobody used for 180 days can be taken by somebody else. `Player` belongs to nobody.
- A name nobody owns can be changed by anybody, so launchers from before accounts go on working.
- A player who lost both the key and the recovery code: set the name free with the admin request below.
- This protects names inside Rool only. Minecraft servers check names in their own way.

## Endpoints

| Method | Path | What it does |
| --- | --- | --- |
| GET | `/v1/catalog` | Everything on offer: `{id, name, type}`, type is cape, wings or hat. Moving capes also have `frames` and `frameMs` |
| GET | `/v1/asset/<id>.png` | The picture of one item (`/v1/cape/<id>.png` still works) |
| GET | `/v1/players?names=a,b,c` | What those players wear: `{Name: {cape, wings, hat}}` |
| PUT | `/v1/me` | `{name, slot, id}` puts an item on, `id: null` takes it off. `{name, worn: {cape, wings, hat}}` sets everything in one request |
| GET | `/v1/account?name=a` | Needs a ticket. `{state: mine, taken or free, names: the ones this key owns}` |
| POST | `/v1/claim`, `/v1/release` | Need a ticket. `{name}` makes a free name one's own, or gives it up with everything it wears |
| GET | `/v1/emotes`, `/v1/emote/<id>.json` | The dances in `data/emotes`. Sound is never served: a dance only names its song, and players add their own file in the game |
| PUT | `/v1/dance` | `{name, id}` starts a dance, `id: null` stops it |
| GET | `/v1/dancing?names=a,b,c` | Who is dancing: `{Name: {id, ms}}` |
| GET | `/v1/updates` | Newest launcher and client versions |

## Adding cosmetics

Pictures are generated in `index.js` (the `ITEMS` list) and written to `data/cosmetics` at start. Every picture is
64x32 pixels: a cape in the layout Minecraft uses for capes, wings and a hat painted on the shapes the game
draws (see `CosmeticModels.java`). A moving cape stacks its frames downwards (64 x 32 x frames) and sets `frames` and
`frameMs`. New colours and new capes need no new game version; new shapes do.

## Limits and cleaning up

- One address can make at most 120 changes a minute and create 30 new names a day.
- To remove a name and set it free, start the server with an admin key (`set ADMIN_KEY=your-long-secret` then `node index.js`), then:

  `curl -X DELETE -H "X-Admin-Key: your-long-secret" "https://your-server/v1/admin/name?name=Notch"`

## Announcing updates

The launcher and the client ask `/v1/updates` whether a newer version exists. Edit `data/updates.json` when you
have one ready (the file is created the first time the server starts):

```json
{
  "launcher": { "version": "0.2.0", "url": "https://example.com/download", "notes": "Server list refreshes by itself" },
  "client":   { "version": "1.1.0" }
}
```

The launcher shows a banner with a Download button when `launcher.version` is newer than the one installed.
Only `https://` links are ever opened.

## Cosmetic models from Blockbench

Put a `.bbmodel` file (File > Save Model, Generic Model, cubes only, texture embedded, at most 128x128) in `data/models`:

- `hat-<name>.bbmodel` is a hat (origin at the neck, top of the head at y=8), id `m-<name>`.
- `back-<name>.bbmodel` is a back item (the origin is the neck, like everything else; the back of the torso is the plane z=2, shoulders y=0, waist y=-12), id `w-<name>`.

The server picks new or changed files up by itself, no restart needed. The game shows them in the Cosmetics page and on players.

Directions in Blockbench: the player's **front is -Z** (the north side) and the back is +Z. Blockbench's default camera shows
you the +Z side, so things placed on the side you see can end up at the back in the game. The head runs from -4 to 4 in X and Z
and from 0 to 8 in Y, so the top of the head is y=8. Put the template head (or any helper cube) in only while modelling and
delete it before saving, or hide it or switch off its export: hidden cubes are skipped.

### Items on the body: `extra-<name>.bbmodel`

For anything that is not a hat or a back item: bracelets, boots, belts, shoulder pets, armor pieces. It goes in the **Extras** slot
(id `x-<name>`). In Blockbench, put every cube in a **group named after the body part it should follow**:

| Group name | Follows | Pivot (where it bends) |
| --- | --- | --- |
| `head` | the head | the neck |
| `body` | the torso (also for cubes in no group) | the neck |
| `right_arm` | the character's right arm, +X side | the shoulder |
| `left_arm` | the character's left arm, -X side | the shoulder |
| `right_leg` | the right leg, +X side | the hip |
| `left_leg` | the left leg, -X side | the hip |

Model it standing still, around the normal player: the origin is the neck, y up, the torso runs from y=0 down to y=-12, the arms
are 4 wide at x=4 to 8 (right) and -8 to -4 (left), the legs are 4 wide and run from y=-12 to y=-24. The items then swing with
the arms and legs when the player walks and move when sneaking. Groups may be rotated: the turn is applied to every cube in them (a diagonal sword is just a rotated group).
A model may use several groups, so one file can be a bracelet, a boot and a belt together.

### Moving and glowing models

Name a group in Blockbench to make the cubes in it move: `bob` floats up and down, `spin` turns slowly. A group named `glow`
makes the whole model shine at full brightness, also in the dark. Combine the words with an underscore: `bob_glow` floats and
glows. This works for `hat-`, `back-` and `extra-` models. Moving parts are not animated inside an `extra-` model's body-part groups.
