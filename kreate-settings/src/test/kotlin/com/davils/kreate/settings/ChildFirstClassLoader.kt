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
package com.davils.kreate.settings

import java.io.File
import java.net.URL
import java.net.URLClassLoader
import java.util.jar.Attributes
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

private const val KREATE_PACKAGE: String = "com.davils.kreate."

private const val MANIFEST_VERSION: String = "1.0"

internal class ChildFirstClassLoader(
    urls: Array<URL>
) : URLClassLoader(urls, ChildFirstClassLoader::class.java.classLoader) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> = synchronized(getClassLoadingLock(name)) {
        if (!name.startsWith(KREATE_PACKAGE)) return super.loadClass(name, resolve)
        findLoadedClass(name) ?: findClass(name)
    }
}

internal fun secondCopyOf(type: Class<*>): Class<*> {
    val location = type.protectionDomain.codeSource.location
    return ChildFirstClassLoader(arrayOf(location)).loadClass(type.name)
}

internal fun packagedCopyOf(type: Class<*>, jar: File, version: String?): Class<*> {
    val manifest = Manifest()
    manifest.mainAttributes[Attributes.Name.MANIFEST_VERSION] = MANIFEST_VERSION
    version?.let { manifest.mainAttributes[Attributes.Name.IMPLEMENTATION_VERSION] = it }
    val entry = type.name.replace('.', '/') + ".class"
    val bytes = requireNotNull(type.classLoader.getResourceAsStream(entry)).use { it.readBytes() }

    jar.parentFile.mkdirs()
    JarOutputStream(jar.outputStream(), manifest).use { output ->
        output.putNextEntry(JarEntry(entry))
        output.write(bytes)
        output.closeEntry()
    }
    return ChildFirstClassLoader(arrayOf(jar.toURI().toURL())).loadClass(type.name)
}

internal fun sourcelessCopyOf(type: Class<*>, version: String): Class<*> {
    val entry = type.name.replace('.', '/') + ".class"
    val bytes = requireNotNull(type.classLoader.getResourceAsStream(entry)).use { it.readBytes() }
    val loader = object : ClassLoader(type.classLoader) {
        fun define(): Class<*> {
            val name = type.`package`.name
            definePackage(name, null, null, null, null, version, null, null)
            return defineClass(type.name, bytes, 0, bytes.size)
        }
    }
    return loader.define()
}
