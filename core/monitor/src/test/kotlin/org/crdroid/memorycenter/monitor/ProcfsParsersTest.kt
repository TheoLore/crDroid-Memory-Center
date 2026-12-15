package org.crdroid.memorycenter.monitor

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProcfsParsersTest {

    @Test
    fun `parses realistic 4GB proc meminfo without double-counting`() {
        val sample = """
            MemTotal:        3780420 kB
            MemFree:          142100 kB
            MemAvailable:    1284000 kB
            Buffers:           31200 kB
            Cached:           810000 kB
            Shmem:             42000 kB
            Slab:             245000 kB
            SReclaimable:     115000 kB
            SUnreclaim:       130000 kB
            KernelStack:       41200 kB
            PageTables:        54800 kB
            VmallocUsed:       88000 kB
            AnonPages:       1620000 kB
            Active(file):     390000 kB
            Inactive(file):   378000 kB
            SwapTotal:       2097148 kB
            SwapFree:        1100000 kB
        """.trimIndent()

        val info = ProcfsParsers.parseMemInfo(sample)
        assertThat(info.memTotalBytes).isEqualTo(3780420L * 1024L)
        assertThat(info.memAvailableBytes).isEqualTo(1284000L * 1024L)
        assertThat(info.usedBytes).isEqualTo((3780420L - 1284000L) * 1024L)
        assertThat(info.pageCacheExclShmemBytes).isEqualTo((31200L + 810000L - 42000L) * 1024L)
        assertThat(info.kernelMemoryBytes).isEqualTo((245000L + 41200L + 54800L + 88000L) * 1024L)
        assertThat(info.reclaimableBytes).isEqualTo((115000L + 378000L) * 1024L)
    }

    @Test
    fun `parses PSI memory and zRAM mm_stat`() {
        val psi = ProcfsParsers.parsePsiMemory(
            """
            some avg10=12.40 avg60=8.15 avg300=4.02 total=9281721
            full avg10=3.10 avg60=1.80 avg300=0.75 total=1829101
            """.trimIndent(),
        )
        assertThat(psi.someAvg10).isWithin(0.01f).of(12.40f)
        assertThat(psi.fullAvg10).isWithin(0.01f).of(3.10f)
        assertThat(psi.fullTotalUs).isEqualTo(1829101L)

        val zram = ProcfsParsers.parseZramMmStat(
            mmStatRaw = "943718400 314572800 335544320 0 1120000000 12000 88000 42",
            diskSizeRaw = "2147483648",
            compAlgorithmRaw = "lzo-rle [lz4] zstd",
            swapsRaw = "Filename\tType\tSize\tUsed\tPriority\n/dev/block/zram0 partition 2097148 921600 -2",
            vmStatRaw = "pswpin 18420\npswpout 92110\n",
        )
        assertThat(zram.enabled).isTrue()
        assertThat(zram.compAlgorithm).isEqualTo("lz4")
        assertThat(zram.diskSizeBytes).isEqualTo(2147483648L)
        assertThat(zram.origDataSizeBytes).isEqualTo(943718400L)
        assertThat(zram.memUsedTotalBytes).isEqualTo(335544320L)
        assertThat(zram.compressionRatio).isWithin(0.05f).of(2.81f)
        assertThat(zram.swapInPages).isEqualTo(18420L)
        assertThat(zram.swapOutPages).isEqualTo(92110L)
    }
}
