# Дуу таних харьцуулалт (Gemini vs Чимэг)

Ижил бичлэгүүд дээр монгол дуу танилтын **үгийн алдаа (WER)**, **үсгийн алдаа (CER)** болон **хариултын хугацааг** хэмжинэ.
Энэ нь ТВ аппад ордоггүй, таны компьютер дээр ажиллах хэрэгсэл. Python 3.9+, нэмэлт сан хэрэггүй.

## 1. Бичлэг бэлдэх

- Зөвхөн **зөвшөөрөл өгсөн** хүмүүсийн хоолойг бичнэ. Хүүхдийн бичлэгт эцэг эхийн зөвшөөрөл авна.
- 100–200 богино ТВ тушаал (жишээ: "дууг 30 болго", "Voo нээ", "Дарханы цаг агаар"), гэр бүлийн 3–5 хүн, ТВ-ийн өрөөнд.
- WAV, 16 кГц, mono. `data/manifest.csv`:

```csv
audio,reference
rec/001.wav,дууг 30 болго
rec/002.wav,Voo нээ
```

`data/` хавтсыг git-д бүү оруул (хүмүүсийн хоолой).

## 2. Ажиллуулах

```bash
# Gemini (өөрийн Gemini API түлхүүр, зөвхөн энэ компьютер дээр; URL-д биш header-т явна)
export GEMINI_API_KEY=...
python3 stt_eval.py --manifest data/manifest.csv --backend gemini --out results/
python3 stt_eval.py --manifest data/manifest.csv --backend gemini --model gemini-3.5-transcribe --out results/

# Чимэг: endpoint, header-ийн нэр, токеныг Чимэгийн API гарын авлагаас (docs.api.chimege.com) авна
export CHIMEGE_STT_URL=...
export CHIMEGE_TOKEN_HEADER=...
export CHIMEGE_TOKEN=...
python3 stt_eval.py --manifest data/manifest.csv --backend chimege --out results/

# Өөр системийн үр дүнг (audio,hypothesis,latency_ms CSV) ижил аргаар хэмжих
python3 stt_eval.py --manifest data/manifest.csv --backend file --hypotheses other.csv --out results/
```

`results/<backend>.csv` нь бичлэг бүрийн үр дүн, `results/<backend>.summary.json` нь нийт WER, CER, хугацааны дундаж, p50, p90.

## 3. Тайлбар

- WER-ийг бүх бичлэгийн нийт алдааг нийт үгэнд хувааж тооцно. Үсгийн том жижиг, цэг таслалыг тооцохгүй.
- Хугацаа нь сүлжээ болон серверийн хугацааг хамтад нь хэмжинэ. ТВ дээрх шууд ярианы хариултын хугацааг
  апп микрофоны дэлгэц дээр "сүүлийн хариу N мс" гэж, түүхэнд загварын нэрийн хажууд харуулна.
- Энэ хэрэгслийг одоогоор бодит бичлэг, Чимэгийн API дээр туршаагүй. Тооцооллын хэсгийг unit тестээр шалгасан.
