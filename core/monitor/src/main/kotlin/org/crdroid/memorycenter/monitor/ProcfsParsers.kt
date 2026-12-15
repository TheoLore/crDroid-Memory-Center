package org.crdroid.memorycenter.monitor

/**
 * Pure parsers for Linux kernel `/proc` and `/sys` memory interfaces used on Android 16 / kernel 4.19.
 */
object ProcfsParsers {

    fun parseMemInfo(raw: String): MemInfo {
        val valuesKb = HashMap<String, Long>(48)
        raw.lineSequence().forEach { line ->
            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) return@forEach
            val key = line.substring(0, colonIdx).trim()
            val rest = line.substring(colonIdx + 1).trim()
            val numToken = rest.split(WhitespaceRegex).firstOrNull()?.toLongOrNull() ?: return@forEach
            valuesKb[key] = numToken
        }

        fun kb(key: String): Long = (valuesKb[key] ?: 0L) * 1024L

        return MemInfo(
            memTotalBytes = kb("MemTotal"),
            memFreeBytes = kb("MemFree"),
            memAvailableBytes = kb("MemAvailable"),
            buffersBytes = kb("Buffers"),
            cachedBytes = kb("Cached"),
            shmemBytes = kb("Shmem"),
            slabBytes = kb("Slab"),
            sReclaimableBytes = kb("SReclaimable"),
            sUnreclaimBytes = kb("SUnreclaim"),
            kernelStackBytes = kb("KernelStack"),
            pageTablesBytes = kb("PageTables"),
            vmallocUsedBytes = kb("VmallocUsed"),
            anonPagesBytes = kb("AnonPages"),
            activeFileBytes = kb("Active(file)"),
            inactiveFileBytes = kb("Inactive(file)"),
            swapTotalBytes = kb("SwapTotal"),
            swapFreeBytes = kb("SwapFree"),
            kReclaimableBytes = kb("KReclaimable"),
        )
    }

    fun parsePsiMemory(raw: String): PsiMemoryStats {
        var some = PsiLineValues()
        var full = PsiLineValues()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("some ") -> some = parsePsiLine(trimmed)
                trimmed.startsWith("full ") -> full = parsePsiLine(trimmed)
            }
        }
        return PsiMemoryStats(
            someAvg10 = some.avg10,
            someAvg60 = some.avg60,
            someAvg300 = some.avg300,
            someTotalUs = some.total,
            fullAvg10 = full.avg10,
            fullAvg60 = full.avg60,
            fullAvg300 = full.avg300,
            fullTotalUs = full.total,
        )
    }

    private fun parsePsiLine(line: String): PsiLineValues {
        var avg10 = 0f
        var avg60 = 0f
        var avg300 = 0f
        var total = 0L
        line.split(WhitespaceRegex).forEach { token ->
            val eqIdx = token.indexOf('=')
            if (eqIdx <= 0) return@forEach
            val k = token.substring(0, eqIdx)
            val v = token.substring(eqIdx + 1)
            when (k) {
                "avg10" -> avg10 = v.toFloatOrNull() ?: 0f
                "avg60" -> avg60 = v.toFloatOrNull() ?: 0f
                "avg300" -> avg300 = v.toFloatOrNull() ?: 0f
                "total" -> total = v.toLongOrNull() ?: 0L
            }
        }
        return PsiLineValues(avg10, avg60, avg300, total)
    }

    /**
     * Parses `/sys/block/zram0/mm_stat` (orig_data_size compr_data_size mem_used_total mem_limit
     * max_used_total same_pages pages_compacted [huge_pages ...]).
     */
    fun parseZramMmStat(
        mmStatRaw: String,
        diskSizeRaw: String,
        compAlgorithmRaw: String,
        swapsRaw: String = "",
        vmStatRaw: String = "",
    ): ZramStats {
        val diskSize = diskSizeRaw.trim().toLongOrNull() ?: 0L
        val tokens = mmStatRaw.trim().split(WhitespaceRegex).mapNotNull { it.toLongOrNull() }
        val activeAlgo = parseSelectedBracketToken(compAlgorithmRaw)

        val (swapTotal, swapUsed) = parseSwaps(swapsRaw)
        val (pswpin, pswpout) = parseSwapPagingFromVmStat(vmStatRaw)

        if (diskSize <= 0L && swapTotal <= 0L) {
            return ZramStats.DISABLED
        }

        val orig = tokens.getOrElse(0) { 0L }
        val compr = tokens.getOrElse(1) { 0L }
        val memUsed = tokens.getOrElse(2) { 0L }
        val samePages = tokens.getOrElse(5) { 0L } * 4096L
        val hugePages = tokens.getOrElse(7) { 0L }

        return ZramStats(
            enabled = true,
            diskSizeBytes = diskSize,
            compAlgorithm = activeAlgo.ifBlank { "lz4" },
            origDataSizeBytes = orig,
            comprDataSizeBytes = compr,
            memUsedTotalBytes = memUsed,
            samePagesBytes = samePages,
            hugePagesCount = hugePages,
            swapTotalBytes = swapTotal,
            swapUsedBytes = swapUsed,
            swapInPages = pswpin,
            swapOutPages = pswpout,
        )
    }

    fun parseSwaps(raw: String): Pair<Long, Long> {
        var totalKb = 0L
        var usedKb = 0L
        raw.lineSequence().drop(1).forEach { line ->
            val parts = line.trim().split(WhitespaceRegex)
            if (parts.size >= 4) {
                totalKb += parts[2].toLongOrNull() ?: 0L
                usedKb += parts[3].toLongOrNull() ?: 0L
            }
        }
        return (totalKb * 1024L) to (usedKb * 1024L)
    }

    fun parseSwapPagingFromVmStat(raw: String): Pair<Long, Long> {
        var pswpin = 0L
        var pswpout = 0L
        raw.lineSequence().forEach { line ->
            val parts = line.trim().split(WhitespaceRegex)
            if (parts.size >= 2) {
                when (parts[0]) {
                    "pswpin" -> pswpin = parts[1].toLongOrNull() ?: 0L
                    "pswpout" -> pswpout = parts[1].toLongOrNull() ?: 0L
                }
            }
        }
        return pswpin to pswpout
    }

    fun parseLoadAvg(raw: String): Triple<Float, Float, Float> {
        val parts = raw.trim().split(WhitespaceRegex)
        if (parts.size < 3) return Triple(0f, 0f, 0f)
        return Triple(
            parts[0].toFloatOrNull() ?: 0f,
            parts[1].toFloatOrNull() ?: 0f,
            parts[2].toFloatOrNull() ?: 0f,
        )
    }

    private fun parseSelectedBracketToken(raw: String): String {
        val start = raw.indexOf('[')
        val end = raw.indexOf(']')
        return if (start >= 0 && end > start) {
            raw.substring(start + 1, end).trim()
        } else {
            raw.trim().split(WhitespaceRegex).firstOrNull().orEmpty()
        }
    }

    private data class PsiLineValues(
        val avg10: Float = 0f,
        val avg60: Float = 0f,
        val avg300: Float = 0f,
        val total: Long = 0L,
    )

    private val WhitespaceRegex = Regex("\\s+")
}
