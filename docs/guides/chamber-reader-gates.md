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
Limit: if a second door line stands within 6 cells beyond a chamber-layout gate's exit, the reader may be read as an entry-side reader of that pair; keep such lines further apart.

## Side walls
Glass partitions now join door housings (on their sides) and the reader. `/borderlink gate sidepanels <reader pos>` fills every open side cell between the entry and exit lines with glass (only into empty air, never into another lane's cells); an administrator who places a chamber-layout reader gets this automatically. `/borderlink gate info` and an admin's tap report remaining open cells. Open sides never put a lane out of service.

## Migration
Move an old reader from beside the entry line to beside the exit line to switch a gate over; nothing else changes. No data format changed.
