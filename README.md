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

## Шууд яриа (Gemini Live)

Тохиргоо → "Шууд яриа" асаалттай, интернэт, Firebase бэлэн үед микрофоны товч `gemini-3.8-live`-тэй
нэг WebSocket холболтоор тасралтгүй яриа нээнэ: дуу орж, монгол дуу гарч, ТВ-ийн үйлдэл мөн адил 7 функцээр явна.

- **Монгол хэл:** Live API монгол хэлийг (`mn`) 3.x дууны загварын нэмэлт хэлээр жагсаадаг. Хэлийг тохиргоогоор
  заах боломжгүй тул системийн заавраар монголоор хариулахыг шаарддаг.
- **Хоолой, хурд:** Gemini-ийн 30 хоолойноос сонгоно (анхдагч `Puck`). Хурдыг (Удаан/Хэвийн/Хурдан) заавраар,
  ТВ-ийн системийн хоолойд `setSpeechRate`-ээр тохируулна. "Хоолойг сонсох" товч жишээ уншина.
- **Яриа таслах:** туслах ярьж байхад микрофон төхөөрөмжийн цуурай дарагчтайгаар үргэлжлэн сонсож, сервер таныг
  ярьж эхэлснийг мэдмэгц туслахын дуу шууд зогсоно. Тохиргооноос унтрааж болно.
- **Холболт тасрах:** холболт ~10 минут үргэлжилдэг. Сервер "удахгүй хаана" гэж мэдэгдэх эсвэл тасрахад апп
  хамгийн сүүлийн resumption handle-аар дахин холбогдож яриаг үргэлжлүүлнэ (3 оролдлого). Урт ярианд context
  window compression асаалттай.
- **Нууцлал:** зөвхөн товч дарсны дараа сонсоно, 30 секунд яриа байхгүй бол өөрөө хаагдана, апп ардаа гарахад зогсоно.
- **Хурд хэмжих:** таны яриа дууссанаас туслахын анхны дуу хүртэлх хугацааг "сүүлийн хариу N мс" гэж харуулна
  (төлөвлөгөөний зорилт: дунджаар 1.5 секундээс бага).
- **ТВ-д монгол хоолой байхгүй үед:** текст хариултыг `gemini-3.8-flash-tts`-ээр уншина (Тохиргооноос унтраах боломжтой, дуудлага бүр төлбөртэй).
- **Интернэтгүй үед:** нэг удаагийн тушаалаар ажиллаж, дууны түвшин, чимээгүй, "<апп> нээ", "30 минутын дараа дууг хаа" зэргийг төхөөрөмж дээр биелүүлнэ.

Дуу танилтын Gemini/Чимэг харьцуулалтыг `tools/stt_eval/` хэрэгслээр өөрийн бичлэг дээр хийнэ (тэндх README-г үзнэ үү).

## Утасны companion

ТВ дээр "Утас холбох" цэс нь **жинхэнэ нэг удаагийн QR** харуулна. Утасны камераар уншуулахад утас ТВ-ийн
дотоод сүлжээний хуудсыг нээнэ (PWA, юу ч суулгахгүй).

- **Холболт:** QR дотор `http://<ТВ-ийн IP>:8765/#pair=<токен>` байна. Токен санамсаргүй 128 бит, 5 минут хүчинтэй,
  нэг л удаа ажиллана. Утас түүнийг өөрийн 256 битийн нууц түлхүүрээр сольж авна. ТВ зөвхөн түлхүүрийн SHA-256-г хадгална.
  Хослуулах оролдлогыг минутад 10 хүртэл хязгаарласан.
- **Утаснаас:** дуу чангалах/намсгах/хаах, ТВ-ийн микрофоныг асаах, текст тушаал илгээх (утасны гарын микрофоноор
  дуугаар бичиж болно), YouTube холбоос илгээх (ТВ дээр YouTube апп-д нээгдэнэ, бусад холбоосыг хүлээж авахгүй).
  ТВ-ийн хариулт утасны хуудсанд харагдана.
