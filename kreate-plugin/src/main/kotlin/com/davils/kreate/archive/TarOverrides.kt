/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.davils.kreate.archive

private const val NUL: Char = '\u0000'

private const val PAX_PATH: String = "path"

private const val PAX_LINK_PATH: String = "linkpath"

private const val PAX_SIZE: String = "size"

internal class TarOverrides private constructor(
    private val name: String?,
    private val linkTarget: String?,
    private val size: String?
) {
    val isEmpty: Boolean
        get() = name == null && linkTarget == null && size == null

    fun with(extension: TarExtension, content: ByteArray): TarOverrides = when (extension) {
        TarExtension.LONG_NAME -> TarOverrides(textOf(content), linkTarget, size)
        TarExtension.LONG_LINK_NAME -> TarOverrides(name, textOf(content), size)
        TarExtension.PAX -> withPax(PaxRecords.parse(content))
    }

    fun appliedTo(header: TarHeader): TarHeader {
        if (size != null && size != header.size.toString()) {
            throw ArchiveException.Malformed("A PAX header declares another size than the tar entry after it.")
        }
        return header.withPaths(name ?: header.name, linkTarget ?: header.linkTarget)
    }

    private fun withPax(records: Map<String, String>): TarOverrides {
        val paxName = records[PAX_PATH] ?: name
        val paxLinkTarget = records[PAX_LINK_PATH] ?: linkTarget
        return TarOverrides(paxName, paxLinkTarget, records[PAX_SIZE] ?: size)
    }

    private fun textOf(content: ByteArray): String = content.toString(Charsets.UTF_8).substringBefore(NUL)

    companion object {
        val NONE: TarOverrides = TarOverrides(name = null, linkTarget = null, size = null)
    }
}
