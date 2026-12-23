/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.compose.resources.vector.xmldom

import androidx.compose.ui.internal.AndroidJni
import platform.android.jobject

/** Read plain XML from composeResources using Android's namespace-aware pull parser. */
internal fun parse(xml: String): Element =
    AndroidJni.withEnv {
        val parser =
            static("android/util/Xml", "newPullParser", "()Lorg/xmlpull/v1/XmlPullParser;")
                ?: return@withEnv null
        val input = construct("java/io/StringReader", "(Ljava/lang/String;)V", xml)
        void(parser, "setInput", "(Ljava/io/Reader;)V", input)
        val stack = ArrayDeque<AndroidElement>()
        var root: AndroidElement? = null
        while (true) {
            // Scope the temporary Java strings and class references to this event, even on
            // vector drawables with many paths. The parser belongs to the enclosing frame.
            val event =
                AndroidJni.withEnv {
                    val type = int(parser, "next")
                    when (type) {
                        2 -> { // START_TAG
                            val element = readElement(parser)
                            if (stack.isEmpty()) root = element
                            else stack.last().children.add(element)
                            stack.addLast(element)
                        }
                        3 -> stack.removeLast() // END_TAG
                        4 ->
                            stack.lastOrNull()?.let { // TEXT
                                it.textContent =
                                    it.textContent.orEmpty() + text(parser, "getText").orEmpty()
                            }
                    }
                    type
                } ?: throw MalformedXMLException("Invalid vector drawable XML")
            if (event == 1) break // END_DOCUMENT
        }
        root
    } ?: throw MalformedXMLException("Could not parse vector drawable XML")

private fun AndroidJni.readElement(parser: jobject): AndroidElement {
    fun name(method: String, index: Int) =
        string(call(parser, method, "(I)Ljava/lang/String;", index)).orEmpty()

    val depth = int(parser, "getDepth")
    val namespaceCount = int(parser, "getNamespaceCount", "(I)I", depth)
    val prefixes = buildMap {
        repeat(namespaceCount) { i ->
            put(name("getNamespaceUri", i), name("getNamespacePrefix", i))
        }
    }
    val attributes = buildMap {
        repeat(int(parser, "getAttributeCount")) { i ->
            val key = qualify(name("getAttributePrefix", i), name("getAttributeName", i))
            put(key, name("getAttributeValue", i))
        }
    }
    val localName = text(parser, "getName").orEmpty()
    return AndroidElement(
        localName,
        qualify(text(parser, "getPrefix"), localName),
        text(parser, "getNamespace").orEmpty(),
        prefixes,
        attributes,
    )
}

private fun qualify(prefix: String?, name: String) =
    if (prefix.isNullOrEmpty()) name else "$prefix:$name"

private class AndroidElement(
    override val localName: String,
    override val nodeName: String,
    override val namespaceURI: String,
    private val prefixes: Map<String, String>,
    private val attributes: Map<String, String>,
) : Element {
    val children = mutableListOf<Node>()
    override var textContent: String? = null
    override val childNodes =
        object : NodeList {
            override fun item(i: Int): Node = children[i]

            override val length: Int
                get() = children.size
        }

    override fun lookupPrefix(namespaceURI: String): String = prefixes[namespaceURI].orEmpty()

    override fun getAttribute(name: String): String = attributes[name].orEmpty()

    override fun getAttributeNS(nameSpaceURI: String, localName: String): String =
        getAttribute(qualify(lookupPrefix(nameSpaceURI), localName))
}
