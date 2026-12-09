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

package com.davils.kreate.net

import java.util.concurrent.CopyOnWriteArrayList

internal class ScriptedTransport(
    private val script: (TransportRequest) -> TransportResponse
) : HttpTransport {
    val requests: List<TransportRequest>
        field: MutableList<TransportRequest> = CopyOnWriteArrayList()

    override fun send(request: TransportRequest): TransportResponse {
        requests.add(request)
        return script(request)
    }

    companion object {
        fun inTurn(vararg steps: (TransportRequest) -> TransportResponse): ScriptedTransport {
            val remaining = ArrayDeque(steps.asList())
            return ScriptedTransport { request -> synchronized(remaining) { remaining.removeFirst() }.invoke(request) }
        }
    }
}
