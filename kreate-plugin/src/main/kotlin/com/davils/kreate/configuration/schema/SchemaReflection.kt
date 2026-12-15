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

import com.davils.kore.core.failure.rethrowIfFatal
import com.davils.kore.core.text.SafeText
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.net.URLClassLoader

private const val CATALOG_CLASS: String = "com.davils.konfig.catalog.ConfigCatalog"

private const val PREVIOUS_CLASS: String = "com.davils.konfig.catalog.CatalogPrevious"

private const val PREVIOUS_CONSTRUCTOR: String = "$PREVIOUS_CLASS.<init>"

private const val PATHS_CLASS: String = "com.davils.konfig.catalog.CatalogPaths"

private const val PARSED_CLASS: String = "com.davils.konfig.core.document.DocumentParsing\$Parsed"

private const val RESOLVED_CLASS: String = "com.davils.konfig.core.resolve.Resolution\$Resolved"

private const val SUPPORTED_MAJOR: String = "2"

private const val PLAN_METHOD: String = "plan"
private const val SCHEMA_PATH_METHOD: String = "schemaOf"
private const val ENTRIES_ACCESSOR: String = "getEntries"
private const val ID_ACCESSOR: String = "getId"
private const val EXPORT_ACCESSOR: String = "getExport"
private const val FILES_ACCESSOR: String = "getFiles"
private const val PATH_ACCESSOR: String = "getPath"
private const val TEXT_ACCESSOR: String = "getText"
private const val REFUSED_ACCESSOR: String = "getRefused"
private const val REFUSALS_ACCESSOR: String = "getRefusals"
private const val REASON_ACCESSOR: String = "getReason"
private const val MESSAGE_ACCESSOR: String = "getMessage"
private const val CHANGES_ACCESSOR: String = "getChanges"
private const val VERSION_ACCESSOR: String = "getVersion"
private const val LOCKED_ACCESSOR: String = "getLocked"
private const val PROBLEMS_ACCESSOR: String = "getProblems"
private const val LINE_ACCESSOR: String = "getLine"
private const val DIAGNOSTICS_ACCESSOR: String = "getDiagnostics"
private const val GETTER_PREFIX: String = "get"
private const val OBJECT_INSTANCE_FIELD: String = "INSTANCE"
private const val NOTHING_LOCKED: String = "none"

internal fun requireSupportedCatalog(version: String?) {
    val major = version?.substringBefore('.') ?: return
    check(major == SUPPORTED_MAJOR) {
        "The configuration schema tasks read konfig-catalog 2.x, and this project has konfig-catalog $version. " +
            "Depend on com.davils:konfig-catalog 2.x."
    }
}

internal class SchemaReflection(classpath: Collection<File>) : AutoCloseable {
    private val loader: URLClassLoader = URLClassLoader(
        classpath.map { entry -> entry.toURI().toURL() }.toTypedArray(),
        ClassLoader.getPlatformClassLoader()
    )

    fun declarationOf(holder: String, accessor: String): Any {
        val owner = loadClass(holder)
        val getterName = "$GETTER_PREFIX${accessor.replaceFirstChar { first -> first.uppercase() }}"
        val method = owner.methods.firstOrNull { candidate -> isAccessor(candidate, setOf(accessor, getterName)) }
        requireNotNull(method) {
            "'$holder' has no no-argument '$accessor' or '$getterName'. " +
                "Name the accessor the declaration is reached through."
        }

        val declaration = invokeReporting(method, receiverOf(method, owner))
        return checkNotNull(declaration) { "'$holder.$accessor' answered with nothing." }
    }

    fun catalogOf(declaration: Any, source: String): Any {
        val catalogClass = loadClass(CATALOG_CLASS)
        requireSupportedCatalog(catalogClass.`package`?.implementationVersion)
        require(catalogClass.isInstance(declaration)) {
            "'$source' hands back a ${declaration.javaClass.name}, and the configuration schema tasks need the " +
                "ConfigCatalog of konfig-catalog 2.x, such as catalog(\"inventory\") { entry(server) }."
        }
        return declaration
    }

    fun entryIdsOf(catalog: Any): List<String> {
        val entries = listed(catalog, ENTRIES_ACCESSOR)
        return entries.map { entry -> invokeAccessor(entry, ID_ACCESSOR).toString() }
    }

    fun schemaPathOf(id: String, version: Int): String {
        val paths = loadClass(PATHS_CLASS)
        val method = paths.getMethod(SCHEMA_PATH_METHOD, String::class.java, Int::class.javaPrimitiveType)
        return invokeReporting(method, instanceOf(paths), id, version).toString()
    }

    fun planOf(catalog: Any, previous: PreviousCatalog): CatalogPlan {
        val previousClass = loadClass(PREVIOUS_CLASS)
        val constructor = previousClass.getConstructor(String::class.java, Map::class.java)
        val previousInstance = reporting(PREVIOUS_CONSTRUCTOR) {
            constructor.newInstance(previous.lock, previous.schemas)
        }
        val method = catalog.javaClass.getMethod(PLAN_METHOD, previousClass)
        val plan = checkNotNull(invokeReporting(method, catalog, previousInstance)) { "The catalog planned nothing." }
        return CatalogPlan(filesOf(plan), refusalsOf(plan), lockProblemsOf(plan))
    }

