# Raees Android - Setup Guide (Roman Urdu)

Raees aapke Android phone par Jarvis jesa assistant aur launcher hai.
Ek hi APK me do cheezein hain: Assistant (bolna, sunna, tasks) aur Launcher
(poora home screen, Jarvis HUD ki shakal me).

## LOCKED BRANDING: Raees by Junaid Nazeer

Launcher aur app par hamesha, bara, glowing text dikhta hai:

**Raees by Junaid Nazeer**

Ye text hardcode hai, kabhi change nahi hota: na settings se, na update
se, na server se. Glow animation ke sath chamakta rehta hai.

## Install kaise karein

1. GitHub release se `app-debug.apk` download karein (repo: Jaani2634/raees-android, Releases).
2. Phone par APK par tap karein, "Install" karein. Agar phone kahe ke unknown
   sources allow karein, to us app ke liye allow kar dein.
3. Raees kholein, pehli dafa ye permissions mangega, har ek ki wajah screen
   par likhi hogi:
   - Mic: aapki awaz sunne ke liye
   - SMS: message parhne aur bhejne ke liye, sirf aapke kehne par
   - Contacts: naam se call karne ke liye
   - Calendar: events se yaad dilae ke liye
   - Music: aapke phone ke gaane chalane ke liye
   - Notification: hamesha sunne wali service dikhane ke liye
4. Settings me Raees dashboard wala token ek dafa likhein. Token phone me
   encrypted save hota hai, kabhi bahar nahi jata, backup me bhi nahi jata.
5. Offline voice model: app me "Offline model download karein" par tap karein,
   WiFi par lagbhag 40 MB download hoga. Is ke baghair offline sunna
   nahi chalega.
6. Offline brain model: Settings me "Offline brain model download karein"
   par tap karein, WiFi par lagbhag 1 GB download hoga. Is ke baghair
   LiteBrain chalta hai (neeche dekhein).

## Launcher kaise banayein

1. Raees kholein, "Launcher banao" par tap karein.
2. "Default launcher banao" par tap karein, Android khud puchega ke kaunsa
   launcher chahiye, Raees choose karein.
3. Wapas purane launcher par jana ho to Settings, Apps, Default apps,
   Home app se badal lein. Raees kabhi khud ko zabardasti default nahi banata.

## YouTube se song play aur remote command

- Bolein "YouTube par gaana chalao" ya "YouTube par Atif Aslam chalao",
  Raees YouTube app me search khol deta hai. YouTube app na ho to
  browser me YouTube khulta hai. Raees YouTube ke andar autoplay ya
  background play force nahi karta, wo YouTube aur Premium setting
  par depend karta hai.
- Remote command: laptop ya dashboard se kahein to phone par song
  chale, phone door ho to bhi chalega, bas phone online ho aur Raees
  app install ho. Phone har 15 minute par server se poochta hai ke
  koi naya command hai ya nahi. Push (FCM) nahi use hoti, kyunke us
  ke liye Google project aur key chahiye hoti.
- **Honest note:** Raees server v4 me `/api/phone/commands` endpoint
  abhi nahi hai. Phone side poora tayyar hai, lekin jab tak server
  par ye endpoint na bane, remote command kaam nahi karega. Server
  404 de to phone khamoshi se ruk jata hai, baar baar retry nahi
  karta. Endpoint ka contract ye hai:
  - `GET {server}/api/phone/commands` (header X-Raees-Token) wapas
    deta hai `{"commands": [{"id": "1", "type": "play_youtube", "arg": "Atif Aslam"}]}`
  - Types: `play_youtube`, `play_song`, `stop_music`, `sleep_timer`,
    `speak`, `wifi`, `bluetooth`
  - `POST {server}/api/phone/commands/{id}/done` se command poora
    hone ki khabar milti hai.
- Settings me "Remote commands" on/off kar sakte hain.

## News briefing: aaj ki khabrein

- Bolein "khabrein sunao" ya "aaj ki news sunao", Raees Google News
  RSS se Pakistan ki top stories aur Pakistan ki khabrein la kar top
  5 sunata hai.
- Online ho to fresh khabrein aati hain aur phone me cache ho jati hain.
- Offline ho to cached khabrein sunata hai aur saaf kehta hai ke
  "ye purani khabar hai, (date) ki hai". Cache khali ho to saaf
  kehta hai ke khabrein nahi mil sakti.

