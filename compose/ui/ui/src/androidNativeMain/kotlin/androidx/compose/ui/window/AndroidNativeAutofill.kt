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

@file:Suppress("DEPRECATION") // Fallback for fields exposing only OnAutofillText.

package androidx.compose.ui.window

import androidx.compose.ui.autofill.*
import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.semantics.SemanticsActions as Actions
import androidx.compose.ui.semantics.SemanticsInfo
import androidx.compose.ui.semantics.SemanticsProperties as Properties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import kotlinx.cinterop.*
import platform.android.*

// AndroidX HintConstants. Skiko represents a union of hints as a ContentType bit set.
private val hints =
    listOf(
        ContentType.Username to "username",
        ContentType.Password to "password",
        ContentType.EmailAddress to "emailAddress",
        ContentType.NewUsername to "newUsername",
        ContentType.NewPassword to "newPassword",
        ContentType.PostalAddress to "postalAddress",
        ContentType.PostalCode to "postalCode",
        ContentType.CreditCardNumber to "creditCardNumber",
        ContentType.CreditCardSecurityCode to "creditCardSecurityCode",
        ContentType.CreditCardExpirationDate to "creditCardExpirationDate",
        ContentType.CreditCardExpirationMonth to "creditCardExpirationMonth",
        ContentType.CreditCardExpirationYear to "creditCardExpirationYear",
        ContentType.CreditCardExpirationDay to "creditCardExpirationDay",
        ContentType.AddressCountry to "addressCountry",
        ContentType.AddressRegion to "addressRegion",
        ContentType.AddressLocality to "addressLocality",
        ContentType.AddressStreet to "streetAddress",
        ContentType.AddressAuxiliaryDetails to "extendedAddress",
        ContentType.PostalCodeExtended to "extendedPostalCode",
        ContentType.PersonFullName to "personName",
        ContentType.PersonFirstName to "personGivenName",
        ContentType.PersonLastName to "personFamilyName",
        ContentType.PersonMiddleName to "personMiddleName",
        ContentType.PersonMiddleInitial to "personMiddleInitial",
        ContentType.PersonNamePrefix to "personNamePrefix",
        ContentType.PersonNameSuffix to "personNameSuffix",
        ContentType.PhoneNumber to "phoneNumber",
        ContentType.PhoneNumberDevice to "phoneNumberDevice",
        ContentType.PhoneCountryCode to "phoneCountryCode",
        ContentType.PhoneNumberNational to "phoneNational",
        ContentType.Gender to "gender",
        ContentType.BirthDateFull to "birthDateFull",
        ContentType.BirthDateDay to "birthDateDay",
        ContentType.BirthDateMonth to "birthDateMonth",
        ContentType.BirthDateYear to "birthDateYear",
        ContentType.SmsOtpCode to "smsOTPCode",
    )

internal fun ContentType.androidHints(): List<String> =
    hints.mapNotNull { (type, hint) -> hint.takeIf { this + type == this } }

// Android View.AUTOFILL_TYPE_* values. These differ from Skiko's internal tags.
private const val Text = 1
private const val Toggle = 2
private const val ListIndex = 3
private const val Date = 4

// A merged node can inherit a child's fill action. Check the cached, unmerged
// configurations before doing occlusion, merging labels and allocating a virtual tree.
// Keep the full visibility and modal checks whenever any candidate exists.
internal fun SemanticsInfo.hasAutofillAction(): Boolean {
    val config = semanticsConfiguration
    if (config != null && (config.contains(Actions.OnFillData) || config.contains(Actions.OnAutofillText))) {
        return true
    }
    val children = childrenInfo
    for (i in children.indices) {
        if (children[i].hasAutofillAction()) return true
    }
    return false
}

private val AndroidSemanticsNode.autofillType: Int
    get() {
        if (!enabled) return 0
        if (
            config.getOrNull(Actions.OnFillData)?.action == null &&
                config.getOrNull(Actions.OnAutofillText)?.action == null
        )
            return 0
        return when (config.getOrNull(Properties.ContentDataType)) {
            ContentDataType.Toggle -> Toggle
            ContentDataType.List -> ListIndex
            ContentDataType.Date -> Date
            ContentDataType.Text,
            null -> Text
            else -> 0
        }
    }

internal fun AndroidSemanticsNode.autofill(type: Int, value: String?, number: Long): Boolean {
    if (type != autofillType) return false
    val data =
        when (type) {
            Text -> FillableData.createFromText(value ?: return false)
            Toggle -> FillableData.createFromBoolean(number != 0L)
            ListIndex -> FillableData.createFromListIndex(number.toInt())
            Date -> FillableData.createFromDateMillis(number)
            else -> null
        } ?: return false
    val fill = config.getOrNull(Actions.OnFillData)?.action
    if (fill != null) return fill(data)
    return type == Text &&
        config
            .getOrNull(Actions.OnAutofillText)
            ?.action
            ?.invoke(AnnotatedString(value.orEmpty())) == true
}

private const val JavaValue = "Landroid/view/autofill/AutofillValue;"

