/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.components.event.autoplay.isOnRing
import io.element.android.features.messages.impl.timeline.components.event.autoplay.ringProgress
import org.junit.Test

// The same cases as the web's progressRing.test.ts.
class ProgressRingTest {
    @Test
    fun `the progress goes clockwise from the top`() {
        assertThat(ringProgress(100f, 50f, 100f, 0.2f)).isWithin(0.001f).of(0.25f)
        assertThat(ringProgress(50f, 100f, 100f, 0.4f)).isWithin(0.001f).of(0.5f)
        assertThat(ringProgress(0f, 50f, 100f, 0.7f)).isWithin(0.001f).of(0.75f)
    }

    @Test
    fun `dragged over the top, it stays at the end or the start`() {
        assertThat(ringProgress(55f, 0f, 100f, 0.98f)).isEqualTo(1f)
        assertThat(ringProgress(45f, 0f, 100f, 0.02f)).isEqualTo(0f)
    }

    @Test
    fun `the middle is the video, the edge is the ring`() {
        assertThat(isOnRing(50f, 50f, 100f)).isFalse()
        assertThat(isOnRing(75f, 50f, 100f)).isFalse()
        assertThat(isOnRing(95f, 50f, 100f)).isTrue()
    }
}