## WiFi, Bluetooth, Playit aur sleep timer

- WiFi: "WiFi se connect karo" bolein to Raees saved network se
  connect karta hai. Android 10+ par suggestion API use hoti hai:
  system ko suggestion diya jata hai, system khud connect karta hai
  jab network range me ho, turant force connect nahi hota. Is liye
  Raees WiFi panel bhi kholta hai. Naya network aur password user
  khud WiFi settings me dalta hai, Raees password nahi mangta.
  Saved networks ki list ke liye Android 10+ par location permission
  chahiye hoti hai.
- Bluetooth: "Bluetooth se speaker connect karo" bolein to Raees
  pehle se paired device se connect karta hai. Naya pair karna user
  khud Bluetooth settings se karega. Connect best-effort hai:
  Android ka public API A2DP connect nahi deta, is liye pehle
  setActiveDevice, phir hidden connect try hota hai. Kuch phones
  par system khud connect kar deta hai, kuch par nahi. Raees saaf
  batata hai ke connect hua ya nahi.
- Playit: "Playit me gaana chalao" bolein to Raees Playit player
  (com.playit.videoplayer) khol kar wo file chalata hai. Playit
  install na ho to Play Store khulta hai.
- Sleep timer: "sleep timer lagao" bolein to 30 minute ka timer lag
  jata hai, ya "45 minute sleep timer" bolein to utna. Time par
  Raees playback rok deta hai, apna player bhi aur doosre player ko
  pause ka signal bhi bhejta hai. **Note:** Playit ke andar ka timer
  direct set karna Playit par depend karta hai, us ka koi public
  API nahi hai. Is liye Raees ka apna timer playback rokne ka
  tareeqa hai, Playit ke andar timer lagane ka nahi.

## Logic samajhna: multi-step aur if-then

- Multi-step: "pehle wifi on karo phir gaana chalao" ya "pehle
  khabrein sunao phir youtube par gaana chalao". Steps aik aik karke
  chalte hain, har step bol kar bataya jata hai: "Step 1: wifi",
  "Step 2: gaana".
- If-then: "agar battery kam hai to torch band karo". Shart on-device
  check hoti hai: battery kam (20% se kam), wifi on/off, subah/shaam/
  raat, online/offline. Shart poori na ho to plan ruk jata hai aur
  saaf bataya jata hai ke shart poori nahi hui.
- Online ho to complex reasoning Raees server (Gemini) se hota hai,
  jo normal chat flow se jata hai. Offline ho to chhota model /
  LiteBrain simple logic chalata hai. Har task ke steps dikhte hain
  aur Raees batata hai ke kya kar raha hai.

## Languages: online aur offline

### Online (100+ languages)

Online ho to Google STT + Gemini 100 se zyada languages samajhte
hain. Settings me voice language choose karein: Urdu, English,
Punjabi, Saraiki, Hindi, Arabic, Farsi, Bengali, Spanish, Portuguese,
French, German, Turkish. Raees usi language me sune aur usi me jawab
dega. Saraiki online bhi Urdu STT par chalti hai, kyunke Google STT
me Saraiki ka apna locale nahi hai, aur Gemini Saraiki ko Urdu ke
zariye samajhta hai.

### Offline (Saraiki, Urdu, Punjabi, English)

| Language | Offline STT model | Haqeeqat |
|---|---|---|
| English | vosk-model-small-en-us-0.15 (40 MB) | Asal Vosk model, poora kaam karta hai |
| Urdu | Farsi chhota model fallback (53 MB) | Urdu ka Vosk model nahi milta, is liye Farsi model fallback hai |
| Punjabi | Farsi chhota model fallback (53 MB) | Punjabi ka Vosk model nahi milta, is liye Farsi model fallback hai |
| Saraiki | Urdu fallback (asal me Farsi model, 53 MB) | Saraiki ka apna dedicated offline STT/TTS model kahin nahi milta |

