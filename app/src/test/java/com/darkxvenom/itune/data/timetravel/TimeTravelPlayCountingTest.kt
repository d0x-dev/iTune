/*
 * Copyright (C) 2026 DxV Studio ~~ Dark
 *
 * Originally created by DxV Studio ~~ Dark.
 * Credits: DxV Studio, AirBeats, and Dark.
 *
 * This file is part of iTune and is licensed under the GNU General Public License v3.0 (GPL-3.0).
 * Any copying, modification, or redistribution of this code must strictly comply with the
 * terms of the project LICENSE file and retain full author credit.
 */

package com.darkxvenom.itune.data.timetravel

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeTravelPlayCountingTest {

    @Test
    fun splitArtistNames_handlesSoloCollaborationsAndDuplicates() {
        assertEquals(emptyList<String>(), splitArtistNames("   "))
        assertEquals(listOf("Arijit Singh"), splitArtistNames("Arijit Singh"))
        assertEquals(
            listOf("Arijit Singh", "Pritam"),
            splitArtistNames("Arijit Singh, Pritam"),
        )
        assertEquals(
            listOf("Arijit Singh", "Shreya Ghoshal"),
            splitArtistNames("Arijit Singh & Shreya Ghoshal"),
        )
        assertEquals(
            listOf("Travis Scott", "Kendrick Lamar"),
            splitArtistNames("Travis Scott feat. Kendrick Lamar"),
        )
        assertEquals(
            listOf("Artist A", "Artist B"),
            splitArtistNames("Artist A, artist a • Artist B"),
        )
    }
}
