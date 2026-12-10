# Friday voice (F.R.I.D.A.Y., Qwen3-TTS voice clone)

English only. Qwen3-TTS has no Urdu or Hindi, so Friday never speaks Urdu. Urdu replies still use Piper Fasih/Aegis.

## Model

- Colab generation: Qwen/Qwen3-TTS-12Hz-0.6B-Base (free T4), package `qwen-tts`
- Live online path: the 1.7B model on the public Qwen3-TTS Space (server side, free, no key)
- App online contract: POST `{server}/api/tts` with JSON `{"text": ..., "provider": "friday"}` and header `X-Raees-Token`. Server returns raw s16le PCM 24 kHz plus `X-TTS-Rate`. The public Space URL lives in the server implementation, not in this app.

## Reference clip

- Source: https://www.youtube.com/watch?v=ASbgIVNuAV0 ("MCU: F.R.I.D.A.Y. Lines"), segment 1:32.4-1:38.3
- File: `friday_ref.wav` in this folder (566,478 bytes, 48 kHz mono, 5.9 s, sha256 `03cb7f92891e1a666856fcc7db1d481327c3e803556e0c78d0a4a613b4c4982f`)
- ref_text: "Scanning. Countermeasures ready. Mr. Stark is no longer connected. Not sure. I'm working on it."
- The full movie audio is NOT in this repo. Only this 5.9 s reference is bundled, for voice cloning only.

## Phrase pack

- `friday_pack.json` lists 32 phrases (key, file, text). Only `friday_01_hello.wav` is bundled so far. It speaks: "Hello, I am ready. All systems are online, sir. How may I assist you today?"
- The other 31 wavs are generated later in Colab from the same reference and dropped into this folder with the exact file names from the manifest. The player skips missing files, so the pack works with 1 file or 32.
- Playback order in the app: online Friday first, then exact phrase-pack match, then Piper (Fasih/Aegis by gender), then system TTS.
