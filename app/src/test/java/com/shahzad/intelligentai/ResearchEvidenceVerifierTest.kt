package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Test

class ResearchEvidenceVerifierTest {
    @Test
    fun matchingSpecificEvidenceAcrossAnotherSourceIsReported() {
        val sources = listOf(
            "Solar energy converts sunlight into electricity using photovoltaic cells.",
            "Photovoltaic cells convert sunlight into electrical energy for solar power systems."
        )

        assertEquals(
            1,
            ResearchEvidenceVerifier.corroboratingSourceCount(
                "Solar energy converts sunlight into electricity using photovoltaic cells.",
                0,
                sources
            )
        )
    }

    @Test
    fun unrelatedEvidenceIsNotReportedAsCorroboration() {
        val sources = listOf(
            "Solar energy converts sunlight into electricity using photovoltaic cells.",
            "Ocean currents influence regional climate and marine ecosystems."
        )

        assertEquals(
            0,
            ResearchEvidenceVerifier.corroboratingSourceCount(
                "Solar energy converts sunlight into electricity using photovoltaic cells.",
                0,
                sources
            )
        )
    }

    @Test
    fun genericShortSentencesDoNotCreateFalseCorroboration() {
        val sources = listOf("This is a fact.", "This is another fact.")

        assertEquals(
            0,
            ResearchEvidenceVerifier.corroboratingSourceCount("This is a fact.", 0, sources)
        )
    }
}
