/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.batch

import android.net.Uri
import app.cash.turbine.ReceiveTurbine
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.matrix.api.core.ProgressCallback
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrix.api.media.MediaFile
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.test.core.aBuildMeta
import io.element.android.libraries.matrix.test.media.FakeMatrixMediaLoader
import io.element.android.libraries.matrix.test.media.FakeMediaFile
import io.element.android.libraries.mediaviewer.api.batch.BatchFile
import io.element.android.libraries.mediaviewer.api.batch.FileBatchEvent
import io.element.android.libraries.mediaviewer.api.batch.FileBatchState
import io.element.android.libraries.mediaviewer.api.batch.FileBatchStep
import io.element.android.libraries.mediaviewer.api.batch.FileBatchTarget
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import io.element.android.libraries.mediaviewer.test.FakeLocalMediaActions
import io.element.android.libraries.mediaviewer.test.FakeLocalMediaFactory
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.test
import io.element.android.tests.testutils.testCoroutineDispatchers
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class FileBatchPresenterTest : RobolectricTest() {
    private val files = listOf(
        BatchFile(MediaSource("mxc://server/1"), "photo.jpg", "image/jpeg"),
        BatchFile(MediaSource("mxc://server/2"), "photo.jpg", "image/png"),
    )

    @Test
    fun `saving - each file is saved, and it ends`() = runTest {
        val saved = mutableListOf<LocalMedia>()
        var isDone = false
        createPresenter(saveResult = { saved.add(it); Result.success(Unit) }).test {
            awaitItem().eventSink(FileBatchEvent.Start(files, FileBatchTarget.Save) { isDone = true })
            awaitStep { it is FileBatchStep.Downloading }
            awaitStep { it is FileBatchStep.Idle }
            assertThat(saved).hasSize(2)
            assertThat(isDone).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `failing - says how many, and trying again gets them`() = runTest {
        val loader = FakeLoader(shouldFail = true)
        createPresenter(loader = loader, saveResult = { Result.success(Unit) }).test {
            awaitItem().eventSink(FileBatchEvent.Start(files, FileBatchTarget.Save) {})
            val failed = awaitStep { it is FileBatchStep.SomeFailed }
            assertThat(failed.step).isEqualTo(FileBatchStep.SomeFailed(failed = 2, total = 2))
            loader.shouldFail = false
            failed.eventSink(FileBatchEvent.Retry)
            awaitStep { it is FileBatchStep.Idle }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `cancelling - ends without having shared anything`() = runTest {
        var isDone = false
        createPresenter().test {
            awaitItem().eventSink(FileBatchEvent.Start(files, FileBatchTarget.Share) { isDone = true })
            awaitStep { it is FileBatchStep.Downloading }.eventSink(FileBatchEvent.Cancel)
            awaitStep { it is FileBatchStep.Idle }
            assertThat(isDone).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the files of one folder have names of their own`() {
        assertThat(uniqueNames(listOf("photo.jpg", "Photo.jpg", "a/b.txt", "", "LICENSE", "LICENSE")))
            .containsExactly("photo.jpg", "Photo (1).jpg", "a_b.txt", "file", "LICENSE", "LICENSE (1)")
            .inOrder()
    }

    @Test
    fun `apps are offered by what all the files are`() {
        assertThat(commonMimeType(listOf("image/png", "image/png"))).isEqualTo("image/png")
        assertThat(commonMimeType(listOf("image/png", "image/jpeg"))).isEqualTo("image/*")
        assertThat(commonMimeType(listOf("audio/ogg; codecs=opus"))).isEqualTo("audio/ogg")
        assertThat(commonMimeType(listOf("image/png", "application/pdf"))).isEqualTo("*/*")
        assertThat(commonMimeType(listOf(""))).isEqualTo("*/*")
    }

    private suspend fun ReceiveTurbine<FileBatchState>.awaitStep(predicate: (FileBatchStep) -> Boolean): FileBatchState {
        while (true) {
            val state = awaitItem()
            if (predicate(state.step)) return state
        }
    }

    /** Each download is a file of its own, as it's moved away. */
    private class FakeLoader(var shouldFail: Boolean = false) : MatrixMediaLoader by FakeMatrixMediaLoader() {
        override suspend fun downloadMediaFile(
            source: MediaSource,
            mimeType: String?,
            filename: String?,
            useCache: Boolean,
            progressCallback: ProgressCallback?,
        ): Result<MediaFile> {
            delay(1)
            return if (shouldFail) Result.failure(IOException()) else Result.success(FakeMediaFile(File.createTempFile("media", null).path))
        }
    }

    private fun TestScope.createPresenter(
        loader: MatrixMediaLoader = FakeLoader(),
        saveResult: (LocalMedia) -> Result<Unit> = { Result.success(Unit) },
    ) = FileBatchPresenter(
        context = RuntimeEnvironment.getApplication(),
        mediaLoader = loader,
        localMediaFactory = FakeLocalMediaFactory(mockk<Uri>(relaxed = true)),
        localMediaActions = FakeLocalMediaActions(saveOnDiskResult = saveResult),
        snackbarDispatcher = SnackbarDispatcher(),
        buildMeta = aBuildMeta(),
        dispatchers = testCoroutineDispatchers(),
    )
}
