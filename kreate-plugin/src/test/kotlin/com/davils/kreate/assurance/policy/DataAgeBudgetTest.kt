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
package com.davils.kreate.assurance.policy

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Duration

private val DAY: Duration = Duration.ofDays(1)

private val SIX_HOURS: Duration = Duration.ofHours(6)

class DataAgeBudgetTest : FunSpec({
    test("leaves the window and the cache alone when the data may grow old enough for both") {
        val budget = DataAgeBudget(SIX_HOURS, Duration.ofDays(3))

        budget.reuseWindow shouldBe SIX_HOURS
        budget.cacheLifetime(DAY) shouldBe DAY
    }

    test("never reuses a verdict for longer than its data may live") {
        val budget = DataAgeBudget(DAY, SIX_HOURS)

        budget.reuseWindow shouldBe SIX_HOURS
    }

    test("lets a cached answer live only as long as the window leaves it") {
        val budget = DataAgeBudget(SIX_HOURS, DAY)

        budget.cacheLifetime(DAY) shouldBe Duration.ofHours(18)
    }

    test("asks again on every run when the window uses up the whole age") {
        val budget = DataAgeBudget(DAY, DAY)

        budget.cacheLifetime(DAY) shouldBe Duration.ZERO
    }
})
