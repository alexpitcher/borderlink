# Immigration, visas and agreements — administrator guide

Everything here is done in the game: no commands, no JSON, no files. The design and the rules are in
[ADR 0008](../adr/0008-immigration-policy-agreements-authorizations.md).

## Open the editor
1. Right-click a **Country Administration** block and select your country on the map.
2. **Edit country → Rules → Immigration policy…**. (For a country that has not been saved yet the button is disabled: save the
   country first. A new country already runs *Passport Control*, so nothing else is needed to get started.)

The editor has eight tabs: **Policy**, **Rules**, **Groups**, **Visas & ETA**, **Citizenship**, **Agreements**, **Issued**, **History**.
Changes are a *draft* until you press **Save**; **Revert** drops them, leaving with unsaved changes asks first, and a policy saved
by someone else while you edit is refused as stale (reload and re-apply).

### Policy: presets, a readable summary, an example passenger
- **Open Borders** — nobody needs a document; travellers without one are admitted anonymously and recorded as such.
- **Passport Control** (default) — a valid passport is required, everyone is visa-free.
- **Regional Union** — a group of countries has free movement; everyone else is visa-free for a limited stay.
- **Controlled Immigration** — a visa is required unless a rule says otherwise; visas are offered.
- The right-hand column shows what the policy says in plain words and lists any **conflicts** (a nationality in two groups).
- **Example passenger**: pick a nationality, what they hold (nothing, a valid / expired / revoked / used authorization) and see,
  before saving, whether they would be admitted, on what basis, for how long, or why they would be refused.

### Rules and groups
- A **row** is a rule for one country or one group: free movement, visa-free (with a stay), ETA required, visa required,
  prohibited. The **fallback** covers every nationality no row covers.
- **Precedence**: an explicit country row beats a group row, which beats the fallback. If a nationality is in two of your groups
  the **first group in the list wins**; the editor says so. A country row of *prohibited* is never overridden by an agreement.
- Groups are yours: "Union" is just a name for a set of countries you choose. Nothing is hard-coded.

### Offers and citizenship
- **Visas & ETA**: which authorizations (tourist / work / transit visa, ETA, residence) your kiosks issue automatically, for how long,
  for what stay, and how many entries.
- **Citizenship**: who may get or replace a passport from your kiosks (residents only? holders of another nationality?).

### Agreements
**New agreement** opens an editor: name, parties, provisions (free movement, visa-free with stay, ETA, transit, recognise
permits — one direction or both), dates. Then, from the list:
- you propose for **your** country; every other party must **accept as the administrator of that country** — nobody can accept
  for someone else (a server operator can act for a party; each such action is audited);
- states: *proposed*, *scheduled* (everyone accepted, starts later), *active*, *expired*, *cancelled*, *declined*; buttons **Accept**,
  **Decline**, **Withdraw** (your own proposal), **Revise**, **Amend**, **Cancel**, **Leave** (immediate and one-sided: the others keep the
  provisions that do not involve you);
- an amendment needs everyone's acceptance again; the current terms apply meanwhile.
- **Accept applies to the terms you were looking at.** If they were revised or amended after you opened them, the accept is refused with a notice and the screen refreshes; read the new terms and accept again.

### Issued
All authorizations your country issued (active, expired, revoked, exhausted), a **revoke** with a reason, **grant residence** to a
player, and **restrictions** (refuse one named person) with an optional end date.

### History
The last 20 saved versions with who and when. **Restore** loads one into the Policy tab as a draft you can review and save.

## Passengers
At a **Passport Kiosk** hold a passport and right-click: the kiosk shows what your country needs from your nationality (visa,
ETA, nothing) and offers exactly those. The authorization is issued at once and lives on the server; single-entry authorizations
are used up **only when you have actually passed through the gate**. A refusal tells you what to do (for example "get an ETA at
a kiosk of that country"), never why in terms of anyone's private data.

### Your passport booklet and the self-service terminal
- **Right-click the passport** to open the booklet: Identity, Visas, Travel stamps (completed entries/departures only; a refusal or an
  unseen departure leaves no stamp), Statistics and Settings. Only the holder's own records are ever shown; a copied or someone
  else's passport opens nothing. Click a stamp for the in-game receipt of that crossing.
  The receipt has a **Print** button: it hands you a paper **Border receipt**, a souvenir of that one crossing (checkpoint, authority, route, time,
  passport number, stay-until date and a short reference). It is cosmetic only: no gate, reader, kiosk or policy accepts it, it carries nothing
  the server reads back, you can only print a crossing on your own record, and printing the same crossing again while you carry it gives you
  nothing more. If you give the item away, whoever holds it can read what you chose to print.
- **Right-click a Passport Kiosk** (empty hand, or holding a passport) for the terminal: apply for your first passport, **renew** within 30 in-game
  days of expiry, **report lost** (the old booklet is cancelled for good, history and visas carry over), apply for visas and ETAs,
  **check a journey** (what you would need, and the nearest open lanes that take your nationality) and read a country's requirements.
  A preview is advice: the gate decides again when you scan.
- Expiry reminders are private, once per stage, and can be turned off in the booklet's Settings.

## Border Management (BMS)
- **Entries / Refusals / …**: select a row to see the **policy revision** and **basis** of the decision and the authorization it used.
- **Visas & stays**: authorizations of your countries; **Revoke** (reason required). The second view lists **possible
  overstays**: entries whose stay has ended with *no recorded departure*. That is **not** proof the person is still there — they may
  have left a way BorderLink cannot see — so nothing is done automatically.
- A hand-bound (command/datapack) gate shows up in **Checkpoints** like any other.
- Export is a stable snapshot: events arriving while it downloads never duplicate or skip a row, and a very large export says it was capped.

## For server owners
- Policy, agreements and authorizations are saved with the world (schema 4; older saves load unchanged).
- Time: authorizations and agreements use **real UTC**; passports keep counting **game days**. See the ADR.
- An empty or malformed record is skipped and reported at load, never fatal.