- **Салгах:** ТВ дээрх жагсаалтаас утас бүрийг салгах, эсвэл утас өөрөө "Энэ утсыг ТВ-ээс салгах" товчоор салгана.
- **NSD:** сервер дотоод сүлжээнд `_tvassistant._tcp` нэрээр зарлагдана (дараагийн утасны аппад зориулсан).
- **Хязгаар:** сервер зөвхөн туслахын дэлгэц нээлттэй үед ажиллана. Утас ТВ-тэй нэг сүлжээнд байх ёстой.
  Утасны микрофоноор шууд дуу дамжуулах нь HTTPS шаарддаг (хөтөч HTTP хуудсанд микрофон өгдөггүй), иймээс
  дотоод сүлжээнд боломжгүй. Үүнийг доорх "Интернэтээр холбох" (Firebase дамжуулагч) шийднэ.

## Интернэтээр холбох (Firebase дамжуулагч)

ТВ дээрх "Утас холбох" цэсийн **"Интернэтээр"** хэсэг өөр QR харуулна. Энэ нь Firebase Hosting дээрх HTTPS хуудас
(`https://<төсөл>.web.app`) тул утас ямар ч сүлжээнээс (мобайл интернэтээр ч) холбогдож, **утасны микрофоноор** ярьж болно.

- **Яаж ажилладаг:** утас ба ТВ хоёул Firebase-д нэрээ нууцалж (Anonymous) нэвтэрнэ. Мессеж Realtime Database-ээр дамжина:
  утас `relay/tvs/<ТВ>/inbox`-д бичиж, ТВ уншаад шууд устгана; ТВ хариултаа `outbox`-д бичнэ.
- **Утасны микрофон:** товч дараад ярина, дахин дарахад 16 кГц WAV бичлэг (20 секунд хүртэл) ТВ рүү очно. ТВ түүнийг
  Gemini-ээр текст болгоод (сонгосон хэлээр) энгийн тушаал шиг гүйцэтгэнэ. Энэ нь тасралтгүй урсгал биш, нэг удаагийн бичлэг.
- **Холболт:** QR дотор санамсаргүй ТВ-ийн дугаар ба 5 минут хүчинтэй нэг удаагийн код (144 бит) байна. Код зөвхөн ТВ-д
  харагдана; утас кодыг зөв хэлсэн үед л `members`-д өөрийгөө нэмж чадна. Утас нэмэгдмэгц ТВ шинэ код гаргана.
  Код хаягийн мөрнөөс шууд арилна.
- **Хамгаалалт** (`firebase/database.rules.json`, эмулятор дээр 11 тестээр шалгагдана):
  зөвхөн холбогдсон утас бичнэ, утас бүр секундэд 1 мессеж, мессежийн төрөл ба хэмжээ хязгаартай (текст 500 тэмдэгт,
  бичлэг ~20 сек), утас бусдын мессежийг уншиж чадахгүй, хариултыг зөвхөн ТВ бичнэ. ТВ өөрөө ч төрөл, хэмжээ, YouTube
  холбоос, WAV форматыг дахин шалгана. ТВ 8 хүртэл утас хүлээж авна.
- **ТВ унтраалттай үед:** илгээсэн тушаал хадгалагдана; туслахыг нээхэд 2 минутаас хуучин бол гүйцэтгэхгүй, утсанд хэлнэ.
- **Хамаарах файлууд:** `firebase/` (утасны хуудас, дүрэм, тест), `app/.../relay/` (ТВ тал),
  `.github/workflows/relay.yml` (тест), `.github/workflows/firebase-deploy.yml` (байршуулах).

### Таны алхам (бүгдийг утасны хөтчөөс хийж болно)

