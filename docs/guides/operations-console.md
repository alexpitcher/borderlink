# Border Operations Console

Take **Border Operations Console** from the BorderLink creative tab, or use `/give @s borderlink:operations_console`.
Leave a three-wide, two-deep area clear, with headroom and a path behind the chair. Face the direction you want to
look while seated and place the centre of the display row. The chair and side returns extend towards you.
Removing a part dismantles the assembly. The seat is for one person; each desk has its own settings.

## Configure it

**Sneak and right-click with an empty hand** on any part. An unconfigured console also opens setup on ordinary use.
The three buttons at the top cycle the left, centre and right displays independently. The default is **Live register /
Gate control / Incidents**. Below, select targets by name. Select several individual gates or several checkpoints to
make a group (up to 32); switching type replaces the selection. Facilities and countries are single choices. Global
requires a server administrator. Use the arrows for more targets and **Done** to apply. **Cancel** leaves settings alone.

The console looks for registered crossings within 32 blocks in this dimension **once**, at placement. It groups
lanes by facility, otherwise by checkpoint, including staffed booths. A single authorised match wins. If there is
no unique match, it uses the local country if authorised; otherwise it asks you to configure the desk. Moving gates
doesn't change the stored choice. A copy at another position gets a new identity and needs setup.

The server checks your authority over the existing and proposed settings, the actual desk, distance and whether
someone else is using it. Setup expires after two minutes. Reopen if someone changed the desk while you were editing.
For large installations, setup lists up to 256 targets. An operator seated at the desk can also run
`/borderlink console 012 checkpoint:borderlink_example:borealis_to_aurelia`. Digits `0`, `1`, `2` name the three
pages in default order. Scope forms are `gate:<uuid>`, `checkpoint:<id>`, `facility:<uuid>`, `country:<id>` or
`global`; separate group members with commas and repeat the prefix.

## Operate it

Right-click to sit. Look freely, then right-click a monitor to zoom in and release the pointer. Click the physical
display, scroll to page, and press **Esc** or right-click to return to free look. Dismount normally to leave the chair.
The focus screen owns only the pointer: the text, diagrams and hit targets are on the actual angled surfaces.

* **Live register** shows the newest seven matching records first. Filter by outcome or security classification.
  Select a row to inspect that event and its gate. Times are UTC; missing times are not guessed.
* **Gate control** shows six lanes per page. Select a lane for its controls. `OPEN` means ready for a new passenger,
  not that both doors are physically open. Active transactions, emergency, hold, administrative overrides, unloaded
  chunks and stale identities are separate states. A desk doesn't load chunks to bring a gate online.
* **Incidents** shows the current selection. Click the pending count to see the queue and select a refusal. Scroll
  for older incidents. Physical **ACK** and on-screen **Acknowledge** update the shared, audited workflow, not the
  decision, passport, physical alarm or admission hold. **Mute** affects the current desk session only.
  [Local alarm equipment](security-incidents.md) does not acknowledge incidents. Unacknowledged records remain
  available after the alarm stops and through restarts until the server prunes the underlying record.
* **Close / suspend**, **Maintenance** and **Safe reset** require confirmation on the selected gate within eight seconds.
  **Reopen** is immediate. The [BMS](border-management.md) applies and audits operations; the gate controller still
  manages emergency precedence and passenger return. Unloaded and stale gates cannot be operated here.

Only the seated, authorised player receives the private pages. Other clients see dark glass, not passenger records.
This workstation doesn't replace the terminal's other tabs. Both client and server need the new network protocol (10).

## Implementation boundary

`io.github.alexpitcher.console` contains the local coordinate frame, physical surfaces, transient mount and
`ConsoleProvider` contract. The station registers a placement context function and creates a fresh subscription
for each seat occupant. The provider is responsible for its own permissions, command validation and data sources.
Only the border provider is registered. The border adapter binds the frame to a Forge block, projects the camera
ray onto the same surfaces used to draw pages, and sends changed, bounded snapshots to one player. Screen artwork
in `assets-src/console-concepts` is never read at runtime.

`BorderEventRecordedEvent` invalidates the subscription after a new record. History and outstanding incidents
come from scoped `BorderLedger.query` calls using `SecurityAlarm.incidentKind`; no replay or second alarm engine.
The ledger removes acknowledgement IDs with their events. Acknowledgements are stored separately from the immutable
event records. Gate changes go through `BmsService.handle`, not raw door updates.

Design reference: Setpoint at [a6f9278](https://github.com/ParadiseArchive/setpoint/tree/a6f9278f663bfebd4c80275aea98646a11adffa3)
([MIT](https://github.com/ParadiseArchive/setpoint/blob/a6f9278f663bfebd4c80275aea98646a11adffa3/LICENSE),
licence blob `b7fdeede6aa7f41b956111ed386cd90941eec6c9`). Its disposable seat and separate world-space labels
informed the design. No Setpoint code, models, sounds or textures were imported. The newer rendering API and
menu were not backported. The console uses the existing Barlow signage font and Minecraft UI sounds.