**Sach baat, saaf likhi hai:** Saraiki ka apna dedicated offline
STT/TTS model kahin nahi milta, is liye Saraiki ke liye Urdu model
fallback hoga, kyunke Saraiki Urdu aur Punjabi ke bohat kareeb hai,
is se Saraiki ki zyada baat samajh aa jayegi, lekin 100% nahi. Urdu
aur Punjabi ke models bhi Vosk format me nahi milte: official Vosk
list aur web search se verify kiya ke Urdu/Punjabi ke ASR models
sirf Whisper/wav2vec2 format me milte hain, jo vosk-android par
nahi chalte. Is liye teeno languages ke liye Farsi chhota model
fallback hai, kyunke Farsi bhi Perso-Arabic script hai aur in
languages ke bohat kareeb hai. Roman Urdu / Roman Punjabi / Roman
Saraiki commands English model ke keyword se bhi pehchane jate hain.
Urdu-script commands (کال، گانا، میسج، کھولو، تلاش، ٹارچ، الارم، وقت)
bhi pehchane jate hain.

TTS ke liye Android TextToSpeech ki Urdu, Punjabi aur English
voices hain. Saraiki ke liye Urdu voice fallback hai, kyunke
Saraiki ki apni TTS voice Android par nahi milti.

**Agla step (abhi implement nahi):** Urdu aur Punjabi ke liye asal
offline model Whisper multilingual hai (ggml-base.bin, 141 MB,
HuggingFace ggerganov/whisper.cpp repo se), jo Urdu aur Punjabi
dono samajhta hai. Us ke liye whisper.cpp ka native integration
chahiye, jo is version me nahi hai. Ye README me is liye likha hai
taake pata ho ke asal hal kya hai, aur koi ghalat dawa na ho.

## Security: fingerprint, PIN, voiceprint, audit log

- Sensitive kaam (call, SMS, settings, screen lock) se pehle
  confirmation hoti hai, user ke choose kiye hue tareeqe se:
  **Fingerprint** (BiometricPrompt), **PIN**, ya **Voiceprint**.
  Settings me "Sensitive confirm" se choose karein.
- Fingerprint: BiometricPrompt dikhta hai, ungli lagayein, match
  ho to kaam hota hai. Fingerprint ka data kabhi app ke paas nahi
  aata, match Android system ke andar hota hai.
- Fallback: BiometricPrompt me "PIN use karein" ka button hota hai,
  us par PIN dialog khulta hai. Fingerprint sensor na ho ya koi
  fingerprint enroll na ho to seedha PIN hi hota hai.
- Voiceprint: 3 dafa "Raees" bol kar awaz enroll karein, phir
  sensitive kaam se pehle awaz match hoti hai. Ye bank-grade
  verification nahi hai, ek simple on-device voiceprint check hai.
  Ajnabi awaz par sirf basic jawab milte hain, call/SMS/settings
  band ho jate hain, aur 3 ghalat koshish par app 15 minute lock
  ho jati hai.
- App PIN: 4-6 digit, SHA-256 hash + salt se save hota hai, kabhi
  plain text me nahi. 5 minute inactivity par app auto-lock hoti
  hai, PIN se khulti hai.
- Audit log: Settings se dekhein ke kis ne kya kaha aur kya kiya,
  owner ya stranger, allow hua ya refuse.

## Intruder detection (ghalat koshish par photo + screenshot)

- Ghalat PIN, fingerprint ya awaz se koi mobile ka access lene ki try
  kare to app front camera se us ki photo leti hai aur screen ka
  screenshot leti hai. Dono phone me save hote hain, intruder gallery
  me dekhe ja sakte hain. Device lock par ghalat password par bhi try
  hoti hai.
- Photo sirf tab banti hai jab camera permission mili ho. App ke andar
  fail (PIN/biometric/voice) par photo hamesha try hoti hai, kyunke app
  foreground me hoti hai. Background se (device lock fail) camera kabhi
  kabhi system block kar deta hai, tab sirf record aur notification
  banta hai, photo nahi.
- Screenshot ke liye ek dafa MediaProjection permission chahiye, user
  khud settings se deta hai. Permission na ho to screenshot nahi banta.
  Phone restart ya app band ho to permission dobara deni hoti hai.
- WhatsApp: settings me apna WhatsApp number save karein (country code
  ke sath digits). Gallery se photo WhatsApp par bheji ja sakti hai:
  intent se WhatsApp khulta hai, photo attach hoti hai, user khud Send
  dabata hai. Direct API send mumkin nahi hai, is ke liye WhatsApp
  Business API chahiye hoti hai. WhatsApp install na ho to photo
  gallery me rehti hai aur notification aati hai.