Эхлээд дээрх "Firebase тохируулах" хэсгийн 1–3-р алхмыг хийсэн байна. Дараа нь
[Firebase console](https://console.firebase.google.com/) дээр:

1. **Build → Realtime Database → Create database.** Байршлаа сонгоно (жишээ нь Singapore `asia-southeast1`),
   **locked mode**-оор эхлүүлнэ (дүрмийг дараа нь Actions байршуулна).
2. **Build → Authentication → Get started → Sign-in method → Anonymous → Enable.**
3. **Project settings → Your apps → Add app → Web** (нэр нь жишээ нь "Утасны хуудас"). Hosting-ийн сонголтыг
   чагтлах шаардлагагүй. Утасны хуудас тохиргоогоо Hosting-ийн `/__/firebase/init.json`-оос уншина.
4. **Project settings → Your apps → Android апп → `google-services.json`-ийг дахин татна** (одоо дотор нь Realtime
   Database-ийн хаяг байна) ба GitHub-ийн `GOOGLE_SERVICES_JSON` secret-ийг шинэ агуулгаар солино.
5. **Байршуулах service account** ([Google Cloud console](https://console.cloud.google.com/) → IAM & Admin →
   Service Accounts, төсөл нь таны Firebase төсөл):
   - **Create service account** → нэр нь жишээ нь `github-deploy`.
   - Role: **Firebase Admin** ба **API Keys Viewer**.
   - Үүссэн account → **Keys → Add key → Create new key → JSON** → татсан файлын бүх агуулгыг GitHub-д
     `FIREBASE_SERVICE_ACCOUNT` нэртэй repository secret болгон нэмнэ. Дараа нь татсан файлыг утаснаасаа устгана.
   - Энэ түлхүүр төслийн Firebase-ийг бүхэлд нь удирдах эрхтэй тул хэнд ч бүү өг. Байгууллагын бодлого түлхүүр
     үүсгэхийг хориглосон бол энэ алхам ажиллахгүй.
6. GitHub → **Actions → "Deploy phone page and database rules to Firebase" → Run workflow.** Амжилттай бол
   хураангуйд `https://<төсөл>.web.app` гарна. Log-д эрх дутуу гэвэл тэнд нэрлэсэн role-ыг service account-д нэмнэ.
7. **App Check:** enforcement-ийг зөвхөн **AI Logic**-д асаана. **Realtime Database**-д бүү асаа, учир нь утасны
   хуудсанд App Check байхгүй (асаавал утас холбогдохгүй).
8. Шинэ secret-ээр build хийгдсэн APK-г ТВ-д суулгаад **Утас холбох → Интернэтээр** QR-ыг уншуулна.

Realtime Database, Hosting, Anonymous нэвтрэлт нь Spark (үнэгүй) төлөвлөгөөнд ажилладаг; хэрэглээ нь тухайн
төлөвлөгөөний хязгаарт тооцогдоно. Бичлэг ТВ уншмагц устдаг ч ТВ унтраалттай үед дараагийн нээлт хүртэл database-д үлдэнэ.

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

### GitHub Actions-д Firebase тохиргоо холбох

Actions-ийн APK-д Firebase орохын тулд `google-services.json`-г репоны secret болгон нэмнэ:

1. GitHub дээр репо → **Settings → Secrets and variables → Actions** → **New repository secret**.
2. Name: `GOOGLE_SERVICES_JSON`.
3. Secret: `google-services.json` файлын **бүх агуулгыг** хуулж тавина → **Add secret**.
4. **Actions** табаас сүүлийн build-ийг дахин ажиллуулна эсвэл шинэ commit push хийнэ.
   Build-ийн хураангуйд "google-services.json written from the GOOGLE_SERVICES_JSON secret" гэж гарна.

- Secret байхгүй үед (эсвэл fork-оос ирсэн PR-д) build өмнөх шигээ Firebase-гүй явна.
- Файл буруу JSON эсвэл `com.aistudio.tvassistant.zkwp` багцын апп агуулаагүй бол build тодорхой
  алдааны мэдэгдэлтэй зогсоно. Файлын агуулга log-д хэвлэгдэхгүй.
- APK-ийн түлхүүр шалгалт `google-services.json` доторх Firebase танигчийг зөвшөөрнө. Бусад Google API
  түлхүүр эсвэл `key=`-тэй Gemini URL олдвол build унана (`tools/ci/apk_key_check.py`).
- Репо нийтийн тул **app-debug-apk** artifact-ыг GitHub-д нэвтэрсэн хэн ч татаж чадна. Доторх Firebase
  танигч нууц биш, харин AI Logic-ийн App Check enforcement-ийг асаавал Gemini-г зөвхөн таны апп дуудна.

### Actions-ийн APK-г тогтмол түлхүүрээр гарын үсэг зуруулах

Secret байхгүй үед Actions build бүр шинэ debug түлхүүр үүсгэдэг. Тиймээс шинэ APK хуучин дээр суухгүй,
хуучныг устгах бүрт App Check-ийн debug token солигдоно. `DEBUG_KEYSTORE_BASE64` secret нэмбэл бүх build
нэг түлхүүрээр гарын үсэг зурна: шинэ APK хуучин дээр шууд сууж, debug token хэвээр үлдэнэ.

Түлхүүрийг **та өөрөө** үүсгэж хадгална. Gradle-ийн debug тохиргоо нууц үг `android`, alias
`androiddebugkey`-г хүлээдэг тул доорх тушаалыг яг ингэж ажиллуулна. Энэ түлхүүрийн хамгаалалт нь
файл өөрөө, тиймээс файлыг хэнд ч бүү өг, репод бүү commit хий.

1. Түлхүүр үүсгээд нэг мөрт base64 болгох (Java-тай компьютер эсвэл доорх Codespaces):

   ```bash
   keytool -genkeypair -keystore debug.keystore -storepass android -alias androiddebugkey \
     -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
   base64 -w0 debug.keystore > keystore.txt     # macOS дээр: base64 -i debug.keystore > keystore.txt
   ```

2. Репо → **Settings → Secrets and variables → Actions → New repository secret**. Name:
   `DEBUG_KEYSTORE_BASE64`, Secret: `keystore.txt`-ийн бүх агуулга → **Add secret**.
3. `debug.keystore`-ийн нөөц хуулбарыг өөрийн хувийн, найдвартай газарт хадгална (алдвал ТВ-ээс апп-ыг
   дахин нэг удаа устгах хэрэгтэй болно). `keystore.txt`-г устгана.
4. Шинэ build-ийн хураангуйд "stable debug key from DEBUG_KEYSTORE_BASE64, certificate SHA-256 ..." гэж гарна.
   Энэ SHA-256-г хүсвэл Firebase-ийн Android апп-д нэмж болно.
5. Шилжих үед ТВ дээрх хуучин апп-ыг **нэг удаа** устгаад шинэ APK-г суулгана. Үүнээс хойш устгах шаардлагагүй.

**Зөвхөн утаснаас:** утсан дээр `keytool` байдаггүй тул компьютер хамгийн амар. Компьютергүй бол утасны хөтчөөр
GitHub **Codespaces** (үүлэн дэх компьютер) ашиглаж болно: репо → **Code → Codespaces → Create codespace** →
доод талын Terminal-д 1-р алхмын тушаалыг ажиллуулна (`keytool` олдохгүй бол `java -version`-оор Java
байгаа эсэхийг шалга). Дараа нь `code keystore.txt`-ээр файлыг нээж бүгдийг хуулна, `debug.keystore`-ийг
хувийн газартаа татаж авна (Explorer → баруун товч → Download), эцэст нь хоёр файлыг устгаж codespace-ийг
**Delete** хийнэ. Хувийн бүртгэлд Codespaces-ийн сарын үнэгүй хэмжээ бий.

- Secret буруу (base64 биш, нууц үг эсвэл alias таарахгүй) бол build тодорхой мэдэгдэлтэй зогсоно.
  Secret-ийн агуулга log-д хэвлэгдэхгүй.
- Энэ нь зөвхөн debug APK-д хамаарна. Google Play-д гаргах release түлхүүр тусдаа (`my-upload-key.jks`).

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
debug APK-г **app-debug-apk** artifact болгон хадгалдаг бөгөөд APK дотор Gemini API түлхүүр байгаа эсэхийг шалгадаг
(Firebase танигчаас бусад).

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
  data/live/LiveConversation.kt    Gemini Live яриа: микрофон, дуу, функц, таслах, дахин холбогдох
  data/live/LiveLogic.kt           дахин холбогдох бодлого, хариултын хугацаа, Live заавар
  data/live/VoiceSettings.kt       хоолой, хурд
  service/GeminiSpeech.kt          3.8 Flash TTS-ээр монгол текст унших
  service/audio/PcmPlayer.kt       PCM дуу тоглуулагч (таслахад шууд зогсдог)
  companion/                       утасны холболт: QR, хослуулалт, дотоод сервер, YouTube холбоос
  relay/                           интернэтээр холбох: Firebase Anonymous + Realtime Database, ТВ тал
app/src/main/assets/companion/     утасны вэб хуудас (PWA, дотоод сүлжээ)
firebase/                          интернэтийн утасны хуудас, database.rules.json, тестүүд
tools/stt_eval/                    Gemini vs Чимэг дуу танилтын WER/CER/хугацааны хэмжүүр
app/src/debug|release/.../AppCheckSetup.kt  App Check provider
```

## Төлөвлөгөө

0-р үе шат ("харагдаж буйг бодит болгох"), 1-р үе шат (монгол ярианы туслах), 2-р үе шат (утасны companion:
дотоод сүлжээ ба Firebase-ээр интернэтээр) хийгдсэн. Дараагийнх нь монгол ТВ хөтөч гэх мэт.
