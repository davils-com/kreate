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

private const val PARENT_SEGMENT: String = ".."

private const val MAX_LINK_HOPS: Int = 40

internal class ArchiveLinkResolver(private val links: Map<String, String>) {
    fun staysInside(link: String): Boolean {
        val start = archiveSegmentsOf(link).dropLast(1)
        val target = archiveSegmentsOf(links.getValue(link))
        return LinkWalk(start, target).staysInside()
    }

    private inner class LinkWalk(start: List<String>, target: List<String>) {
        private val resolved = ArrayDeque(start)
        private val pending = ArrayDeque(target)
        private var hops = 0

        fun staysInside(): Boolean {
            var inside = true
            while (inside && pending.isNotEmpty()) inside = step(pending.removeFirst())
            return inside
        }

        private fun step(segment: String): Boolean {
            if (segment == PARENT_SEGMENT) return resolved.removeLastOrNull() != null
            resolved.addLast(segment)
            return followLink()
        }

        private fun followLink(): Boolean {
            val linked = links[resolved.joinToString(ARCHIVE_SEPARATOR)]
            if (linked == null) return true

            hops++
            resolved.removeLast()
            val segments = archiveSegmentsOf(linked)
            segments.asReversed().forEach(pending::addFirst)
            return hops <= MAX_LINK_HOPS
        }
    }
}
