# Android TV Дуут AI Туслах - Төслийн Алхамчилсан Төлөвлөгөө & Шалгах Хуудас (Project Plan & Progress Checklist)

Энэхүү баримт бичиг нь **Android TV дээрх Монгол & Англи хэл дээр ажиллах Дуут AI Туслах (TV AI Assistant)** төслийн бүтээлч, шүүмжлэлт дүн шинжилгээ болон хэрэгжүүлэлтийн алхамчилсан хяналтын хуудас юм.

---

## 1. Бүтээлч ба Шүүмжлэлт Сайжруулалтын Дүн Шинжилгээ

### Шүүмжлэлт дүгнэлт (Өмнөх төлөвлөгөөний сул тал & шийдэл):
1. **ТВ дээрх микрофоны дутагдал ба Монгол STT саатал:**
   - *Асуудал:* Ихэнх Android TV-д суурилагдсан микрофон байдаггүй эсвэл пультны Voice товч нь OS-ийн Google Assistant-д хатуу холбогдсон байдаг. Түүнчлэн Android TV систем дээр Монгол хэлний STT (Speech-to-Text) хөдөлгүүр тэр бүр суугдаагүй байдаг.
   - *Шийдэл:* 3 түвшний хосолсон оролт:
     1) ТВ-ийн системийн SpeechRecognizer (D-Pad OK / Mic товчоор идэвхжих),
     2) QR кодоор холбогдох "Phone Companion" гар утасны виртуал микрофон ба алсын удирдлага,
     3) ТВ-ийн дэлгэц дээрх "Quick Voice Commands" шуурхай дуут картууд.

2. **Хоцролт ба Тool Calling (YouTube, Volume, Weather, IPTV):**
   - *Асуудал:* Энгийн команд ("дуу чангал", "MNB суваг тавь") дээр хүнд LLM дуудаж 3-5 секунд хүлээх нь ТВ үзэгчийн туршлагыг алдагдуулна.
   - *Шийдэл:* Hybrid Action Engine: Шуурхай коммандуудыг local intent parser болон `gemini-3.8-flash` загвараар 200-500мс-д гүйцэтгэх; харин "Кино тайлбарлаж өгөөд санал болго", "Шинжлэх ухааны баримт хэлж өг" зэрэг гүн сэтгэхүйн асуултуудад **`gemini-4-argon` (ThinkingLevel.HIGH)** загварыг ажиллуулан "AI Thinking Mode"-оор бодолтыг дэлгэцэнд харуулах.

3. **10-Foot UI (ТВ дэлгэцийн онцлог):**
   - *Асуудал:* Гар утасны жижиг товч, touch элементүүд ТВ дээр ажиллахгүй.
   - *Шийдэл:* Leanback D-Pad Focus navigation (1.05x томрох эффект, цэнхэр гэрэлтсэн хүрээ, 48dp+ фокус талбар, зайнаас уншигдах том үсгийн фонд).

---

## 2. Хэрэгжүүлэлтийн Алхамчилсан Төлөвлөгөө & Шалгах Хуудас (Checklist)

### 📌 Үе шат 1: Суурь бүтэц ба Архитектур (Core Setup)
- [x] Android TV & Leanback manifest тохиргоо (`LEANBACK_LAUNCHER`, `QUERY_ALL_PACKAGES`, Audio зөвшөөрлүүд)
- [x] Төслийн нэр, апп таних тэмдэг (`metadata.json`, `app_name`, `applicationId: com.aistudio.tvassistant.zkwp`)
- [x] Өндөр чанартай тусгай Adaptive App Launcher Icon & 5 density mipmap үүсгэх
- [x] Material 3 Dark Cinematic TV загварын Theme & Өнгөний палитр (`Theme.kt`, `Color.kt`, `Type.kt`)

### 📌 Үе шат 2: Gemini AI & High-Thinking Модель (AI Brain Layer)
- [x] Gemini 4 Argon (`gemini-4-argon`) интеграц: `thinkingLevel = ThinkingLevel.HIGH` дэмжлэг
- [x] Түргэн хариу үйлдэл үзүүлэх `gemini-3.8-flash` ба Local Intent Dispatcher
- [x] Монгол ба Англи хэлний хоёрдогч prompt инженерчлэл (System Instructions for TV Assistant)
- [x] Бодолтын үйл явцыг дэлгэцэнд тусгайлан харуулах "Thinking Process" UI карт

### 📌 Үе шат 3: Tool Execution Engine (ТВ дээрх үйлдлүүд)
- [x] `play_youtube(query)`: YouTube апп эсвэл вэб хайлтын Intent нээх
- [x] `show_weather(city)`: Open-Meteo REST API-аар бодит цаг агаар татаж, дэлгэц дээр карт харуулах
- [x] `set_volume(level)` ба `mute()`: Android `AudioManager`-ээр бодит системийн дууг тохируулах
- [x] `open_app(appName)`: Суугдсан аппуудыг нэрээр хайж эхлүүлэх
- [x] `change_channel(channelName)`: Монгол болон олон улсын IPTV сувгуудыг солих (MNB, Mongol TV, NTV, UBS, Bloomberg г.м)

### 📌 Үе шат 4: Дуу Хүлээн Авах & Оролтын Систем (Speech & Input)
- [x] `SpeechRecognizer` интеграц (Монгол `mn-MN` болон Англи `en-US` хэлний сонголт)
- [x] Микрофоны амьд аудио долгион (Audio Waveform Visualizer) хөдөлгөөнт анимац
- [x] Шуурхай дуут тушаалын хурдан картууд (Quick Voice Action chips)
- [x] QR Code төхөөрөмж холболт (Phone Companion pairing) & Гар утасны виртуал пульт/мик симулятор
- [x] `TvVoiceAssistantService`: Арын горимд ажиллах Foreground Service & Headless execution
- [x] `TextToSpeechManager`: Хариулт ба үйлдлийн үр дүнг чанга яригчаар дуугаар хэлж өгөх (TTS)
- [x] Дэлгэц дээр заавал ил харагдахгүйгээр даалгавруудыг ард биелүүлэх систем (Toast & Background Action)
- [x] `TvBootReceiver`: Зурагт унтраад асмагц (BOOT_COMPLETED / QUICKBOOT) дуут туслах автоматаар асах бүтэц

### 📌 Үе шат 5: TV Leanback 10-Foot UI & Туршилт
- [x] D-Pad navigation (Дээш, доош, баруун, зүүн, OK/Enter, Back товчлуурын бүрэн зохицуулалт)
- [x] Фокусын өргөжилт (Focused scale 1.05x, Ambient Glow, High Contrast)
- [x] Мэдээллийн хуудаснууд: Home Assistant HUD, Цаг агаарын дэлгэрэнгүй дэлгэц, Сувгийн жагсаалт, Тохиргоо ба QR Pairing
- [x] Үйл ажиллагааны шалгалт ба бүтээх тест (Compilation & JVM Test)
