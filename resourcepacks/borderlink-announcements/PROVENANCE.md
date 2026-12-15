# Audio Provenance & Licensing (`borderlink-announcements`)

All audio clips in `resourcepacks/borderlink-announcements` are generated from editable sources (`scripts/announcements/build_pack.py` and `voice-scripts.json`) using open-licensed synthesis and datasets:

1. **National Station Chimes (`assets/borderlink_announce/sounds/chime/*.ogg`)**
   - **Source:** Synthesised procedurally from additive sine partials and exponential envelopes in `scripts/announcements/build_pack.py`.
   - **Originality:** Original note intervals and timbres; no recorded samples or operator jingles (SNCF, National Rail, DB, ÖBB, SNCB, Iarnród Éireann, CFL) are copied or imitated.
   - **Licence:** MIT (BorderLink project licence).

2. **Spoken Multilingual Station Announcements (`assets/borderlink_announce/sounds/voice/<locale>/*.ogg`)**
   - Synthesised via **Piper TTS** (`MIT` licence, `https://github.com/rhasspy/piper`) from `voice-scripts.json` using open-licensed, consented single-speaker models, preceded by the corresponding BorderLink chime and mastered to `-21 dBFS` RMS / `< -2.5 dBFS` peak at 44.1 kHz mono Ogg Vorbis:
     - **English (`en`, `en_GB-cori-high`)**: Voice of Cori Samuel (LibriVox recordings, `https://librivox.org`), model card at `https://huggingface.co/rhasspy/piper-voices/blob/main/en/en_GB/cori/high/MODEL_CARD` — **Public Domain**.
     - **French (`fr`, `fr_FR-siwis-medium`)**: SIWIS French Speech Synthesis Database (`https://datashare.is.ed.ac.uk/handle/10283/2353`, University of Edinburgh / University of Geneva / Idiap; finetuned from Hi-Fi TTS reader 92, OpenSLR 109) — **Creative Commons Attribution 4.0 International (`CC-BY-4.0`)**. Attribution: *SIWIS French Speech Synthesis Database (Honnet et al., 2017) and Hi-Fi Multi-Speaker English TTS Dataset (Bakhturina et al., 2021), licensed under CC BY 4.0.*
     - **German (`de`, `de_DE-kerstin-medium`)**: Kerstin German Voice Dataset (`https://github.com/OHF-Voice/voice-datasets`; finetuned from Hi-Fi TTS reader 92, `CC-BY-4.0`) — **CC0-1.0 Public Domain Dedication** (base model attribution: *Hi-Fi Multi-Speaker English TTS Dataset, Bakhturina et al., 2021, CC BY 4.0*).