- Yaad dilana: koshish ke 2 ghante baad notification aati hai, aur agle
  din app khulte hi dialog batata hai ke kisi ne try ki thi.
- Dobara wahi banda: photo ka chhota average hash compare hota hai,
  milta julta ho to "wahi banda lagta hai" likha jata hai aur full
  screen warning dikhti hai: "Ruk jayein, aapki live photo aur
  screenshot save ho rahi hai", aur app 15 minute lock rehti hai. Ye
  face recognition nahi hai aur 100% yaqeen nahi deta, roshni aur
  angle badle to match nahi hoga.
- Privacy: photos sirf is phone par save hoti hain, kabhi cloud par
  upload nahi hoti, sirf user ke apne WhatsApp number par jati hain
  jab wo khud bhejne ko kahe. Intruder detection settings se band bhi
  ki ja sakti hai.

## Screen lock

- "Screen lock karo" bolein to Raees screen lock kar deta hai, lekin
  sirf tab jab device admin on ho. Device admin user khud Settings
  se on karta hai, app khud ko admin nahi bana sakti.
- **Unlock nahi kar sakta:** Android secure lock ko bypass karne
  nahi deta, koi app PIN/pattern/fingerprint lock ko khud nahi khol
  sakti. Sirf lock karna mumkin hai.
- Lock screen par Raees dikh sakta hai: proactive ya routine se
  khule to lock screen par dikhta hai, ye lock kholna nahi hai.

## State animations (har state ki alag animation)

| State | Animation |
|---|---|
| Tayyar (idle) | Reactor dheere ghoomta hai, halki pulse |
| Sun raha hai | Reactor tez ghoomta hai, mic ring chamakti hai, dots ghoomte hain |
| Bol raha hai | Core pulse karta hai, waveform bars nachte hain |
| Soch raha hai | Chhota spinner tez ghoomta hai |

Bolte waqt waveform mic ki awaz se chalti hai, online Google STT se
onRmsChanged aata hai, offline Vosk se audio level aata hai.

## Emotion: har jawab ke sath feeling

Har jawab ka emotion tag hota hai: khush, udaas, excited, serious, gussa.
Is se teen cheezein badalti hain:

- TTS ki pitch aur rate: khush tez aur halki awaz, udaas dheemi aur gehri
- Reactor ka color: khush hara, udaas neela, excited amber, serious cyan, gussa laal
- Chat me emotion label

Emotion offline bhi kaam karta hai, keyword se pehchana jata hai.

## Task narration (har task bol kar batata hai)

Jab koi task chalta hai to Raees us doran bhi baat karta hai:

- Call: "Call laga raha hun" phir "Dialer khol diya, call aapke haath me hai"
- SMS: "SMS tayyar kar raha hun" phir confirm karne par "SMS bhej diya"
- Gaana: "Gaana chala raha hun" phir "Gaana chala diya"
- Search: "Search kar raha hun" phir "Search khol diya"
- Torch, alarm, volume: start aur finish dono par status

Har task ke start, progress aur finish par ek chhota spoken message
aur screen par status line hoti hai. Koi task khamoshi se nahi hota.

## Offline smart brain (LLM)

Phone par hi Qwen2.5-1.5B-Instruct Q4_K_M GGUF model chalta hai,
llama.cpp Android se. Model APK me bundle nahi hai, pehli dafa app
ke andar se download hota hai, progress dikhta hai.

**Real limits, chhupaye nahi:**

- Model lagbhag 1 GB hai, download WiFi par karein, 1.4 GB khali jagah chahiye.
- 6 GB RAM par behtar chalega. 4 GB ya kam RAM par model load ho sakta
  hai lekin jawab slow honge aur app band bhi ho sakti hai.
- Budget phone par jawab slow honge, kuch second se 30 second tak.
- Lambi baat me context chhota hai (2048 tokens), model chhota jawab dega.
- Pehli dafa model load hone me 10-20 second lag sakte hain.
- Urdu samajhta hai lekin Roman Urdu par English jesa nahi, is liye
  chhote aur saaf jawab deta hai.

**Lite mode:** Settings se lite mode on kar sakte hain, phir LLM load
nahi hota, sirf LiteBrain chalta hai, jo halka hai aur har phone par
tez chalta hai. LiteBrain templates + memory + waqt se jawab deta hai.

## Memory: on-device, seekhna aur ideas

