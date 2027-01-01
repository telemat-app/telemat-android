/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.batch.di

import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.mediaviewer.api.batch.FileBatchState
import io.element.android.libraries.mediaviewer.impl.batch.FileBatchPresenter

@ContributesTo(SessionScope::class)
@BindingContainer
interface FileBatchBindingContainer {
    @Binds
    fun bindFileBatchPresenter(presenter: FileBatchPresenter): Presenter<FileBatchState>
}
