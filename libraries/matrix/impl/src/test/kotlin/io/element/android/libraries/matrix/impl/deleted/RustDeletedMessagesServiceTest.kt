/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.deleted

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.impl.deleted.RustDeletedMessagesService.Companion.toDeletedMessage
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RustDeletedMessagesServiceTest {
    private fun answer(edit: String = "null") = JSONObject(
        """{"event":{"event_id":"${'$'}1","sender":"@a:s","origin_server_ts":5,"type":"m.room.message","content":{}},""" +
            """"edit":$edit,"deleted_by":"@b:s","deleted_at":9,"reason":null}"""
    )

    @Test
    fun `shows what a message said last`() {
        val message = answer("{}").toDeletedMessage(JSONObject("""{"body":"old"}"""), JSONObject("""{"body":"* new","m.new_content":{"body":"new"}}"""))
        assertThat(message.text).isEqualTo("new")
        assertThat(message.wasEdited).isTrue()
        assertThat(message.deletedBy.value).isEqualTo("@b:s")
        assertThat(message.file).isNull()
    }

    @Test
    fun `a file's name isn't its text, but its caption is`() {
        val photo = """"msgtype":"m.image","url":"mxc://s/a","info":{"mimetype":"image/png","size":3,"thumbnail_url":"mxc://s/b"}"""
        val plain = answer().toDeletedMessage(JSONObject("""{"body":"a.png",$photo}"""), null)
        assertThat(plain.text).isNull()
        assertThat(plain.wasEdited).isFalse()
        assertThat(plain.file?.name).isEqualTo("a.png")
        assertThat(plain.file?.thumbnail?.safeUrl).isEqualTo("mxc://s/b")
        val captioned = answer().toDeletedMessage(JSONObject("""{"body":"Look","filename":"a.png",$photo}"""), null)
        assertThat(captioned.text).isEqualTo("Look")
        assertThat(captioned.file?.name).isEqualTo("a.png")
    }

    @Test
    fun `one that can't be decrypted says so`() {
        assertThat(answer().toDeletedMessage(null, null).isUnreadable).isTrue()
    }
}