- Saari baatein phone ki Room database me save hoti hain, server par
  nahi jati jab tak online sync on na ho.
- Har raat 02:00 par daily summary job chalta hai: din ki baaton se
  yaadein nikal kar memory me save karta hai, jaise "mera naam",
  "mujhe pasand hai", "yaad rakhna".
- Online ho to yaadein Raees server se sync hoti hain (POST /api/memory),
  offline ho to local hi rehti hain.
- Har din ek naya idea: local templates + pehli baaton se banta hai,
  online ho to server se bhi naya idea aata hai.
- Proactive talk: Raees din me 3 dafa khud baat shuru karta hai,
  subah briefing, dopahar yaad dilae, raat plan. Settings se band kar
  sakte hain.

## Khudkaar kaam (autonomous) aur SAFETY RULE

Raees khud se kaam karta hai, bina poochhe, offline bhi:

- Routines: raat 23:00 par phone silent, subah 07:00 par silent khatam
  aur briefing bolna, battery low ho to power save batana.
- Auto reminders: calendar events se 30 minute pehle, SMS me waqt ho
  to us waqt, baaton me "yaad dilae" ho to us waqt.
- Auto organize: photos, files aur apps sort karne ka suggestion,
  user ki haan par karta hai.
- Auto learn: roz ki aadat se seekhta hai, jaise roz shaam ko gaane
  sunta hai to gaane ka waqt batata hai, roz ek hi shakhs ko message
  karta hai to draft bana deta hai. Aadat 3 din repeat ho to hi seekhta hai.
- Auto backup: har roz raat ko memory aur settings ka backup phone
  ke andar ban jata hai.
- Proactive talk: din me 3 dafa khud baat shuru karta hai.

**SAFETY RULE, sab se zaroori:**

Jo kaam bahar jata hai wo khudkaar NAI hoga: SMS bhejna, call karna,
paise wala kaam, kuch post karna, kuch delete karna. Ye hamesha pehle
user se poochha jayega, ya user ki pehle se di hui permission se hoga.

Baaki andar wale kaam, jaise reminder, organize, routine, backup,
seekhna, khudkaar honge, aur user in ko settings se band kar sakega,
aik saath ya aik aik karke.

## Gap list: jo add kiya gaya

Ye sab ek professional assistant launcher me hona chahiye, is liye add kiya:

- Lock screen widget: Android 5.0 ke baad third-party apps lock screen
  par widget nahi laga sakti, is liye lock screen par Raees ki
  notification dikhti hai, aur home screen widget alag se hai.
- Home screen widget: waqt, tareekh, agla routine, mic button.
- Quick Settings tile: "Raees Suno", shade se ek tap par Raees khulta hai.
- Backup/restore: haath se backup file banao ya restore karo, token kabhi backup me nahi jata.
- Auto backup: roz raat ko khud backup ban jata hai.
- Routines: subah briefing, raat plan, raat silent, subah alarm ke sath briefing bolna.
- Urdu/English language switch: Settings se badlo, app ki language badal jati hai.
- Dark/light theme: System, Dark ya Light choose karein.
- Haptic feedback: orb, tiles aur buttons par halki vibration.
- App icon glow: har app icon cyan glow aur rounded frame me.
- Notification access: notifications parhna, "notifications parho" bol kar suno.
- Notification shade: tile se shade kholna, Accessibility service se.
- Battery optimization: hamesha sunne ke liye battery optimization band karne ka button.
- Do Not Disturb access: raat silent ke liye.
- Recent apps, folders, app search, app uninstall, widgets, wallpaper:
  launcher functions me neeche dekhein.

## Launcher functions (sab normal, sirf look Jarvis jesa)

- App drawer: saari apps, naam ke hisab se sorted
- App search: upar search box se app dhoondein
- Widgets: "Widget lagayein" se koi bhi widget lagayein, widget ka data us app ka hota hai
- Wallpaper: system wallpaper background me dikhta hai, tile se badal sakte hain
- Folders: app ko long press karke folder me dalo, folder par tap karke kholo, long press se delete karo
- App uninstall: app ko long press karke Uninstall choose karein
- Recent apps: launcher se kholi hui apps upar dikhti hain
- Notification shade: Notify tile se khulti hai, is ke liye Accessibility
  settings me Raees on karna hota hai, app khud on nahi karti
