package id.lyytzy.lcam.processing

import org.junit.Assert.assertEquals
import org.junit.Test

class ProcessingStageTest {
    @Test fun stagesExposeExpectedPipelineOrder() {
        assertEquals(listOf("CAPTURING", "ANALYZING", "DENOISING", "ENHANCING", "COLOR_GRADING", "EXPORTING", "COMPLETED", "FAILED"), ProcessingStage.values().map { it.name })
    }
}
