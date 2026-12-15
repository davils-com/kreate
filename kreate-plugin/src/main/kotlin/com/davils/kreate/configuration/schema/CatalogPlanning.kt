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

package com.davils.kreate.configuration.schema

import java.io.File

internal fun refusalLinesOf(name: String, plan: CatalogPlan): List<String> {
    val problems = plan.lockProblems.map { problem -> "  $name: $LOCK_FILE $problem" }
    val refusals = plan.refusals.map { refusal -> "  $name: $refusal" }
    return problems + refusals
}

internal fun SchemaReflection.planOf(declared: DeclaredSchema, directory: File): CatalogPlan {
    val declaration = declarationOf(declared.holder, declared.accessor)
    val catalog = catalogOf(declaration, "${declared.holder}.${declared.accessor}")
    return planOf(catalog, previousIn(directory, catalog))
}
