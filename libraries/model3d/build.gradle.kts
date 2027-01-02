import extension.testCommonDependencies

/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

plugins {
    id("io.element.android-compose-library")
}

android {
    namespace = "io.element.android.libraries.model3d"
}

dependencies {
    implementation(projects.libraries.core)
    implementation(libs.coil.compose)
    implementation(libs.coroutines.core)
    implementation(libs.timber)

    testCommonDependencies(libs)
}
