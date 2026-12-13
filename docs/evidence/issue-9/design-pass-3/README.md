# Reader / kiosk screen hierarchy pass — evidence

Real client (`./gradlew runClient -Pequipment`, Xvfb + Mesa software GL, 1280×720), scripted by the dev-only `EquipmentShowcase`. `pair_*.jpg` = **before** (`e1a4777`, top) over **after** (this pass, bottom), same scene script and camera. `after_*.jpg` = this pass only (new scenes).

| file | what | real or forced |
|---|---|---|
| `pair_n3_kiosk_close` | kiosk: previously a wall of tiny text, now a passport pictogram + "Obtenez votre passeport" with country/flag in the header | kiosk look (France) **forced** on the client display |
| `pair_n4_reader_front_close`, `pair_r4_refused_no_passport_3m`, `after_s7_reader_real_refusal_close` | reader refusal: one status "Access denied" beside a large pictogram, no repeated paragraphs | **real** refusal (player without a passport; public status is generic) |
| `after_s5_reader_idle_close` | idle reader: passport pictogram + "Scan passport" | **real** idle state |
| `after_s1_FORCED_kiosk_luxembourg_{a,b,c}`, `after_s6_FORCED_reader_luxembourg_{a,b,c}` | a three-language country: each language takes its turn (dots show which) at full size | look **forced**, renderer real |
| `after_s2_FORCED_kiosk_custom_{a,b,c}` | a custom country with a long mixed Cyrillic/CJK/Latin name and languages with no bundled file: the name renders through the vanilla glyph fallback and is cut with an ellipsis rather than overflowing; text falls back to English | **forced** look |
| `after_s3_FORCED_kiosk_unassigned` | kiosk outside any country: ban pictogram + "Hors service" | **forced** |
| `after_s4_FORCED_kiosk_germany` | German look | **forced** |

## Not verified here
- Audio, dedicated server, two clients, MTR/Create coexistence beyond earlier notes. No manufacturer photographs were viewable from this environment (see the reference note); the layout follows the owner-supplied descriptions of easygate/SITA/IDEMIA (visual instruction, obvious document placement).
- `after_s2_FORCED_kiosk_cjk_name_zoom` (forced look, name "日本国 Ελλάδα", languages ja/en with no bundled ja file → English text) shows CJK and Greek rendering through the vanilla fallback; the earlier custom-name scene shows Cyrillic and the ellipsis cut.
