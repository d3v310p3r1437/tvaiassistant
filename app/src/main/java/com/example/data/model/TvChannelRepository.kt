package com.example.data.model

object TvChannelRepository {
    val channels: List<TvChannel> = listOf(
        TvChannel(
            id = "mnb",
            channelNumber = 1,
            name = "МҮОНТ (MNB)",
            category = "Үндэсний ТВ",
            description = "Монголын Үндэсний Олон Нийтийн Телевиз - Мэдээ, соёл урлаг, түүх",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            logoText = "MNB",
            colorHex = 0xFF0D47A1,
            schedule = listOf(
                EpgProgram("18:00", "Монголын мэдээ", "Өдрийн тойм мэдээлэл"),
                EpgProgram("19:00", "Баримтат кино", "Монгол ахуй, байгалийн өв соёл"),
                EpgProgram("20:00", "Цагийн хүрд", "Үндэсний мэдээллийн гол хөтөлбөр", isLiveNow = true),
                EpgProgram("21:30", "Түүхэн цуврал", "Чингис хаан ба нүүдэлчид"),
                EpgProgram("23:00", "Үдшийн мэдээ", "Шөнийн шуурхай мэдээллийн тойм")
            )
        ),
        TvChannel(
            id = "mongol_tv",
            channelNumber = 2,
            name = "Mongol TV",
            category = "Энтертайнмент",
            description = "Mongol HD Television - Шилдэг шоу, энтертайнмент нэвтрүүлгүүд",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            logoText = "MTV",
            colorHex = 0xFFC2185B,
            schedule = listOf(
                EpgProgram("18:30", "Shark Tank Mongolia", "Шилдэг бизнес төслүүдийн тулаан"),
                EpgProgram("20:00", "Өнөөдөр хөтөлбөр", "Шуурхай мэдээ, сурвалжлага"),
                EpgProgram("21:00", "The Voice of Mongolia", "Шилдэг дуучдын гала үзүүлбэр", isLiveNow = true),
                EpgProgram("23:15", "Холливудын кино", "Шинжлэх ухааны уран зөгнөлт кино")
            )
        ),
        TvChannel(
            id = "ntv",
            channelNumber = 3,
            name = "NTV Television",
            category = "Мэдээ, Соёл",
            description = "Шуурхай мэдээ, хэлэлцүүлэг, баримтат нэвтрүүлэг",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            logoText = "NTV",
            colorHex = 0xFFE65100,
            schedule = listOf(
                EpgProgram("19:00", "Мэдээний цаг", "Орон нутаг, улс төрийн үйл явдлууд"),
                EpgProgram("20:15", "Улаан бал", "Сонирхолтой зочны ярилцлага", isLiveNow = true),
                EpgProgram("21:45", "NTV Cinema", "Дэлхийн шилдэг сонгодог кино")
            )
        ),
        TvChannel(
            id = "ubs",
            channelNumber = 4,
            name = "UBS TV",
            category = "Хөгжим, Урлаг",
            description = "Улаанбаатар телевиз - Хөгжим, кино үзвэр, нийслэлийн мэдээ",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            logoText = "UBS",
            colorHex = 0xFF7B1FA2,
            schedule = listOf(
                EpgProgram("18:00", "Хотын мэдээ", "Нийслэлийн өдөр тутмын мэдээлэл"),
                EpgProgram("19:30", "UBS Music Chart", "Долоо хоногийн шилдэг клипүүд"),
                EpgProgram("21:00", "UBS Cinema", "Монгол киноны алтан сан", isLiveNow = true)
            )
        ),
        TvChannel(
            id = "c1",
            channelNumber = 5,
            name = "C1 Television",
            category = "Кино, Сэдэвчилсэн",
            description = "Шилдэг Холливуд кино, дэлхийн цувралууд",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            logoText = "C1",
            colorHex = 0xFF303F9F,
            schedule = listOf(
                EpgProgram("19:00", "C1 Box Office", "Дэлхийн кино ертөнцийн мэдээ"),
                EpgProgram("20:30", "Адал явдалт кино", "Холливудын шинэ бүтээл", isLiveNow = true),
                EpgProgram("22:45", "Шөнийн цуврал", "Сэтгэлзүйн триллер кино")
            )
        ),
        TvChannel(
            id = "eagle",
            channelNumber = 6,
            name = "Eagle News",
            category = "24 цагийн мэдээ",
            description = "Ийгл Ньюс - Дэлхийн болон Монголын 24 цагийн мэдээ",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            logoText = "EAGLE",
            colorHex = 0xFFB71C1C,
            schedule = listOf(
                EpgProgram("18:00", "Ийгл Мэдээ", "Шуурхай мэдээллийн цаг"),
                EpgProgram("20:00", "Хэлэлцүүлэг 360", "Эдийн засаг, бодлогын хэлэлцүүлэг", isLiveNow = true),
                EpgProgram("22:00", "Дэлхийн тойм", "Олон улсын геополитикийн мэдээ")
            )
        ),
        TvChannel(
            id = "bloomberg",
            channelNumber = 7,
            name = "Bloomberg TV Mongolia",
            category = "Бизнес, Санхүү",
            description = "Олон улсын хөрөнгийн зах зээл, эдийн засгийн аналитик",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            logoText = "BBG",
            colorHex = 0xFF212121,
            schedule = listOf(
                EpgProgram("18:30", "Market Close", "Монголын хөрөнгийн биржийн тойм"),
                EpgProgram("20:00", "Global Business", "Дэлхийн санхүүгийн аналитик", isLiveNow = true),
                EpgProgram("21:30", "CEO Talk", "Шилдэг бизнес удирдагчдын ярилцлага")
            )
        ),
        TvChannel(
            id = "discovery",
            channelNumber = 10,
            name = "Discovery Science",
            category = "Шинжлэх ухаан",
            description = "Байгаль, сансар огторгуй, технологийн гайхамшиг",
            streamUrl = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
            logoText = "DISC",
            colorHex = 0xFF0288D1,
            schedule = listOf(
                EpgProgram("19:00", "How It's Made", "Орчин үеийн үйлдвэрлэлийн нууц"),
                EpgProgram("20:00", "Space Mysteries", "Хар нүх ба квант физик", isLiveNow = true),
                EpgProgram("21:30", "MythBusters", "Шинжлэх ухааны туршилтууд")
            )
        )
    )

    fun findChannel(query: String): TvChannel? {
        val clean = query.trim().lowercase()
        val asNumber = clean.toIntOrNull()
        if (asNumber != null) {
            return channels.find { it.channelNumber == asNumber }
        }
        return channels.find { channel ->
            val name = channel.name.lowercase()
            val id = channel.id.lowercase()
            clean.contains(id) || name.contains(clean) || clean.contains(name) ||
                    (clean.contains("mnb") && id == "mnb") ||
                    (clean.contains("үндэсний") && id == "mnb") ||
                    (clean.contains("mongol") && id == "mongol_tv") ||
                    (clean.contains("монгол") && id == "mongol_tv") ||
                    (clean.contains("ntv") && id == "ntv") ||
                    (clean.contains("ubs") && id == "ubs") ||
                    (clean.contains("c1") && id == "c1") ||
                    (clean.contains("eagle") && id == "eagle") ||
                    (clean.contains("ийгл") && id == "eagle") ||
                    (clean.contains("bloomberg") && id == "bloomberg") ||
                    (clean.contains("блүмберг") && id == "bloomberg") ||
                    (clean.contains("discovery") && id == "discovery")
        } ?: channels.firstOrNull()
    }
}
