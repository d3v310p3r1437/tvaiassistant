# ТВ AI туслах (Android TV)

Android TV-д зориулсан монгол, англи хэлтэй дуут туслах. Kotlin + Jetpack Compose дээр бичигдсэн.
Gemini-г **Firebase AI Logic**-оор дууддаг тул Gemini API түлхүүр APK дотор ч, URL дотор ч байхгүй.

## Юу хийж чаддаг вэ

| Тушаал (жишээ) | Хэрхэн ажилладаг |
|---|---|
| "Дууг 30 болго", "дуу чангал", "дууг хаа" | `set_volume`, `mute` → Android `AudioManager` |
| "YouTube нээ", "Netflix нээ" | `open_app` → суусан аппуудаас нэрээр нь хайж нээнэ |
| "YouTube дээр ардын дуу хай" | `play_youtube` → YouTube апп эсвэл хөтөч дээр хайлт |
| "Дарханы цаг агаар" | `get_weather` → Open-Meteo (жинхэнэ өгөгдөл, амжилтгүй бол "авч чадсангүй" гэнэ) |
| "45 минутын дараа дууг хаа" | `set_sleep_timer` → хугацаа дуусахад дууг хааж амрах горимд орно |
| "MNB тавь" | `play_channel` → шууд суваг одоогоор байхгүй гэж шударга хэлнэ (4-р үе шатанд) |
| Бусад асуулт | Gemini хариулна. Тодорхойгүй тушаалд тодруулах асуулт асууна |

Gemini аль функцийг дуудахыг өөрөө шийддэг (function calling). Апп зөвхөн бүртгэлтэй 7 үйлдлийг
гүйцэтгэх бөгөөд үйлдэл бүрийн **жинхэнэ үр дүнг** (амжилттай эсвэл чадаагүй) дэлгэц болон дуугаар хэлнэ.

Хийж **чадахгүй** зүйлс (Android гуравдагч аппад зөвшөөрдөггүй): ТВ унтраах/асаах, HDMI оролт солих,
бусад аппын дотор удирдах, ТВ асахад өөрөө сонсож эхлэх.

### Загварууд

- Шуурхай горим: `gemini-3.8-flash` (бодолт `LOW`)
- Гүнзгий горим: `gemini-4-argon` (бодолт `HIGH`). "Тайлбарла", "яагаад", "харьцуул" гэх мэт асуулт эсвэл
  Тохиргоо → "Үргэлж гүнзгий бодох" асаалттай үед. Argon-д Gemini-ийн төлбөрт тооцоо шаардлагатай.
- Дэлгэц дээрх "бодолт" нь загварын өөрийн буцаасан бодолтын хураангуй (`thoughtSummary`). Зохиосон текст биш.

### Интернэтгүй эсвэл Firebase тохируулаагүй үед

Зөвхөн дууны тушаал ("дууг 30 болго", "чимээгүй", "дуу чангал") төхөөрөмж дээр ажиллана. Бусад тушаалд
"AI холбогдоогүй" гэж хэлнэ. Урьдчилан бичсэн хариулт, зохиомол цаг агаар байхгүй.

### Дуу таних

1. ТВ-ийн өөрийн дуу таних систем (`SpeechRecognizer`) сонгосон хэлийг дэмждэг бол түүнийг ашиглана.
2. ТВ-д систем байхгүй, эсвэл "хэл дэмжихгүй" гэвэл апп яриаг өөрөө бичиж (16 кГц WAV) `gemini-3.8-flash`-аар
   текст болгоно. Тохиргоо → "Яриаг Gemini-ээр бичүүлэх"-ээр үргэлж ингэж болно.
   `gemini-3.5-transcribe` нь Firebase AI Logic-ийн загварын жагсаалтад байхгүй тул 3.8 Flash-ийн аудио оролтыг ашигласан.
3. ТВ ярьж байх үед микрофон сонсохгүй. Арын горимд хариулт уншиж дууссаны дараа л дахин сонсоно.

### ТВ асахад