private fun AndroidJni.javaValue(value: FillableData?): jobject? {
    val type = "android/view/autofill/AutofillValue"
    value ?: return null
    value.textValue?.let {
        return static(type, "forText", "(Ljava/lang/CharSequence;)$JavaValue", it.toString())
    }
    value.booleanValue?.let {
        return static(type, "forToggle", "(Z)$JavaValue", it)
    }
    value.listIndexValue?.let {
        return static(type, "forList", "(I)$JavaValue", it)
    }
    value.dateMillisValue?.let {
        return static(type, "forDate", "(J)$JavaValue", it)
    }
    return null
}

/** One non-accessible Android view exposes the visible Compose controls as virtual fields. */
internal class AndroidNativeAutofill
private constructor(
    private val token: Long,
    private val view: jobject,
    private val tree: () -> AndroidSemanticsTree,
) : PlatformAutofillManager(), AutoCloseable {
    companion object {
        private var nextToken = 1L
        private val hosts = mutableMapOf<Long, AndroidNativeAutofill>()
        private val populate =
            AndroidJni.NativeMethod(
                "populate",
                "(JLandroid/view/ViewStructure;)V",
                staticCFunction { _: CPointer<JNIEnvVar>?, _: jclass?, token: Long, parent: jobject?
                    ->
                    if (parent != null) hosts[token]?.populate(parent)
                    Unit
                },
            )
        private val fill =
            AndroidJni.NativeMethod(
                "fill",
                "(JIILjava/lang/String;J)V",
                staticCFunction {
                    _: CPointer<JNIEnvVar>?,
                    _: jclass?,
                    token: Long,
                    id: Int,
                    type: Int,
                    value: jstring?,
                    number: Long ->
                    val text = value?.let { AndroidJni.withEnv { string(it) } }
                    hosts[token]?.tree?.invoke()?.nodes?.get(id)?.autofill(type, text, number)
                    Unit
                },
            )

        fun attach(
            activity: CPointer<ANativeActivity>,
            tree: () -> AndroidSemanticsTree,
        ): AndroidNativeAutofill? {
            if (AndroidJni.sdkVersion < 26) return null
            val id = nextToken++
            val view =
                AndroidJni.withEnv {
                    createService("ComposeAutofill", activity.pointed.clazz, id, populate, fill)
                        ?.let(::retain)
                } ?: return null
            return AndroidNativeAutofill(id, view, tree).also { hosts[id] = it }
        }
    }

    private var closed = false
    private var focused: Int? = null
    private var previous = mapOf<Int, FillableData?>()

    private fun populate(parent: jobject) {
        for (node in tree().nodes.values) {
            val type = node.autofillType
            if (type == 0) continue
            val hints = node.config.getOrNull(Properties.ContentType)?.androidHints().orEmpty()
            val bounds = node.bounds
            AndroidJni.withEnv {
                void(
                    view,
                    "field",
                    "(Landroid/view/ViewStructure;IIIIIIZZ[Ljava/lang/String;$JavaValue)V",
                    parent,
                    node.id,
                    type,
                    bounds.left,
                    bounds.top,
                    bounds.width,
                    bounds.height,
                    node.config.getOrNull(Properties.Focused) == true,
                    node.password,
                    stringArray(hints),
                    javaValue(node.config.getOrNull(Properties.FillableData)),
                )
            }
        }
    }

    fun changed(hasCandidates: Boolean) {
        // Losing the last field must still emit focus exit and visibility changes.
        if (!hasCandidates && previous.isEmpty()) return
        if (AndroidJni.withEnv { boolean(view, "available") } != true) {
            focused = null
            previous = emptyMap()
            return
        }
        val fields =
            if (hasCandidates) tree().nodes.values.filter { it.autofillType != 0 }
            else emptyList()
        val current = fields.associate { it.id to it.config.getOrNull(Properties.FillableData) }
        val active = fields.firstOrNull { it.config.getOrNull(Properties.Focused) == true }
        AndroidJni.withEnv {
            if (focused != active?.id) {
                focused?.let { void(view, "exited", "(I)V", it) }
                if (active != null) {
                    with(active.bounds) {
                        void(view, "entered", "(IIIII)V", active.id, left, top, right, bottom)
                    }
                }
            }
            for (id in previous.keys - current.keys) void(view, "visibility", "(IZ)V", id, false)
            for ((id, value) in current) {
                if (id !in previous) void(view, "visibility", "(IZ)V", id, true)
                else if (value != null && previous[id] != value)
                    AndroidJni.withEnv update@{
                        val updated = javaValue(value) ?: return@update
                        void(view, "valueChanged", "(I$JavaValue)V", id, updated)
                    }
            }
        }
        focused = active?.id
        previous = current
    }

    override fun requestAutofill(semanticsId: Int) {
        if (closed) return
        val field = tree().nodes[semanticsId] ?: return
        if (field.autofillType == 0) return
        with(field.bounds) {
            AndroidJni.withEnv {
                void(view, "request", "(IIIII)V", semanticsId, left, top, right, bottom)
            }
        }
    }

    override fun commit() = finish(true)

    override fun cancel() = finish(false)

    private fun finish(commit: Boolean) {
        if (!closed) AndroidJni.withEnv { void(view, "finish", "(Z)V", commit) }
    }

    override fun close() {
        if (closed) return
        closed = true
        hosts.remove(token)
        previous = emptyMap()
        AndroidJni.withEnv {
            try {
                void(view, "disconnect", "()V")
            } finally {
                release(view)
            }
        }
    }
}
