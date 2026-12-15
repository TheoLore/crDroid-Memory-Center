package org.crdroid.memorycenter.diagnostics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DiagnosticLoggerTest {
    @Test
    fun `ring buffer bounds events and exports json`() {
        val logger = DiagnosticLogger(maxEntries = 3)
        logger.info("Monitor", "sample", "First", mapOf("k" to "1"))
        logger.warn("Engine", "pressure", "Second")
        logger.audit("Sleep", "transition", "Third")
        logger.error("System", "permission", "Fourth")

        val items = logger.events.value
        assertThat(items).hasSize(3)
        assertThat(items.map { it.message }).containsExactly("Second", "Third", "Fourth").inOrder()

        val exported = logger.exportJson(mapOf("device" to "chime"))
        assertThat(exported).contains("\"device\": \"chime\"")
        assertThat(exported).contains("\"Fourth\"")
    }
}
