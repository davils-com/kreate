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

package com.davils.kreate.configuration.schema.fixtures

import com.davils.konfig.catalog.ConfigCatalog
import com.davils.konfig.catalog.catalog
import com.davils.konfig.core.configuration
import com.davils.konfig.core.document.ConfigDocuments
import com.davils.konfig.core.document.DocumentParsing
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope

private const val DEFAULT_PORT: Int = 8080

private val server = configuration("server", ServerSerializer)

private val textServer = configuration("server", TextServerSerializer)

val serverCatalog: ConfigCatalog = catalog("inventory") { entry(server, defaults = Server(DEFAULT_PORT)) }

fun changedServerCatalog(): ConfigCatalog = catalog("inventory") { entry(textServer, defaults = TextServer("http")) }

val unsetCatalog: ConfigCatalog? = null

fun failingCatalog(): ConfigCatalog = error("the catalog could not be built")

fun notACatalog(): Server = Server(DEFAULT_PORT)

val configurationResults: Map<String, DocumentParsing> = mapOf(
    "config/server.yaml" to parsed("port: 9090\n"),
    "config/listed.yaml" to parsed("- 9090\n")
)

val loadableResults: Map<String, DocumentParsing> = mapOf("config/server.yaml" to parsed("port: 9090\n"))

val listedResults: List<DocumentParsing> = listOf(parsed("port: 9090\n"))

private fun parsed(text: String): DocumentParsing =
    ConfigDocuments.parse(server, ConfigOrigin.Document("server.yaml", ConfigScope.System), text)
