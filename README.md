# GP Per Hour

_Track your gp/hr across various trips and save your sessions for later viewing._

GP Per Hour is a comprehensive money making tracker, that will accurately calculate your gp/hr by combining your profits and losses over time for any activity.

What makes this more accurate than any other profit tracker? 
- Tracks loss of charge components from weapons, armor, and utility items (Trident, blowpipe, crystal armor, blood essence etc.)
- Keeps track of items in containers (Looting bag, herb sack, etc.)
- Ability to assign value to untradeable items (Tokkul, crystal shards, etc.)

## UI

### Trip Overlay

See your gp/hr at glance, and hover your mouse over the overlay to see more details about the current trip. A trip is automatically started/ended whenever you visit a bank.

![totalandledger_2](https://github.com/MosheBenZacharia/GP-Per-Hour/assets/12495920/9a26e8b2-7b39-4499-aac0-d405e1bb251e)



### Session Panel

View your gp/hr averaged across various trips, and save a group of trips to the session history.


![sessionpanelguide_2](https://github.com/MosheBenZacharia/GP-Per-Hour/assets/12495920/f078bfe0-3c05-4e12-994a-b4a87624f34b)


### Gold drops

View fake XP drops that are created whenever a profit or loss occurs.

<img width="341" alt="Screenshot 2023-09-18 at 7 43 16 PM 1" src="https://github.com/MosheBenZacharia/GP-Per-Hour/assets/12495920/e7d6f834-07ed-4d24-9a78-810018532ffe">


## Tracking Features

### Weapons and Armor Tracking

Automatically tracks charges used by weapons and subtracts charge components.

Supported items:
- Warped Sceptre
- Trident of the seas
- Trident of the swamp
- Abyssal tentacle
- Crystal halberd
- Crystal bow
- Crystal helm, crystal body, and crystal legs
- Tome of fire and tome of water
- Scythe of vitur
- Sanguinesti staff
- Arclight
- Craw’s Bow / Webweaver Bow
- Viggora’s Chainmace / Ursine Chainmace
- Thammaron’s Sceptre / Accursed Sceptre
- Bow of faerdhinen
- Serpentine helm
- Tumeken's shadow
- Toxic blowpipe
- Amulet of Blood Fury

Unsupported items:
- Iban’s staff (ambiguity on charge cost)
- Blade of saeldor (needs testing)

### Utility Charge Tracking

Automatically tracks components from common utility items.

Supported items:
- Kharedst memoirs
- Ash sanctifier
- Blood essence
- Bottomless compost bucket

<img width="447" alt="blood" src="https://github.com/MosheBenZacharia/GP-Per-Hour/assets/12495920/5b0babf3-3c5a-49f3-bd94-8a82f8ab21b3">


### Container Support

Automatically tracks items stored inside containers.

Supported items:
- Looting bag
- Fish barrel
- Gem bag
- Herb sack
- Heavy bonesack
- Log basket
- Seed box
- Coal bag
- Dizana's quiver (extra ammo slot, plus sunfire splinter charges on the charged quiver)

Unsupported containers:
- Forestry kit (Widget check)
- Plank sack (Lack of game messages)
- Essence Pouches (Complexity)

<img width="530" alt="fishbarrel" src="https://github.com/MosheBenZacharia/GP-Per-Hour/assets/12495920/213778c4-3e8c-4364-92b4-0ad18bc7a751">


### Reward Chest Support (NEW)

Automatically tracks items banked via the reward interface

Supported rewards:
- Chambers of Xeric (COX)
- Tombs of Amascut (TOA)
- Theatre of Blood (TOB)
- Drift Net Fishing
- Fortis Colosseum
- Lunar Chest
- Fishing Trawler
- Wilderness Loot Chest

Thanks to https://github.com/BR- for adding this!

### Death Cost Support

When "Track Death Costs" is enabled (on by default), the fee for reclaiming items from a gravestone or Death's Office is counted as a coin loss for the current trip. The fee is paid from your bank or Death's coffer, so it would otherwise be missed.

### Untradeable Item Support

Provides config options to assign value to various untradeable items using their commonly traded counterparts.

- Supported items:
    - Tokkul
    - Crystal shards and crystal dust
    - Mermaid’s tears
    - Stardust
    - Unidentified minerals
    - Golden nuggets
    - Abyssal pearls
    - Hallowed marks

<img width="242" alt="untradeableconfig" src="https://github.com/MosheBenZacharia/GP-Per-Hour/assets/12495920/22e299d4-6f27-4292-95d6-6ad1e3acca83">

