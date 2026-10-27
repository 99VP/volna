package com.volna.player.net

/** Наборы параметров ByeDPI (ciadpi 0.17), от универсальных к экзотическим. */
object BypassStrategies {

    data class Strategy(val name: String, val args: List<String>) {
        /** Внутри уже есть свои группы --auto: такую нельзя встраивать в цепочку. */
        val standalone: Boolean get() = args.any { it.startsWith("-A") || it.startsWith("--auto") }
    }

    val all: List<Strategy> = listOf(
        // Основные: split по SNI + перестановка, и чистый disorder (оптимум Linux).
        Strategy("split 1+s + disorder 3+s", listOf("--split", "1+s", "--disorder", "3+s")),
        Strategy("disorder 1", listOf("--disorder", "1")),
        Strategy("split 1+s", listOf("--split", "1+s")),
        // fake с малым TTL: поддельный ClientHello проходит через DPI, но не до сервера.
        Strategy("disorder 1 + fake", listOf("--disorder", "1", "--fake", "-1")),
        Strategy("fake ttl 4", listOf("--fake", "-1", "--ttl", "4")),
        Strategy("fake ttl 2", listOf("--fake", "-1", "--ttl", "2")),
        Strategy("fake ttl 8", listOf("--fake", "-1", "--ttl", "8")),
        // Разрезание TLS-записи: DPI не может разобрать SNI.
        Strategy("split 1+s + tlsrec 1+s", listOf("--split", "1+s", "--tlsrec", "1+s")),
        Strategy("tlsrec 1+s", listOf("--tlsrec", "1+s")),
        Strategy("split 1+s + tlsrec 2+s", listOf("--split", "1+s", "--tlsrec", "2+s")),
        // OOB-байт в SNI.
        Strategy("oob 1+s + disorder 1", listOf("--oob", "1+s", "--disorder", "1")),
        Strategy("disoob 1+s", listOf("--disoob", "1+s")),
        // Смещённые позиции и повторы.
        Strategy("split 2+s + disorder 5+s", listOf("--split", "2+s", "--disorder", "5+s")),
        Strategy("split 1 + disorder 3", listOf("--split", "1", "--disorder", "3")),
        // Drop SACK усиливает disorder: ядро переотправляет первый сегмент.
        Strategy("disorder 1 + drop-sack", listOf("--disorder", "1", "--drop-sack")),
        // Комбинация fake + split + disorder.
        Strategy(
            "fake + split + disorder",
            listOf("--fake", "-1", "--ttl", "4", "--split", "1+s", "--disorder", "3+s"),
        ),
        // Несколько split-точек: DPI видит не одну разрезанную запись, а рваный поток.
        Strategy(
            "split x2 + disorder",
            listOf("--split", "1+s", "--split", "3+s", "--disorder", "5+s"),
        ),
        Strategy(
            "tlsrec + fake",
            listOf("--tlsrec", "1+s", "--fake", "-1", "--ttl", "4"),
        ),
        // DPI видит поддельный ClientHello с разрешённым доменом, а настоящий
        // запрос уходит разрезанным. Это ближайший локальный аналог подмены SNI.
        Strategy(
            "fake SNI google + disorder",
            listOf(
                "--fake", "-1", "--ttl", "4",
                "--fake-sni", "www.google.com",
                "--disorder", "1",
            ),
        ),
        Strategy(
            "fake SNI google + split",
            listOf(
                "--fake", "-1", "--ttl", "4",
                "--fake-sni", "www.google.com",
                "--split", "1+s", "--disorder", "3+s",
            ),
        ),
        // Ниже — варианты из публичного набора ByeByeDPI (GPL-3.0):
        // короткие опции ciadpi, множественные split-точки и рандомизация fake.
        Strategy(
            "multi-split disorder",
            listOf("-d1", "-s1+s", "-d3+s", "-s6+s", "-s12+s", "-s24+s", "-a1"),
        ),
        Strategy("short split+disorder", listOf("-d1", "-s3+s", "-a1")),
        Strategy("oob + disorder", listOf("-o1+s", "-d3+s", "-a1")),
        Strategy(
            "fake SNI rand + disorder",
            listOf("-n", "google.com", "-Qr", "-d1", "-f-1", "-a1"),
        ),
        Strategy(
            "fake SNI rand + tlsrec",
            listOf("-n", "google.com", "-Qr", "-f-1", "-r1+s", "-a1"),
        ),
        Strategy("fake ttl 7 + tlsminor", listOf("-f-1+sm", "-t7", "-m2", "-a1")),
        Strategy(
            "disorder multi 2",
            listOf("-d1", "-s4", "-d8", "-s1+s", "-d5+s", "-s10+s", "-s20+s", "-a1"),
        ),
        Strategy("disorder oob 2", listOf("-d9+s", "-q20+s", "-s25+s", "-t5", "-a1")),
        Strategy("split x2 + tlsminor", listOf("-s5+s", "-s35+s", "-m4", "-a1")),
        Strategy("fake tlsrec se", listOf("-f64+se", "-n", "google.com", "-t5", "-a1")),
        // Готовые стратегии из публичного репозитория zaprett (GPL, YouTube/МТС).
        Strategy(
            "MTS YouTube fix",
            listOf(
                "-o1", "-d1", "-a1", "-An", "-a2", "-f-204", "-n", "google.com",
                "-Qr", "-s1:5+sm", "-As", "-d1", "-s3+s", "-s5+s", "-q7",
            ),
        ),
        Strategy(
            "yt new fix",
            listOf(
                "-d1", "-s1+s", "-d3+s", "-s6+s", "-d9+s", "-s12+s", "-d15+s",
                "-s20+s", "-s25+s", "-s30+s", "-s35+s", "-a1",
            ),
        ),
        Strategy("zaprett default", listOf("-o2", "--auto=t,r,s", "-d2")),
        // Маскировка: DPI видит поддельный ClientHello с разрешённым доменом,
        // настоящий запрос уходит разрезанным. Ближайший локальный аналог
        // подмены SNI/domain fronting (для настоящего VLESS нужен сервер).
        Strategy(
            "mask SNI rotate",
            listOf(
                "--fake", "-1", "--ttl", "4",
                "--fake-sni", "www.google.com",
                "--fake-sni", "www.microsoft.com",
                "--fake-sni", "www.cloudflare.com",
                "--fake-tls-mod", "rand",
                "--split", "1+s", "--disorder", "3+s",
            ),
        ),
        Strategy(
            "mask SNI rotate + tlsrec",
            listOf(
                "--fake", "-1", "--ttl", "4",
                "--fake-sni", "www.google.com",
                "--fake-sni", "www.microsoft.com",
                "--fake-tls-mod", "rand",
                "--tlsrec", "1+s",
                "--split", "1+s", "--disorder", "3+s",
            ),
        ),
        Strategy(
            "speed test 2",
            listOf(
                "-o1", "-a2", "-An", "-n", "google.com", "-Qr", "-f-204",
                "-s1:5+sm", "-a1", "-As", "-d1", "-s3+s", "-s5+s", "-q7",
                "-a1", "-As", "-o2", "-f-43", "-a1", "-As", "-r5", "-Mh",
                "-s1:5+s", "-s3:7+sm", "-a1",
            ),
        ),
    )

