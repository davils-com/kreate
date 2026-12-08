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

package com.davils.kreate.task

internal enum class KreateTaskGroup(val label: String) {
    KREATE("kreate"),
    JNI("kreate jni"),
    C_INTEROP("kreate c-interoperation"),
    TRIVY("kreate trivy"),
    API("kreate api"),
    CONFIGURATION("kreate configuration"),
    BENCHMARK("kreate benchmark"),
    LOCKING("kreate locking"),
    LOCAL("kreate local"),
    DETEKT("kreate detekt"),
    BUILD_CONSTANTS("kreate build-constants"),
    ASSURANCE("kreate assurance"),
    NATIVE_TOOLCHAIN("kreate native toolchain")
}
