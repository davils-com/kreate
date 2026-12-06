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
package com.davils.kreate.settings.wiring

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest

private const val DIGEST_ALGORITHM: String = "SHA-256"

internal fun hasCopyIn(directory: File, file: File): Boolean {
    val listed = directory.listFiles().orEmpty()
    val candidates = listed.filter { candidate -> candidate.isFile }
    val sized = candidates.filter { candidate -> candidate.length() == file.length() }
    if (sized.isEmpty()) return false

    val digest = digestOf(file) ?: return false
    return sized.any { candidate -> digestOf(candidate)?.contentEquals(digest) == true }
}

private fun digestOf(file: File): ByteArray? = try {
    val digest = MessageDigest.getInstance(DIGEST_ALGORITHM)
    DigestInputStream(file.inputStream(), digest).use { stream -> stream.copyTo(OutputStream.nullOutputStream()) }
    digest.digest()
} catch (ignored: IOException) {
    null
}