Android 10+ нь апп ТВ асахад өөрөө нээгдэх, Android 14+ нь микрофоноо асаахыг хориглодог. Тиймээс апп
**өөрөө эхлэхгүй**. Оронд нь Android TV нүүр дэлгэцэд "ТВ туслах" мөр, "Ярих" карт нэмдэг. Картыг сонгоход
туслах нээгдэж шууд сонсоно (`tvassistant://listen`). Зарим Google TV launcher апп-ын мөр харуулдаггүй.

## Firebase тохируулах (Gemini ажиллуулахад заавал)

1. [Firebase console](https://console.firebase.google.com/) дээр төсөл үүсгэнэ (эсвэл байгааг ашиглана).
2. **Build → AI Logic** → *Get started* → **Gemini Developer API**-г сонгоно. `gemini-4-argon` ашиглах бол
   төслийг Blaze (төлбөртэй) төлөвлөгөөнд шилжүүлнэ.
3. **Project settings → Your apps → Add app → Android**. Package name: `com.aistudio.tvassistant.zkwp`.
   Release-д App Check ажиллахын тулд signing түлхүүрийн **SHA-256**-г нэмнэ.
4. Татсан `google-services.json`-г `app/google-services.json` гэж хуулна (git-д орохгүй, `.gitignore`-д бий).
5. **App Check**:
   - Release: **Play Integrity** provider-ийг бүртгэнэ. (ТВ дээр Google Play Services байх ёстой.)
   - Debug: апп анх ажиллахад Logcat-д `DebugAppCheckProvider` debug token хэвлэнэ. Түүнийг
     **App Check → Apps → Manage debug tokens**-д нэмнэ.
   - Бүгд ажиллаж эхэлсний дараа **AI Logic**-ийн App Check enforcement-г асаана.
6. Апп-ыг дахин build хийнэ. Тохиргоо дэлгэц дээр "AI холболт: Firebase AI Logic холбогдсон" гэж гарна.

> `google-services.json` доторх `api_key` нь Firebase төслийн нийтэд ил танигч бөгөөд Gemini API түлхүүр биш.
> Gemini-ийн түлхүүр Firebase серверт үлдэнэ.

## Build хийх

Шаардлага: JDK 21, Android SDK (compileSdk 36).

```bash
# debug гарын үсгийн түлхүүр (нэг удаа)
keytool -genkeypair -keystore debug.keystore -storepass android -alias androiddebugkey \
  -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"

./gradlew testDebugUnitTest   # unit тест
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

ТВ-д суулгах: `adb connect <ТВ-ийн IP>` → `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

APK файлыг репод хадгалахгүй. GitHub Actions (`.github/workflows/android.yml`) push бүрт тест ажиллуулж,
debug APK-г **app-debug-apk** artifact болгон хадгалдаг бөгөөд APK дотор Google API түлхүүр байгаа эсэхийг шалгадаг.

## Бүтэц

```
app/src/main/java/com/example/
  data/api/GeminiService.kt        Firebase AI Logic, функцийн тодорхойлолт, аудио → текст
  data/api/WeatherService.kt       Open-Meteo цаг агаар, хотын байршил
  data/assistant/AssistantTools.kt 7 функц ба загварын дуудлагыг үйлдэл болгох
  data/assistant/AssistantEngine.kt нэг тушаалыг Gemini → үйлдэл → хариулт болгох
  data/assistant/LocalCommandParser.kt интернэтгүй үеийн дууны тушаал, загвар сонголт
  data/assistant/AppMatcher.kt     аппыг нэрээр нь олох (давхар таарвал асууна)
  service/TvActionExecutor.kt      Android дээр үйлдэл гүйцэтгэх, унтах цаг
  service/SpeechManager.kt         дуу таних (систем эсвэл Gemini)
  service/TextToSpeechManager.kt   дуугаар хариулах
  service/TvVoiceAssistantService.kt арын горимд сонсох
  service/HomeScreenChannel.kt     нүүр дэлгэцийн "Ярих" карт
app/src/debug|release/.../AppCheckSetup.kt  App Check provider
```

## Төлөвлөгөө

Энэ бол 0-р үе шат: "харагдаж буйг бодит болгох". Дараагийнх нь Gemini Live API-аар шууд монгол яриа,
утасны companion, монгол ТВ хөтөч гэх мэт.
