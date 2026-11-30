# Telegram bots

| | Prod | Dev |
|---|---|---|
| Username | `@biorxiv_daily_bot` | `@biorxiv_daily_dev_bot` |
| Purpose | real users | development and testing |

Both bots are set up by hand in [@BotFather](https://t.me/BotFather): `/mybots` → pick the bot → **Edit Bot**, then set each field below. Texts are English only.

The descriptions describe the planned product (category subscriptions, daily limit). Revisit them when the bot's commands exist.

Every text says the bot is unofficial and not affiliated with bioRxiv or Cold Spring Harbor Laboratory (CSHL). Keep that when editing. The pictures are an original design; don't use bioRxiv's logo or wordmark.

## Prod: `@biorxiv_daily_bot`

**Name** (≤ 64 characters)

```
bioRxiv Daily (unofficial)
```

**About**: shown on the bot's profile (≤ 120 characters)

```
New bioRxiv preprints in the categories you follow, daily. Unofficial; not affiliated with bioRxiv or CSHL.
```

**Description**: shown in an empty chat, above the Start button (≤ 512 characters)

```
Get new bioRxiv preprints in Telegram every day.

• Subscribe to the categories you care about (e.g. neuroscience, genomics)
• Up to 5 new articles a day, so your chat stays readable
• Every message links to the preprint on bioRxiv

This is an independent, unofficial project. It is not affiliated with, endorsed or sponsored by bioRxiv or Cold Spring Harbor Laboratory (CSHL). Preprints are not peer-reviewed.

Press Start to begin.
```

**Description picture** (640×360): [`telegram/description.png`](telegram/description.png)

**Botpic** (profile photo, 640×640): [`telegram/avatar.png`](telegram/avatar.png)

## Dev: `@biorxiv_daily_dev_bot`

**Name**

```
bioRxiv Daily [DEV]
```

**About**

```
Test build of @biorxiv_daily_bot. May be offline or reset. Unofficial; not affiliated with bioRxiv or CSHL.
```

**Description**

```
Development bot for bioRxiv Daily, used for testing. It may be offline, misbehave or lose its data at any time.

Real users: @biorxiv_daily_bot

This is an independent, unofficial project. It is not affiliated with, endorsed or sponsored by bioRxiv or Cold Spring Harbor Laboratory (CSHL).
```

**Description picture**: [`telegram/description-dev.png`](telegram/description-dev.png)

**Botpic**: [`telegram/avatar-dev.png`](telegram/avatar-dev.png)

## Pictures

The sources are the SVGs in `docs/telegram/`. To regenerate a PNG after editing an SVG, render it with headless Edge (PowerShell):

```powershell
& "C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe" --headless=new --hide-scrollbars `
  --screenshot="$PWD\docs\telegram\avatar.png" --window-size=640,640 "file:///$PWD/docs/telegram/avatar.svg"
```

Use `--window-size=640,360` for the description pictures. Telegram crops the botpic to a circle, so keep the important content within about 250 px of the centre.