    /** Группы авто-цепочки: ciadpi переключается при обрыве или битом TLS. */
    private val autoOrder = listOf(31, 0, 20, 21, 7, 12, 10, 16)

    /** Цепочка запуска: [head], затем остальные группы с авто-переключением. */
    fun autoArgs(head: Int = 0): List<String> {
        val args = ArrayList<String>(autoOrder.size * 6 + 4)
        orderFor(head).forEachIndexed { index, strategyIndex ->
            if (index > 0) args += "--auto=torst,ssl_err"
            args += all[strategyIndex].args
        }
        args += "--timeout"
        args += "2.5"
        return args
    }

    /** Какая стратегия стоит на позиции [group] в цепочке с началом [head]. */
    fun autoStrategyIndex(head: Int, group: Int): Int? = orderFor(head).getOrNull(group)

    private fun orderFor(head: Int): List<Int> {
        val position = autoOrder.indexOf(head)
        return when {
            position > 0 -> autoOrder.drop(position) + autoOrder.take(position)
            position == 0 -> autoOrder
            head in all.indices -> listOf(head) + autoOrder
            else -> autoOrder
        }
    }

    /** Стратегия, с которой начинается авто-цепочка на новом устройстве. */
    const val defaultHead = 31

    /**
     * Готовые стратегии с собственными группами --auto. Их нельзя встроить
     * в общую цепочку, поэтому пробуем отдельно, если цепочка не прошла.
     */
    val curated: List<Int> = listOf(30, 32, 35)

    /** Маскировка SNI: пробуем последней, когда обычные split/disorder не прошли. */
    val masking: List<Int> = listOf(33, 34)

    /** Короткий список для быстрой проверки: только проверенные вручную. */
    val recommended: List<Int> = listOf(31, 30, 32, 35, 33, 0, 20, 21, 7, 12, 10, 16)

    /** Список для кнопки «Проверить стратегии»: коротко и с реальным YouTube. */
    val checkList: List<Int> = listOf(31, 30, 35, 0, 20, 21, 7, 33)

    fun isStandalone(index: Int): Boolean = all.getOrNull(index)?.standalone == true

    fun name(index: Int): String = all.getOrNull(index)?.name.orEmpty()
}
