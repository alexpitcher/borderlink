# Gates with the reader inside the chamber

## Sequence
1. The entrance rests **open**, the exit **closed**.
2. One passenger walks in; the entrance closes behind them.
3. They hold their passport and right-click the reader, which stands beside the **exit** door line and faces them.
4. Existing placement/scan/verification animations play; the document and destination checks are unchanged.
5. Approved: the exit opens, the crossing is recorded once they are seen beyond it. Refused: the entrance reopens and they walk back out. The refusal is recorded in the BMS like any other.

If nobody presents a passport within 20 s (2 x `admitTimeoutTicks`) the entrance reopens. Two people at once: the entrance stays open ("one at a time"). Redstone emergency, admin reset, closure/maintenance, broken geometry and a server restart all release through the entrance. The reader does nothing for a player outside the chamber.

## Building one
Same blocks as before. Put the reader beside the **exit** door line (same side rule as before: `doors_left`, `width`, `facing` = direction of travel). The assembler recognises this layout when the reader is *not* valid as an entry-side reader. Existing gates (reader beside the entry line) are tried first and are never reinterpreted: they keep the original scan-first sequence and rest closed.
Lanes built in line: if a second door line stands within 6 cells beyond a chamber-layout gate's exit, that reader could be read two ways (as the exit-side reader of its own lane, or as the entry-side reader of a lane made of the gap and the next door line). It no longer guesses (ADR 0010): a reading whose doors another lane owns is unavailable, and a reader that still has two possible readings refuses admission with *"could serve the lane ahead of it or the lane behind it"* until the next lane has its own reader (its doors then have an owner), or the lanes are more than 6 cells apart. Readers that were installed before this check keep the original entry-side reading.

## Who owns a door
Every door belongs to exactly one lane: the first controller whose complete lane includes it claims it automatically (nothing to configure) and the claim is saved with the door. A second reader that reaches the same door reports *"a door of this lane already belongs to the lane controlled by the reader at x, y, z"* and stays out of service instead of fighting the first. Removing a reader opens and releases only its own doors; a lane in line with it, next to it or opposite it is never touched. A copied or pasted lane that still carries the original's claims takes its own doors afresh, because the original does not reach them.

## Side walls
Glass partitions now join door housings (on their sides) and the reader. `/borderlink gate sidepanels <reader pos>` fills every open side cell between the entry and exit lines with glass (only into empty air, never into another lane's cells); an administrator who places a chamber-layout reader gets this automatically. `/borderlink gate info` and an admin's tap report remaining open cells. Open sides never put a lane out of service.

## Migration
Move an old reader from beside the entry line to beside the exit line to switch a gate over; nothing else changes. No data format changed.

## Building a lane in one click

The **Checkpoint Builder** (creative tab, operators and country administrators) places a complete lane: doors, the reader on the
correct side, glass side panels and an overhead indicator.

1. Hold it and face the way passengers will walk.
2. Right-click in the air to choose *Standard* or *Accessible*, the layout (reader at the exit, the current layout, or at the entry,
   the original one), the length between the doors (1-6) and which side the reader stands on.
3. Aim at a floor cell and look at the outline: cyan are doors, amber the reader, light blue the side panels, purple the indicator,
   green the chamber. **Red** means something is in the way (the action bar says what and where); nothing is ever overwritten.
4. Right-click. The lane is registered and numbered in its facility straight away; choose its direction in the dashboard once.

Where you may build follows where you may administer: a country administrator can build only in their own country.

## Finding out what is wrong: the Checkpoint Inspector

Right-click any door, reader, side panel or overhead indicator with the **Checkpoint Inspector** (creative tab). It prints, in chat:
which lane the piece belongs to; the lane's facility and number, identity, governing country and checkpoint; its layout, width and
length; each door and who owns it; whether the side walls are closed; how many indicators hang above it; and, for every fault, the
reason and what to change (a missing or narrow door line, an obstructed chamber, an unpaired accessible door, a reader that could
belong to two lanes, a door another reader already operates). A door no reader reaches, or a piece that two lanes could claim, is
named as such. It changes nothing and is limited to operators and administrators of the country the lane stands in.