- Settings shortcut: tile se phone ki Settings khulti hai
- Clock/date widget: upar bara clock aur tareekh
- Custom icons: har app icon cyan glow aur rounded frame me dikhta hai
- System recents: phone ka apna recents button/gesture wese hi kaam karta hai

## Online vs offline: poora table

| Kaam | Offline | Online | Offline fallback |
|---|---|---|---|
| Raees server se baat (chat, yaad, commands) | Nahi, server chahiye | Haan | Offline brain (LLM ya LiteBrain) |
| Offline brain (LLM Qwen 1.5B) | Haan, model download ho to | Haan | LiteBrain |
| LiteBrain jawab | Haan | Haan | - |
| Call lagana (dialer) | Haan | Haan | - |
| SMS parhna | Haan | Haan | - |
| SMS bhejna | Haan, confirm karke | Haan, confirm karke | - |
| Gaane chalana | Haan | Haan | - |
| Apps kholna | Haan | Haan | - |
| Search (Google) | Nahi, internet chahiye | Haan | Purani search history dikhata hai |
| Alarms, torch, volume, WiFi | Haan | Haan | - |
| Voice sunna | Haan, Vosk offline model se | Haan, Google STT se | - |
| Bolna (TTS) | Haan, phone ki TTS | Haan | - |
| Emotion detection | Haan | Haan | - |
| Memory save (Room) | Haan | Haan | - |
| Memory server sync | Nahi, server chahiye | Haan | Local hi rehti hai |
| Daily summary job | Haan | Haan | Sync tab hota hai jab online ho |
| Naya idea roz | Haan, local templates se | Haan, server se bhi | Local template |
| Proactive baat | Haan | Haan | - |
| Routines (silent, briefing) | Haan | Haan | - |
| Reminders (calendar, SMS) | Haan | Haan | - |
| Organize suggestion | Haan | Haan | - |
| Auto learn (aadat) | Haan | Haan | - |
| Auto backup | Haan | Haan | - |
| WebView dashboard | Nahi, server chahiye | Haan | Native HUD aur voice kaam karte hain |
| YouTube par song play | Nahi, YouTube app ko internet chahiye | Haan | Local gaana chalata hai |
| Remote command (laptop se) | Nahi, phone online hona chahiye | Haan, har 15 minute poll | - |
| News briefing | Haan, cached purani khabar | Haan, fresh | Cached + "purani hai" ka label |
| WiFi connect (saved) | Haan | Haan | - |
| Bluetooth paired connect | Haan | Haan | - |
| Playit me play | Haan | Haan | - |
| Sleep timer 30 min | Haan | Haan | - |
| Multi-step plan | Haan, simple logic | Haan, Gemini reasoning | LiteBrain simple logic |
| If-then shart | Haan, on-device check | Haan | - |
| YouTube/Facebook upload | Nahi, server aur internet chahiye | Haan, server se | - |

Dono mode me UI aur animations same hote hain, sirf upar status line
batati hai ke Online hai ya Offline. Offline mode me Urdu ka chhota
voice model nahi hai, is liye offline commands English keywords se
pehchane jate hain: call, sms, gaana, kholo, search, torch, alarm,
time, volume.

## Project size

- Source code: 644 KB (Kotlin 54 files, XML, docs, bina build folder ke)
- APK (debug, estimate): lagbhag 25-35 MB, is me Vosk aur llama.cpp
  ki native libraries hoti hain. Asal size build ke baad report me likha hai.
- Offline voice model (Vosk small English): lagbhag 40 MB, alag se download
- Offline brain model (Qwen2.5-1.5B Q4_K_M): lagbhag 988 MB, alag se download
- Dono models APK me bundle nahi hain, pehli dafa WiFi par download hote hain.

## Supported Android versions

| Android | Version | Kya alag hai |
|---|---|---|
| 10 | API 29 | Base version. Scoped storage: music MediaStore content Uri se chalta hai. WiFi panel available. RoleManager se default launcher. |
| 11 | API 30 | Scoped storage enforced, package visibility: app list queries declaration se milti hai. |
| 12 | API 31 | Foreground service background se shuru karna restricted: boot par service na chale to notification se tap karke shuru karein. Exact alarm: alarm sirf system alarm intent se lagta hai, is liye exact alarm permission ki zaroorat nahi. Mic/camera indicator system dikhata hai. |
| 13 | API 33 | Notification permission runtime me mangi jati hai. Music ke liye READ_MEDIA_AUDIO, us se pehle READ_EXTERNAL_STORAGE. Predictive back on hota hai. |
| 14 | API 34 | Foreground service type microphone declare hai, permission bhi. Edge-to-edge aur predictive back. |
| 15 | API 35 | Target version. Edge-to-edge enforced: insets handle hote hain. Predictive back gesture. |