    fun outcomesOf(results: Any): List<ValidationOutcome> {
        val mapped = results as? Map<*, *>
        requireNotNull(mapped) {
            "A validation accessor hands back a map from the path of each configuration file to its " +
                "DocumentParsing or Resolution of konfig-core 2.x, and this one did not."
        }
        val loading = listOf(loadClass(PARSED_CLASS), loadClass(RESOLVED_CLASS))
        return mapped.mapNotNull { (path, result) -> result?.let { found -> outcomeOf(path, found, loading) } }
    }

    override fun close() {
        loader.close()
    }

    private fun outcomeOf(path: Any?, result: Any, loading: List<Class<*>>): ValidationOutcome {
        val loads = loading.any { type -> type.isInstance(result) }
        if (loads) return ValidationOutcome(path.toString(), isLoadable = true, problems = emptyList())

        val diagnostics = listed(result, DIAGNOSTICS_ACCESSOR)
        val problems = diagnostics.map { diagnostic -> diagnostic.toString() }
        return ValidationOutcome(path.toString(), isLoadable = false, problems = problems)
    }

    private fun filesOf(plan: Any): List<ExportedFile> {
        val export = checkNotNull(invokeAccessor(plan, EXPORT_ACCESSOR)) { "The plan holds no export." }
        val files = listed(export, FILES_ACCESSOR)
        return files.map { file ->
            ExportedFile(invokeAccessor(file, PATH_ACCESSOR).toString(), invokeAccessor(file, TEXT_ACCESSOR).toString())
        }
    }

    private fun refusalsOf(plan: Any): List<String> {
        val refused = listed(plan, REFUSED_ACCESSOR)
        return refused.flatMap { decision -> decisionLinesOf(decision) }
    }

    private fun decisionLinesOf(decision: Any): List<String> {
        val id = invokeAccessor(decision, ID_ACCESSOR)
        val version = invokeAccessor(decision, VERSION_ACCESSOR)
        val locked = invokeAccessor(decision, LOCKED_ACCESSOR) ?: NOTHING_LOCKED
        val refusals = listed(decision, REFUSALS_ACCESSOR)
        return refusals.flatMap { refusal ->
            val reason = checkNotNull(invokeAccessor(refusal, REASON_ACCESSOR)) { "A refusal names no reason." }
            val heading = "$id: version $version, locked $locked: ${invokeAccessor(reason, MESSAGE_ACCESSOR)}"
            val changes = listed(refusal, CHANGES_ACCESSOR)
            listOf(heading) + changes.map { change -> "  $change" }
        }
    }

    private fun lockProblemsOf(plan: Any): List<String> {
        val problems = listed(plan, PROBLEMS_ACCESSOR)
        return problems.map { problem ->
            "line ${invokeAccessor(problem, LINE_ACCESSOR)}: ${invokeAccessor(problem, MESSAGE_ACCESSOR)}"
        }
    }

    private fun isAccessor(candidate: Method, acceptedNames: Set<String>): Boolean =
        candidate.parameterCount == 0 && candidate.name in acceptedNames

    private fun receiverOf(method: Method, owner: Class<*>): Any? {
        if (Modifier.isStatic(method.modifiers)) return null
        return instanceOf(owner)
    }

    private fun invokeAccessor(target: Any, accessor: String): Any? {
        val method = target.javaClass.getMethod(accessor)
        return invokeReporting(method, target)
    }

    private fun listed(target: Any, accessor: String): List<Any> {
        val listed = invokeAccessor(target, accessor) as? List<*>
        return listed.orEmpty().filterNotNull()
    }

    private fun invokeReporting(method: Method, receiver: Any?, vararg arguments: Any?): Any? =
        reporting("${method.declaringClass.name}.${method.name}") { method.invoke(receiver, *arguments) }

    private fun <T> reporting(member: String, action: () -> T): T = try {
        action()
    } catch (thrown: InvocationTargetException) {
        val cause = thrown.cause ?: thrown
        cause.rethrowIfFatal()
        val shownCause = SafeText.text(cause.toString())
        throw IllegalStateException("'$member' threw while Kreate read it: $shownCause", cause)
    }

    private fun loadClass(name: String): Class<*> =
        try {
            loader.loadClass(name)
        } catch (missing: ClassNotFoundException) {
            throw IllegalArgumentException(
                "'$name' is not on this project's runtime classpath. The configuration schema tasks read " +
                    "com.davils:konfig-catalog 2.x and the declarations of this project.",
                missing
            )
        }

    private fun instanceOf(owner: Class<*>): Any? =
        try {
            owner.getField(OBJECT_INSTANCE_FIELD).get(null)
        } catch (unreachable: ReflectiveOperationException) {
            throw IllegalArgumentException(
                "'${owner.name}' has no instance to read the declaration from. " +
                    "Name a top level value or a Kotlin object.",
                unreachable
            )
        }
}