Purane Android 10 par bhi UI aur voice kaam karte hain, naye par naye
rules follow hote hain.

## HTTPS note

Raees server `https://raees.pheonixshop.store` par hai, is liye app me
voice aur WebView dono secure context me chalte hain. Agar https na ho
to WebView fallback `http://3.25.170.197:8000` par jata hai, lekin us par
browser mic allow nahi karta, is liye https wala server hi use karein.

## Battery note

Hamesha sunna battery khata hai, kyunke mic aur model chalte rehte hain.
Agar battery bachani ho to "Hamesha suno" off rakhein aur sirf app khol
kar orb par tap karke bolein. Wake word sirf tab kaam karta hai jab
offline model download ho. Offline brain (LLM) bhi battery aur RAM
khata hai, is liye lite mode budget phone par behtar hai.

## Design: kis tech se bani hai, aur simple CSS kyun nahi

**Dashboard (web): HTML + JavaScript Canvas.** Animation engine
`RaeesFX` hai, `dashboard.html` me. Ye `requestAnimationFrame` loop
se har frame Canvas par draw karta hai: arc reactor (rotating dashed
rings, tick marks, radial gradient core), particle system (90
particles, drift, twinkle, link lines, mouse repel), waveform canvas
(24 bars, state ke hisab se amplitude), aur 3D tilt transforms
(cards par pointermove se rotateX/rotateY). Glow `shadowBlur` aur
gradients se banta hai. Boot sequence bhi JS se chalti hai. CSS sirf
layout ke liye hai, position, size, color, fonts. Jab engine chalta
hai to CSS rings aur bars halki layout guide ban jate hain
(`fx-on` class), animation sab Canvas se aati hai.

Simple CSS kyun nahi: CSS keyframes sirf fixed, repeat wali
animation de sakte hain. Reactor ki speed, rang, glow aur waveform
ki height har state (idle, listening, speaking, thinking) ke sath
badalti hai, aur particles mouse se react karte hain. Ye sab
state-driven, frame-by-frame drawing mangta hai, jo sirf Canvas
aur JavaScript se hota hai. Isi liye design engine Canvas hai,
CSS nahi.

**Android: Kotlin + Jetpack Compose Canvas.** `RaeesComposeCanvas.kt`
me `RaeesReactorCanvas`, `RaeesParticlesCanvas` aur
`RaeesWaveformCanvas` hain, sab `androidx.compose.foundation.Canvas`
se, `withFrameNanos` loop se. `ComposeHudActivity` ye HUD dikhata
hai. Purane View system wale `ReactorView` aur `WaveformView`
abhi bhi maujood hain, Compose wala HUD un ka naya design engine
hai. Compose dependencies `app/build.gradle.kts` me hain (BOM
2024.06.00, compiler 1.5.14, Kotlin 1.9.24 ke sath match karta hai).

## Build (developer ke liye)

GitHub Actions par automatic build hota hai: push karte hi debug APK
banta hai aur release me attach hota hai. Local build:

```
./gradlew assembleDebug
```

APK yahan milega: `app/build/outputs/apk/debug/app-debug.apk`

Koi API key, token ya password code me nahi hai. Token user khud app me
likhta hai.

**Local build is VM par nahi chalti, ye verify ho chuka hai:** Gradle
daemon ko loopback (127.0.0.1) par baat karni hoti hai, lekin is VM
me Java ke loopback connections intercept hote hain. Java test se
prove hua: server ko "hello" bheja, client ko "muse:" mila, aur
server tak connection pahuncha hi nahi. Isi liye Gradle daemon har
dafa "Could not receive a message from the daemon" ke sath fail
hota hai, chahe fresh GRADLE_USER_HOME ho ya --no-daemon. Python
loopback isi VM par kaam karta hai, sirf Java/JVM ka loopback
intercept hota hai. Is liye local build ka rasta band hai aur
GitHub Actions hi build ka rasta hai: push karein, Actions se
release APK download karein.
